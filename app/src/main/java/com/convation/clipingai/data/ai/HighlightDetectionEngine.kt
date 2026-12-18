package com.convation.clipingai.data.ai

import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.DurationPreset
import com.convation.clipingai.domain.model.FactorBreakdown
import com.convation.clipingai.domain.model.HighlightCategory
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.HighlightWeights
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.util.BoundaryRefiner
import com.convation.clipingai.domain.util.DuplicateSuppressor
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Serializable
private data class VlmCandidateAssessment(
    val semantic: Double = 60.0,
    val emotion: Double = 55.0,
    val standalone: Double = 65.0,
    val hook: Double = 60.0,
    val category: String = "GENERAL_HIGHLIGHT",
    val reason: String = ""
)

class HighlightDetectionEngine(
    private val hookTitleGenerator: HookTitleGenerator
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Evaluates candidate windows across transcript, acoustic, YAMNet, visual telemetry,
     * and optional Qwen3-VL multimodal assessments, then refines boundaries and removes duplicates.
     */
    fun detectHighlights(
        projectId: Long,
        videoDurationMs: Long,
        clippingMode: ClippingMode,
        durationPreset: DurationPreset,
        customDurationSec: Int?,
        weights: HighlightWeights,
        segments: List<TranscriptSegment>,
        acousticWindows: List<AcousticWindow>,
        audioEvents: List<AudioEventDetection>,
        visualTelemetry: List<FrameVisualTelemetry>,
        vlmEnabled: Boolean,
        sampleRgbForWindow: (Long, Long) -> Triple<ByteArray, IntArray, IntArray>?
    ): List<HighlightClip> {
        val windows = buildCandidateAnchors(
            videoDurationMs = videoDurationMs,
            segments = segments,
            acousticWindows = acousticWindows,
            audioEvents = audioEvents,
            visualTelemetry = visualTelemetry
        )
        if (windows.isEmpty()) return emptyList()

        val preliminary = windows.mapNotNull { (rawStart, rawEnd) ->
            // Skip early boilerplate intro if video is long (> 3 min) and window starts in first 8s
            if (videoDurationMs > 180_000L && rawStart < 8_000L && segments.isNotEmpty()) {
                val introText = segments.filter { it.startMs < 10_000L }.joinToString(" ") { it.text }.lowercase()
                if (introText.contains("welcome back") || introText.contains("subscribe") || introText.contains("hello everyone")) {
                    return@mapNotNull null
                }
            }

            val (startMs, endMs) = BoundaryRefiner.refineWindow(
                anchorStartMs = rawStart,
                anchorEndMs = rawEnd,
                videoDurationMs = videoDurationMs,
                segments = segments,
                durationPreset = durationPreset,
                customDurationSec = customDurationSec
            )

            val windowSegments = segments.filter { it.endMs >= startMs && it.startMs <= endMs }
            val excerpt = windowSegments.joinToString(" ") { it.text.trim() }.trim()

            // Skip mostly silent or fragment windows when speech exists elsewhere
            val windowAcoustics = acousticWindows.filter { it.startMs >= startMs && it.endMs <= endMs }
            val silenceRatio = if (windowAcoustics.isEmpty()) 0.0 else {
                windowAcoustics.count { it.isSilence }.toDouble() / windowAcoustics.size.toDouble()
            }
            if (silenceRatio > 0.78 && clippingMode != ClippingMode.GAMING) {
                return@mapNotNull null
            }

            val audioScore = scoreAudioExcitement(startMs, endMs, windowAcoustics, audioEvents)
            val visualScore = scoreVisualInterest(startMs, endMs, visualTelemetry)
            val sceneScore = scoreSceneQuality(startMs, endMs, visualTelemetry, silenceRatio)
            val heuristicSemantic = scoreSemanticFromText(excerpt, clippingMode)
            val heuristicEmotion = scoreEmotionFromSignals(excerpt, audioScore, audioEvents.filter { it.startMs in startMs..endMs })
            val standaloneScore = scoreStandaloneContext(excerpt, windowSegments)
            val hookScore = scoreHookPotential(excerpt, windowSegments, audioScore)

            val preliminaryScore = weights.computeScore(
                semantic = heuristicSemantic,
                emotion = heuristicEmotion,
                audio = audioScore,
                visual = visualScore,
                standalone = standaloneScore,
                hook = hookScore,
                scene = sceneScore
            )

            CandidateBundle(
                startMs = startMs,
                endMs = endMs,
                excerpt = excerpt,
                audioScore = audioScore,
                visualScore = visualScore,
                sceneScore = sceneScore,
                semanticScore = heuristicSemantic,
                emotionScore = heuristicEmotion,
                standaloneScore = standaloneScore,
                hookScore = hookScore,
                preliminaryScore = preliminaryScore,
                category = inferCategory(excerpt, clippingMode, audioEvents.filter { it.startMs in startMs..endMs }, visualScore),
                reason = buildDefaultReason(excerpt, clippingMode, audioScore, visualScore, audioEvents.filter { it.startMs in startMs..endMs })
            )
        }

        // Sequentially evaluate top 12 candidates with Qwen3-VL if loaded
        val topCandidates = preliminary.sortedByDescending { it.preliminaryScore }.take(24)
        val refinedClips = topCandidates.mapIndexed { idx, bundle ->
            val vlmAssessment = if (vlmEnabled && idx < 12) {
                evaluateWithVlm(bundle, clippingMode, sampleRgbForWindow(bundle.startMs, bundle.endMs))
            } else {
                null
            }

            val semantic = vlmAssessment?.semantic ?: bundle.semanticScore
            val emotion = vlmAssessment?.emotion ?: bundle.emotionScore
            val standalone = vlmAssessment?.standalone ?: bundle.standaloneScore
            val hook = vlmAssessment?.hook ?: bundle.hookScore
            val finalScore = weights.computeScore(
                semantic = semantic,
                emotion = emotion,
                audio = bundle.audioScore,
                visual = bundle.visualScore,
                standalone = standalone,
                hook = hook,
                scene = bundle.sceneScore
            ).roundToInt().coerceIn(0, 100)

            val category = vlmAssessment?.category?.let { raw ->
                runCatching { HighlightCategory.valueOf(raw) }.getOrNull()
            } ?: bundle.category

            val reason = vlmAssessment?.reason?.takeIf { it.isNotBlank() } ?: bundle.reason
            val hooks = hookTitleGenerator.generate(
                transcript = bundle.excerpt,
                category = category,
                clippingMode = clippingMode,
                useLoadedVlm = false // deterministic grounded pass or separate user-triggered VLM refresh
            )

            HighlightClip(
                projectId = projectId,
                startMs = bundle.startMs,
                endMs = bundle.endMs,
                score = finalScore,
                category = category,
                reason = reason,
                transcriptExcerpt = bundle.excerpt.ifBlank { "[Visual/Acoustic highlight segment]" },
                breakdown = FactorBreakdown(
                    semantic = semantic,
                    emotion = emotion,
                    audio = bundle.audioScore,
                    visual = bundle.visualScore,
                    standalone = standalone,
                    hook = hook,
                    scene = bundle.sceneScore
                ),
                hooks = hooks
            )
        }

        return DuplicateSuppressor.suppressDuplicates(refinedClips, maxClips = 20)
    }

    private fun buildCandidateAnchors(
        videoDurationMs: Long,
        segments: List<TranscriptSegment>,
        acousticWindows: List<AcousticWindow>,
        audioEvents: List<AudioEventDetection>,
        visualTelemetry: List<FrameVisualTelemetry>
    ): List<Pair<Long, Long>> {
        val anchors = mutableListOf<Pair<Long, Long>>()

        // 1. Speech-based sliding windows (~20-35s chunks)
        if (segments.isNotEmpty()) {
            var i = 0
            while (i < segments.size) {
                val start = segments[i].startMs
                var j = i
                while (j < segments.lastIndex && segments[j].endMs - start < 24_000L) {
                    j++
                }
                anchors.add(start to segments[j].endMs)
                i = max(i + 1, j)
            }
        }

        // 2. Acoustic energy spike anchors
        val meanRms = acousticWindows.map { it.rmsEnergy }.average().takeIf { !it.isNaN() } ?: 0.05
        acousticWindows.filter { !it.isSilence && (it.rmsEnergy > meanRms * 1.65 || it.energyDelta > 0.08) }
            .forEach { w ->
                anchors.add(max(0L, w.startMs - 8_000L) to min(videoDurationMs, w.endMs + 12_000L))
            }

        // 3. YAMNet event anchors (laughter, applause, shouting, cheering)
        audioEvents.filter { it.label != "Speech" && it.confidence >= 0.35f }
            .forEach { ev ->
                anchors.add(max(0L, ev.startMs - 10_000L) to min(videoDurationMs, ev.endMs + 10_000L))
            }

        // 4. Visual reaction / motion / cut bursts (useful for gaming or low-speech videos)
        visualTelemetry.filter { it.motionScore > 0.25 || it.sceneCutScore > 0.45 || it.faces.isNotEmpty() }
            .chunked(3)
            .forEach { group ->
                val t0 = group.first().timestampMs
                val t1 = group.last().timestampMs
                anchors.add(max(0L, t0 - 6_000L) to min(videoDurationMs, t1 + 12_000L))
            }

        return anchors.distinctBy { (s, e) -> (s / 5_000L) to (e / 5_000L) }
    }

    private fun scoreAudioExcitement(
        startMs: Long,
        endMs: Long,
        acoustics: List<AcousticWindow>,
        events: List<AudioEventDetection>
    ): Double {
        val avgRms = acoustics.map { it.rmsEnergy }.average().takeIf { !it.isNaN() } ?: 0.0
        val maxDelta = acoustics.maxOfOrNull { it.energyDelta } ?: 0.0
        val base = ((avgRms * 220.0) + (maxDelta * 180.0)).coerceIn(10.0, 75.0)
        val eventBoost = events.filter { it.startMs in startMs..endMs && it.label != "Speech" }
            .maxOfOrNull { it.confidence * 35.0 } ?: 0.0
        return (base + eventBoost).coerceIn(0.0, 100.0)
    }

    private fun scoreVisualInterest(
        startMs: Long,
        endMs: Long,
        telemetry: List<FrameVisualTelemetry>
    ): Double {
        val slice = telemetry.filter { it.timestampMs in startMs..endMs }
        if (slice.isEmpty()) return 45.0
        val avgMotion = slice.map { it.motionScore }.average()
        val facePresence = slice.count { it.faces.isNotEmpty() }.toDouble() / slice.size.toDouble()
        val sceneVariety = slice.count { it.sceneCutScore > 0.35 }.toDouble().coerceAtMost(4.0) * 6.0
        return (25.0 + avgMotion * 85.0 + facePresence * 25.0 + sceneVariety).coerceIn(0.0, 100.0)
    }

    private fun scoreSceneQuality(
        startMs: Long,
        endMs: Long,
        telemetry: List<FrameVisualTelemetry>,
        silenceRatio: Double
    ): Double {
        val slice = telemetry.filter { it.timestampMs in startMs..endMs }
        val stability = if (slice.isEmpty()) 65.0 else {
            val excessiveCuts = slice.count { it.sceneCutScore > 0.7 }
            (85.0 - excessiveCuts * 8.0).coerceIn(30.0, 95.0)
        }
        return (stability - silenceRatio * 35.0).coerceIn(10.0, 100.0)
    }

    private fun scoreSemanticFromText(text: String, mode: ClippingMode): Double {
        if (text.isBlank()) return if (mode == ClippingMode.GAMING) 55.0 else 30.0
        val lower = text.lowercase()
        val words = lower.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size < 6) return 32.0

        var score = 45.0 + min(22.0, words.size * 0.4)
        val surpriseCues = listOf("actually", "never", "secret", "shocking", "unexpected", "truth", "problem", "mistake", "sach", "kyunki", "lekin", "matlab", "asli")
        val modeCues = when (mode) {
            ClippingMode.PODCAST -> listOf("opinion", "debate", "agree", "disagree", "story", "reason", "believe")
            ClippingMode.GAMING -> listOf("clutch", "win", "dead", "insane", "what", "no way", "bro", "mar diya")
            ClippingMode.INTERVIEW -> listOf("question", "honestly", "first time", "revealed", "never told", "controversial")
            ClippingMode.EDUCATIONAL -> listOf("because", "learn", "tip", "step", "how to", "method", "important", "rule")
            ClippingMode.ENTERTAINMENT -> listOf("funny", "laugh", "wait", "crazy", "omg", "haha", "mazaa")
            ClippingMode.GENERAL -> emptyList()
        }
        val hits = (surpriseCues + modeCues).count { lower.contains(it) }
        score += min(28.0, hits * 7.5)
        if (text.contains("?")) score += 6.0
        return score.coerceIn(0.0, 100.0)
    }

    private fun scoreEmotionFromSignals(
        text: String,
        audioScore: Double,
        events: List<AudioEventDetection>
    ): Double {
        val exclamations = text.count { it == '!' || it == '?' } * 6.0
        val eventBoost = events.maxOfOrNull {
            if (it.label in listOf("Laughter", "Cheering", "Shouting", "Applause")) it.confidence * 35.0 else 0.0
        } ?: 0.0
        return (audioScore * 0.55 + exclamations + eventBoost + 18.0).coerceIn(0.0, 100.0)
    }

    private fun scoreStandaloneContext(text: String, segments: List<TranscriptSegment>): Double {
        if (text.isBlank()) return 45.0
        val trimmed = text.trim()
        val endsCleanly = trimmed.isNotEmpty() && trimmed.last() in charArrayOf('.', '!', '?', '।')
        val wordCount = trimmed.split(Regex("\\s+")).size
        var score = if (wordCount in 18..140) 76.0 else 55.0
        if (endsCleanly) score += 12.0
        if (segments.size >= 2) score += 6.0
        return score.coerceIn(0.0, 100.0)
    }

    private fun scoreHookPotential(
        text: String,
        segments: List<TranscriptSegment>,
        audioScore: Double
    ): Double {
        val opening = segments.firstOrNull()?.text?.lowercase().orEmpty()
        var score = 45.0 + audioScore * 0.25
        if (opening.contains("?") || opening.startsWith("why") || opening.startsWith("how") ||
            opening.startsWith("wait") || opening.contains("nobody") || opening.contains("kya")
        ) {
            score += 22.0
        }
        return score.coerceIn(0.0, 100.0)
    }

    private fun inferCategory(
        text: String,
        mode: ClippingMode,
        events: List<AudioEventDetection>,
        visualScore: Double
    ): HighlightCategory {
        val lower = text.lowercase()
        return when {
            events.any { it.label == "Laughter" } || lower.contains("funny") || lower.contains("haha") ->
                HighlightCategory.FUNNY_MOMENT
            mode == ClippingMode.GAMING && visualScore >= 55.0 -> HighlightCategory.GAMING_CLUTCH
            mode == ClippingMode.EDUCATIONAL -> HighlightCategory.EDUCATIONAL_INSIGHT
            lower.contains("?") -> HighlightCategory.UNEXPECTED_STATEMENT
            lower.contains("disagree") || lower.contains("debate") -> HighlightCategory.CONTROVERSIAL_DEBATE
            lower.contains("story") || lower.contains("feel") -> HighlightCategory.EMOTIONAL_STORY
            else -> HighlightCategory.GENERAL_HIGHLIGHT
        }
    }

    private fun buildDefaultReason(
        text: String,
        mode: ClippingMode,
        audioScore: Double,
        visualScore: Double,
        events: List<AudioEventDetection>
    ): String {
        val topEvent = events.firstOrNull { it.label != "Speech" }?.label
        return buildString {
            append("${mode.displayName} highlight")
            if (topEvent != null) append(" with $topEvent")
            if (audioScore >= 65.0) append(", high vocal energy")
            if (visualScore >= 65.0) append(", active visual motion")
            if (text.isNotBlank()) append(", complete spoken context")
            append(".")
        }
    }

    fun refineTopClipsWithVlm(
        clips: List<HighlightClip>,
        clippingMode: ClippingMode,
        weights: HighlightWeights,
        sampleRgbForWindow: (Long, Long) -> Triple<ByteArray, IntArray, IntArray>?
    ): List<HighlightClip> {
        val sorted = clips.sortedByDescending { it.score }
        return sorted.mapIndexed { idx, clip ->
            if (idx >= 8) return@mapIndexed clip
            val bundle = CandidateBundle(
                startMs = clip.startMs,
                endMs = clip.endMs,
                excerpt = clip.transcriptExcerpt,
                audioScore = clip.breakdown.audio,
                visualScore = clip.breakdown.visual,
                sceneScore = clip.breakdown.scene,
                semanticScore = clip.breakdown.semantic,
                emotionScore = clip.breakdown.emotion,
                standaloneScore = clip.breakdown.standalone,
                hookScore = clip.breakdown.hook,
                preliminaryScore = clip.score.toDouble(),
                category = clip.category,
                reason = clip.reason
            )
            val vlm = evaluateWithVlm(bundle, clippingMode, sampleRgbForWindow(clip.startMs, clip.endMs))
                ?: return@mapIndexed clip
            val updatedScore = weights.computeScore(
                semantic = vlm.semantic,
                emotion = vlm.emotion,
                audio = clip.breakdown.audio,
                visual = clip.breakdown.visual,
                standalone = vlm.standalone,
                hook = vlm.hook,
                scene = clip.breakdown.scene
            ).roundToInt().coerceIn(0, 100)
            val cat = runCatching { HighlightCategory.valueOf(vlm.category) }.getOrDefault(clip.category)
            clip.copy(
                score = updatedScore,
                category = cat,
                reason = vlm.reason.ifBlank { clip.reason },
                breakdown = clip.breakdown.copy(
                    semantic = vlm.semantic,
                    emotion = vlm.emotion,
                    standalone = vlm.standalone,
                    hook = vlm.hook
                )
            )
        }
    }

    private fun evaluateWithVlm(
        bundle: CandidateBundle,
        mode: ClippingMode,
        rgbFrames: Triple<ByteArray, IntArray, IntArray>?
    ): VlmCandidateAssessment? {
        val sys = "You are a video highlight analyst. Output compact JSON only: {\"semantic\":0-100,\"emotion\":0-100,\"standalone\":0-100,\"hook\":0-100,\"category\":\"UNEXPECTED_STATEMENT|CONTROVERSIAL_DEBATE|FUNNY_MOMENT|EMOTIONAL_STORY|STRONG_ARGUMENT|EDUCATIONAL_INSIGHT|GAMING_CLUTCH|REACTION|MEMORABLE_QUOTE|GENERAL_HIGHLIGHT\",\"reason\":\"1 concise sentence\"}."
        val usr = "Mode: ${mode.displayName}. Transcript: ${bundle.excerpt.take(500)}"
        val raw = if (rgbFrames != null) {
            VlmNativeBridge.analyzeRgbFrames(
                rgbConcat = rgbFrames.first,
                widths = rgbFrames.second,
                heights = rgbFrames.third,
                systemPrompt = sys,
                userPrompt = usr,
                maxTokens = 160,
                temperature = 0.1f
            )
        } else {
            VlmNativeBridge.generateText(sys, usr, maxTokens = 160, temperature = 0.1f)
        }
        val jsonSlice = Regex("\\{.*\\}", RegexOption.DOT_MATCHES_ALL).find(raw)?.value ?: return null
        return runCatching { json.decodeFromString<VlmCandidateAssessment>(jsonSlice) }.getOrNull()
    }

    private data class CandidateBundle(
        val startMs: Long,
        val endMs: Long,
        val excerpt: String,
        val audioScore: Double,
        val visualScore: Double,
        val sceneScore: Double,
        val semanticScore: Double,
        val emotionScore: Double,
        val standaloneScore: Double,
        val hookScore: Double,
        val preliminaryScore: Double,
        val category: HighlightCategory,
        val reason: String
    )
}
