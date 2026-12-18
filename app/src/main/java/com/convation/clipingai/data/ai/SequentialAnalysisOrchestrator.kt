package com.convation.clipingai.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.convation.clipingai.data.local.HighlightClipEntity
import com.convation.clipingai.data.local.HighlightDao
import com.convation.clipingai.data.local.TranscriptDao
import com.convation.clipingai.data.local.TranscriptSegmentEntity
import com.convation.clipingai.domain.model.DurationPreset
import com.convation.clipingai.domain.model.FactorBreakdown
import com.convation.clipingai.domain.model.HighlightCategory
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.HighlightWeights
import com.convation.clipingai.domain.model.ModelRole
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.RefinementStage
import com.convation.clipingai.domain.model.StageBenchmarkMetrics
import com.convation.clipingai.domain.model.TranscriptLanguage
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.domain.model.WordTiming
import com.convation.clipingai.domain.util.BoundaryRefiner
import com.convation.clipingai.domain.util.ClipQualityChecker
import com.convation.clipingai.domain.util.DuplicateSuppressor
import com.convation.clipingai.domain.util.SubtitleFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class AnalysisProgressState(
    val isRunning: Boolean = false,
    val stageName: String = "",
    val progressPercent: Int = 0,
    val detail: String = "",
    val benchmarks: StageBenchmarkMetrics? = null
)

data class AnalysisRunSummary(
    val segmentsCount: Int,
    val highlightsCount: Int,
    val usedWhisper: Boolean,
    val usedVlm: Boolean,
    val usedYamnet: Boolean,
    val usedYuNet: Boolean,
    val visualTelemetry: List<FrameVisualTelemetry>,
    val benchmarks: StageBenchmarkMetrics
)

class SequentialAnalysisOrchestrator(
    private val context: Context,
    private val audioExtractor: AudioExtractor,
    private val onnxRunner: OnnxModelRunner,
    private val highlightEngine: HighlightDetectionEngine,
    private val hookTitleGenerator: HookTitleGenerator,
    private val fastStreamCopier: FastStreamCopier,
    private val sherpaOnnxEngine: SherpaOnnxEngine,
    private val mediaPipeGenAiEngine: MediaPipeGenAiEngine,
    private val modelManager: ModelManagerRepository,
    private val transcriptDao: TranscriptDao,
    private val highlightDao: HighlightDao
) {
    @Volatile
    private var cancelRequested = false

    fun requestCancel() {
        cancelRequested = true
        WhisperNativeBridge.cancel()
        VlmNativeBridge.cancel()
    }

    /**
     * Progressive 6-stage clipping pipeline:
     * 1. Instant Scan (parallel audio decode/silence + sparse keyframe sampling)
     * 2. Candidate Generation (audio/visual spikes + deduplication)
     * 3. Smart Ranking -> writes PRELIMINARY highlights immediately so user can preview/export right away
     * 4. Selective AI -> runs Whisper Tiny (or active Whisper) ONLY on candidate windows + optional Qwen3-VL
     * 5. Parallel Thumbnails & Immediate Stream-Copy Readiness
     * 6. Quality Refinement (sentence/cut/sync/duplicate validation + stage benchmarks)
     */
    suspend fun analyzeProject(
        project: VideoProject,
        language: TranscriptLanguage,
        durationPreset: DurationPreset,
        customDurationSec: Int?,
        weights: HighlightWeights,
        onProgress: (AnalysisProgressState) -> Unit
    ): Result<AnalysisRunSummary> = withContext(Dispatchers.Default) {
        cancelRequested = false
        val pipelineStartMs = System.currentTimeMillis()
        var currentBenchmarks = StageBenchmarkMetrics()

        fun report(stage: String, pct: Int, detail: String) {
            onProgress(AnalysisProgressState(true, stage, pct, detail, currentBenchmarks))
            StudioBackgroundService.updateProgress(context, "Analyzing ${project.title}", "$stage: $detail", pct)
        }

        runCatching {
            val uri = Uri.parse(project.sourceUri)

            // ==========================================================
            // STAGE 1: INSTANT SCAN (Parallel Audio + Sparse Frame Scan)
            // ==========================================================
            val s1Start = System.currentTimeMillis()
            report("Stage 1: Instant Scan", 8, "Scanning audio energy & video keyframes…")

            val transNetFile = modelManager.findActiveModelPath(ModelRole.SCENE_BOUNDARY)?.let { File(it.primaryPath) }
            val yuNetFile = modelManager.findActiveModelPath(ModelRole.FACE_TRACKING)?.let { File(it.primaryPath) }

            val scanBundle = coroutineScope {
                val audioDeferred = async(Dispatchers.IO) {
                    if (!project.hasAudio) null
                    else audioExtractor.extract16kMonoPcm(
                        videoUri = uri,
                        cacheKey = "proj_${project.id}"
                    ) { frac ->
                        report("Stage 1: Instant Scan", 8 + (frac * 14).toInt(), "Scanning audio ${(frac * 100).toInt()}%")
                    }.getOrNull()
                }
                val visualDeferred = async(Dispatchers.Default) {
                    analyzeVisualFrames(
                        uri = uri,
                        durationMs = project.durationMs,
                        processingMode = project.processingMode,
                        transNetFile = transNetFile,
                        yuNetFile = yuNetFile
                    )
                }
                audioDeferred.await() to visualDeferred.await()
            }

            val extractedAudio = scanBundle.first
            val visualTelemetry = scanBundle.second
            val pcmFile = extractedAudio?.pcmFile
            val acousticWindows = extractedAudio?.acousticWindows.orEmpty()
            val effectiveDurationMs = maxOf(project.durationMs, extractedAudio?.durationMs ?: 0L, 1_000L)

            val yamnetModel = modelManager.findActiveModelPath(ModelRole.AUDIO_EVENTS)
            val audioEvents = if (yamnetModel != null && pcmFile != null) {
                onnxRunner.classifyAudioEvents(
                    yamnetModelFile = File(yamnetModel.primaryPath),
                    audioExtractor = audioExtractor,
                    pcmFile = pcmFile,
                    durationMs = effectiveDurationMs
                )
            } else {
                emptyList()
            }

            // Optional Silero VAD speech boundary detection (Stage 1 speech vs silence)
            val vadModel = modelManager.findActiveModelPath(ModelRole.VOICE_ACTIVITY)
            val vadIntervals = if (vadModel != null && pcmFile != null && extractedAudio != null) {
                sherpaOnnxEngine.detectSpeechSegments(
                    sileroVadOnnxPath = vadModel.primaryPath,
                    audioExtractor = audioExtractor,
                    pcmFile = pcmFile,
                    totalSamples16k = extractedAudio.totalSamples16k
                )
            } else {
                emptyList()
            }

            val s1Ms = System.currentTimeMillis() - s1Start
            currentBenchmarks = currentBenchmarks.copy(stage1ScanMs = s1Ms)
            if (cancelRequested || !coroutineContext.isActive) error("Analysis cancelled.")

            // ==========================================================
            // STAGE 2: CANDIDATE GENERATION (Fast Multi-Signal Windows)
            // ==========================================================
            val s2Start = System.currentTimeMillis()
            report("Stage 2: Candidate Generation", 28, "Detecting speech, energy & scene candidates…")

            val rawCandidates = generateFastCandidates(
                durationMs = effectiveDurationMs,
                acousticWindows = acousticWindows,
                audioEvents = audioEvents,
                visualTelemetry = visualTelemetry
            )

            val s2Ms = System.currentTimeMillis() - s2Start
            currentBenchmarks = currentBenchmarks.copy(stage2CandidatesMs = s2Ms)
            if (cancelRequested || !coroutineContext.isActive) error("Analysis cancelled.")

            // ==========================================================
            // STAGE 3: SMART RANKING (Publish Preliminary Highlights Now!)
            // ==========================================================
            val s3Start = System.currentTimeMillis()
            report("Stage 3: Smart Ranking", 38, "Ranking top moments for instant preview…")

            val preliminaryRanked = rankPreliminaryCandidates(
                projectId = project.id,
                clippingMode = project.clippingMode,
                weights = weights,
                candidates = rawCandidates,
                acousticWindows = acousticWindows,
                audioEvents = audioEvents,
                visualTelemetry = visualTelemetry
            )

            // Publish preliminary highlights to Room IMMEDIATELY so Moment Finder populates right away!
            highlightDao.deleteForProject(project.id)
            val insertedIds = if (preliminaryRanked.isNotEmpty()) {
                highlightDao.insertAll(preliminaryRanked.map { HighlightClipEntity.fromDomain(it) })
            } else {
                emptyList()
            }
            val preliminaryWithIds = preliminaryRanked.zip(insertedIds) { clip, id -> clip.copy(id = id) }

            val s3Ms = System.currentTimeMillis() - s3Start
            currentBenchmarks = currentBenchmarks.copy(stage3RankMs = s3Ms)
            report(
                "Stage 3: Preliminary Ready",
                45,
                "${preliminaryWithIds.size} preliminary highlights ready to preview/export while AI refines…"
            )

            if (cancelRequested || !coroutineContext.isActive) error("Analysis cancelled.")

            // ==========================================================
            // STAGE 4: SELECTIVE AI (Whisper Tiny / Sherpa-ONNX ONLY on Candidate Windows + Optional VLM + Qwen2.5)
            // ==========================================================
            val s4Start = System.currentTimeMillis()
            val whisperModel = modelManager.findPreferredFastWhisperModel()
                ?: modelManager.findActiveModelPath(ModelRole.SPEECH_ASR)

            var usedWhisper = false
            val allSelectiveSegments = mutableListOf<TranscriptSegment>()

            if (whisperModel != null && whisperModel.modelId == "sherpa_whisper_tiny_int8" && pcmFile != null) {
                report("Stage 4: Selective AI", 54, "Transcribing candidate speech via Sherpa-ONNX Whisper Tiny INT8…")
                val encoderPath = whisperModel.primaryPath
                val decoderPath = whisperModel.auxiliaryPath.orEmpty()
                val tokensPath = File(File(encoderPath).parentFile, "tiny-tokens.txt").absolutePath
                val targetIntervals = if (vadIntervals.isNotEmpty()) {
                    vadIntervals.filter { v ->
                        preliminaryWithIds.any { p -> v.endMs >= p.startMs && v.startMs <= p.endMs }
                    }
                } else {
                    preliminaryWithIds.mapNotNull { prelim ->
                        val winStart = (prelim.startMs - 2_000L).coerceAtLeast(0L)
                        val winEnd = (prelim.endMs + 2_000L).coerceAtMost(effectiveDurationMs)
                        val startSample = (winStart * AudioExtractor.TARGET_SAMPLE_RATE) / 1000L
                        val sampleCount = (((winEnd - winStart) * AudioExtractor.TARGET_SAMPLE_RATE) / 1000L)
                            .toInt()
                            .coerceAtMost(AudioExtractor.TARGET_SAMPLE_RATE * 25)
                        val pcm = audioExtractor.readFloatWindow(pcmFile, startSample, sampleCount)
                        if (pcm.isEmpty()) null else VadSpeechInterval(winStart, winEnd, pcm)
                    }
                }
                val sherpaSegs = sherpaOnnxEngine.transcribeWithWhisperOnnx(
                    projectId = project.id,
                    encoderOnnxPath = encoderPath,
                    decoderOnnxPath = decoderPath,
                    tokensPath = tokensPath,
                    languageCode = language.whisperCode,
                    speechIntervals = targetIntervals
                )
                if (sherpaSegs.isNotEmpty()) {
                    usedWhisper = true
                    allSelectiveSegments.addAll(sherpaSegs)
                    transcriptDao.deleteForProject(project.id)
                    transcriptDao.insertAll(sherpaSegs.map { TranscriptSegmentEntity.fromDomain(it) })
                    preliminaryWithIds.forEach { prelim ->
                        val excerpt = sherpaSegs
                            .filter { it.endMs >= prelim.startMs && it.startMs <= prelim.endMs }
                            .joinToString(" ") { it.text }.trim().ifBlank { prelim.transcriptExcerpt }
                        val updatedHooks = hookTitleGenerator.generate(excerpt, prelim.category, project.clippingMode, false)
                        highlightDao.upsert(
                            HighlightClipEntity.fromDomain(
                                prelim.copy(
                                    transcriptExcerpt = excerpt,
                                    hooks = updatedHooks,
                                    refinementStage = RefinementStage.SELECTIVE_AI
                                )
                            )
                        )
                    }
                }
            } else if (whisperModel != null && whisperModel.modelId != "sherpa_whisper_tiny_int8" && pcmFile != null && preliminaryWithIds.isNotEmpty()) {
                report("Stage 4: Selective AI", 52, "Loading fast Whisper model for selected moments…")
                VlmNativeBridge.init(context.applicationInfo.nativeLibraryDir)
                if (WhisperNativeBridge.loadModel(whisperModel.primaryPath)) {
                    try {
                        usedWhisper = true
                        var segCounter = 0
                        val targetCount = preliminaryWithIds.size
                        preliminaryWithIds.forEachIndexed { idx, prelim ->
                            if (cancelRequested || !coroutineContext.isActive) return@forEachIndexed
                            val winStart = (prelim.startMs - 4_000L).coerceAtLeast(0L)
                            val winEnd = (prelim.endMs + 4_000L).coerceAtMost(effectiveDurationMs)
                            val startSample = (winStart * AudioExtractor.TARGET_SAMPLE_RATE) / 1000L
                            val sampleCount = (((winEnd - winStart) * AudioExtractor.TARGET_SAMPLE_RATE) / 1000L)
                                .toInt()
                                .coerceAtMost(AudioExtractor.TARGET_SAMPLE_RATE * 120)

                            val pcm = audioExtractor.readFloatWindow(pcmFile, startSample, sampleCount)
                            if (pcm.isNotEmpty()) {
                                val pct = 52 + ((idx + 1) * 20) / targetCount.coerceAtLeast(1)
                                report("Stage 4: Selective AI", pct, "Transcribing moment ${idx + 1}/$targetCount…")

                                val nativeSegs = WhisperNativeBridge.transcribe(
                                    pcm = pcm,
                                    language = language.whisperCode,
                                    initialPrompt = language.initialPrompt,
                                    threads = 4,
                                    listener = null
                                )

                                val windowSegments = nativeSegs.mapNotNull { s ->
                                    val cleaned = SubtitleFormatter.cleanAndPunctuate(s.text)
                                    if (cleaned.isBlank()) null
                                    else TranscriptSegment(
                                        projectId = project.id,
                                        segmentIndex = segCounter++,
                                        startMs = winStart + s.startMs,
                                        endMs = winStart + s.endMs,
                                        text = cleaned,
                                        language = language.whisperCode,
                                        words = s.words.map { w ->
                                            WordTiming(
                                                text = w.text.trim(),
                                                startMs = winStart + w.startMs,
                                                endMs = winStart + w.endMs,
                                                probability = w.prob
                                            )
                                        }.filter { it.text.isNotEmpty() }
                                    )
                                }
                                allSelectiveSegments.addAll(windowSegments)

                                // Immediately refine this clip's boundary & excerpt in Room!
                                val (refinedStart, refinedEnd) = BoundaryRefiner.refineWindow(
                                    anchorStartMs = prelim.startMs,
                                    anchorEndMs = prelim.endMs,
                                    videoDurationMs = effectiveDurationMs,
                                    segments = windowSegments,
                                    durationPreset = durationPreset,
                                    customDurationSec = customDurationSec
                                )
                                val excerpt = windowSegments
                                    .filter { it.endMs >= refinedStart && it.startMs <= refinedEnd }
                                    .joinToString(" ") { it.text }
                                    .trim()
                                    .ifBlank { prelim.transcriptExcerpt }

                                val updatedHooks = hookTitleGenerator.generate(
                                    transcript = excerpt,
                                    category = prelim.category,
                                    clippingMode = project.clippingMode,
                                    useLoadedVlm = false
                                )

                                val updatedClip = prelim.copy(
                                    startMs = refinedStart,
                                    endMs = refinedEnd,
                                    transcriptExcerpt = excerpt,
                                    hooks = updatedHooks,
                                    refinementStage = RefinementStage.SELECTIVE_AI
                                )
                                highlightDao.upsert(HighlightClipEntity.fromDomain(updatedClip))
                            }
                        }

                        if (allSelectiveSegments.isNotEmpty()) {
                            transcriptDao.deleteForProject(project.id)
                            transcriptDao.insertAll(allSelectiveSegments.map { TranscriptSegmentEntity.fromDomain(it) })
                        }
                    } finally {
                        WhisperNativeBridge.unload()
                    }
                }
            }

            // Optional sequential Qwen3-VL contextual refinement on top candidates in Balanced/Quality modes
            val vlmModel = if (project.processingMode != ProcessingMode.LITE) {
                modelManager.findActiveModelPath(ModelRole.VISION_LANGUAGE)
            } else {
                null
            }
            var vlmLoaded = false
            if (vlmModel != null && preliminaryWithIds.isNotEmpty()) {
                report("Stage 4: Selective AI", 76, "Refining top moments with Qwen3-VL…")
                VlmNativeBridge.init(context.applicationInfo.nativeLibraryDir)
                vlmLoaded = VlmNativeBridge.loadModel(
                    modelPath = vlmModel.primaryPath,
                    mmprojPath = vlmModel.auxiliaryPath,
                    nCtx = 2048,
                    threads = 4
                )
            }

            val currentClipsAfterWhisper = highlightDao.getForProject(project.id).map { it.toDomain() }
            val llmRefinedClips = run {
                val textLlm = modelManager.findActiveModelPath(ModelRole.TEXT_LLM)
                if (!vlmLoaded && textLlm != null && currentClipsAfterWhisper.isNotEmpty()) {
                    report("Stage 4: Selective AI", 79, "Refining hooks & explanations with Qwen2.5…")
                    currentClipsAfterWhisper.mapIndexed { idx, clip ->
                        if (idx >= 6 || clip.transcriptExcerpt.startsWith("[")) clip
                        else {
                            val reply = mediaPipeGenAiEngine.generateWithQwen25(
                                modelPath = textLlm.primaryPath,
                                systemPrompt = "Write 1 concise sentence explaining why this clip is interesting based strictly on the transcript.",
                                userPrompt = clip.transcriptExcerpt.take(500),
                                maxTokens = 80
                            )
                            if (!reply.isNullOrBlank()) clip.copy(reason = reply.trim()) else clip
                        }
                    }
                } else {
                    currentClipsAfterWhisper
                }
            }
            val vlmRefinedClips = try {
                if (vlmLoaded) {
                    highlightEngine.refineTopClipsWithVlm(
                        clips = llmRefinedClips,
                        clippingMode = project.clippingMode,
                        weights = weights,
                        sampleRgbForWindow = { s, e -> sampleWindowFramesRgb(uri, s, e) }
                    )
                } else {
                    llmRefinedClips
                }
            } finally {
                if (vlmLoaded) VlmNativeBridge.unload()
            }

            val s4Ms = System.currentTimeMillis() - s4Start
            currentBenchmarks = currentBenchmarks.copy(stage4SelectiveAiMs = s4Ms)

            // ==========================================================
            // STAGE 5: PARALLEL THUMBNAIL GENERATION
            // ==========================================================
            val s5Start = System.currentTimeMillis()
            report("Stage 5: Thumbnails", 86, "Generating highlight thumbnails in parallel…")

            val thumbMap = fastStreamCopier.generateHighlightThumbnailsParallel(
                sourceUri = uri,
                projectId = project.id,
                clipMidpointsMs = vlmRefinedClips.map { it.id to ((it.startMs + it.endMs) / 2L) }
            )

            val s5Ms = System.currentTimeMillis() - s5Start
            currentBenchmarks = currentBenchmarks.copy(stage5ThumbsMs = s5Ms)

            // ==========================================================
            // STAGE 6: QUALITY REFINEMENT & BENCHMARKING
            // ==========================================================
            val s6Start = System.currentTimeMillis()
            report("Stage 6: Quality Check", 94, "Checking sentence completeness, cuts & duplicates…")

            val deduplicated = DuplicateSuppressor.suppressDuplicates(
                vlmRefinedClips.map { clip ->
                    val segsInClip = allSelectiveSegments.filter { it.endMs >= clip.startMs && it.startMs <= clip.endMs }
                    val report = ClipQualityChecker.inspect(clip, segsInClip)
                    clip.copy(
                        thumbnailPath = thumbMap[clip.id] ?: clip.thumbnailPath,
                        refinementStage = RefinementStage.VERIFIED,
                        qualityNotes = report.summary
                    )
                },
                maxClips = 20
            )

            highlightDao.deleteForProject(project.id)
            if (deduplicated.isNotEmpty()) {
                highlightDao.insertAll(deduplicated.map { HighlightClipEntity.fromDomain(it) })
            }

            val s6Ms = System.currentTimeMillis() - s6Start
            val totalMs = System.currentTimeMillis() - pipelineStartMs
            currentBenchmarks = currentBenchmarks.copy(stage6QualityMs = s6Ms, totalMs = totalMs)

            report("Complete", 100, "${deduplicated.size} verified highlights ready in ${totalMs / 1000}s.")
            AnalysisRunSummary(
                segmentsCount = allSelectiveSegments.size,
                highlightsCount = deduplicated.size,
                usedWhisper = usedWhisper,
                usedVlm = vlmLoaded,
                usedYamnet = audioEvents.isNotEmpty(),
                usedYuNet = yuNetFile != null,
                visualTelemetry = visualTelemetry,
                benchmarks = currentBenchmarks
            )
        }.also {
            StudioBackgroundService.stop(context)
            onProgress(AnalysisProgressState(isRunning = false, benchmarks = currentBenchmarks))
        }
    }

    /**
     * Stage 6 regeneration for a specific clip (expands context & re-runs selective Whisper + QualityCheck).
     */
    suspend fun regenerateSingleClip(
        project: VideoProject,
        clip: HighlightClip,
        language: TranscriptLanguage,
        durationPreset: DurationPreset,
        customDurationSec: Int?
    ): Result<HighlightClip> = withContext(Dispatchers.Default) {
        runCatching {
            val uri = Uri.parse(project.sourceUri)
            val extracted = audioExtractor.extract16kMonoPcm(uri, cacheKey = "proj_${project.id}").getOrThrow()
            val winStart = (clip.startMs - 8_000L).coerceAtLeast(0L)
            val winEnd = (clip.endMs + 8_000L).coerceAtMost(maxOf(project.durationMs, extracted.durationMs))
            val startSample = (winStart * AudioExtractor.TARGET_SAMPLE_RATE) / 1000L
            val sampleCount = (((winEnd - winStart) * AudioExtractor.TARGET_SAMPLE_RATE) / 1000L)
                .toInt()
                .coerceAtMost(AudioExtractor.TARGET_SAMPLE_RATE * 150)

            val whisperModel = modelManager.findPreferredFastWhisperModel()
                ?: modelManager.findActiveModelPath(ModelRole.SPEECH_ASR)

            var segs = emptyList<TranscriptSegment>()
            if (whisperModel != null && whisperModel.modelId == "sherpa_whisper_tiny_int8") {
                val pcm = audioExtractor.readFloatWindow(
                    extracted.pcmFile,
                    startSample,
                    sampleCount.coerceAtMost(AudioExtractor.TARGET_SAMPLE_RATE * 25)
                )
                if (pcm.isNotEmpty()) {
                    val enc = whisperModel.primaryPath
                    val dec = whisperModel.auxiliaryPath.orEmpty()
                    val tok = File(File(enc).parentFile, "tiny-tokens.txt").absolutePath
                    segs = sherpaOnnxEngine.transcribeWithWhisperOnnx(
                        projectId = project.id,
                        encoderOnnxPath = enc,
                        decoderOnnxPath = dec,
                        tokensPath = tok,
                        languageCode = language.whisperCode,
                        speechIntervals = listOf(VadSpeechInterval(winStart, winEnd, pcm))
                    )
                }
            } else if (whisperModel != null) {
                VlmNativeBridge.init(context.applicationInfo.nativeLibraryDir)
                if (WhisperNativeBridge.loadModel(whisperModel.primaryPath)) {
                    try {
                        val pcm = audioExtractor.readFloatWindow(extracted.pcmFile, startSample, sampleCount)
                        segs = WhisperNativeBridge.transcribe(pcm, language.whisperCode, language.initialPrompt, 4, null)
                            .mapIndexedNotNull { idx, s ->
                                val clean = SubtitleFormatter.cleanAndPunctuate(s.text)
                                if (clean.isBlank()) null
                                else TranscriptSegment(
                                    projectId = project.id,
                                    segmentIndex = idx,
                                    startMs = winStart + s.startMs,
                                    endMs = winStart + s.endMs,
                                    text = clean
                                )
                            }
                    } finally {
                        WhisperNativeBridge.unload()
                    }
                }
            }

            val (newStart, newEnd) = BoundaryRefiner.refineWindow(
                anchorStartMs = clip.startMs,
                anchorEndMs = clip.endMs,
                videoDurationMs = maxOf(project.durationMs, extracted.durationMs),
                segments = segs,
                durationPreset = durationPreset,
                customDurationSec = customDurationSec
            )
            val newExcerpt = segs.filter { it.endMs >= newStart && it.startMs <= newEnd }
                .joinToString(" ") { it.text }.trim().ifBlank { clip.transcriptExcerpt }
            val report = ClipQualityChecker.inspect(
                clip.copy(startMs = newStart, endMs = newEnd, transcriptExcerpt = newExcerpt),
                segs
            )
            val updated = clip.copy(
                startMs = newStart,
                endMs = newEnd,
                transcriptExcerpt = newExcerpt,
                hooks = hookTitleGenerator.generate(newExcerpt, clip.category, project.clippingMode, false),
                refinementStage = RefinementStage.VERIFIED,
                qualityNotes = report.summary
            )
            highlightDao.upsert(HighlightClipEntity.fromDomain(updated))
            updated
        }
    }

    private fun generateFastCandidates(
        durationMs: Long,
        acousticWindows: List<AcousticWindow>,
        audioEvents: List<AudioEventDetection>,
        visualTelemetry: List<FrameVisualTelemetry>
    ): List<Pair<Long, Long>> {
        val raw = mutableListOf<Pair<Long, Long>>()
        val meanRms = acousticWindows.map { it.rmsEnergy }.average().takeIf { !it.isNaN() } ?: 0.05

        // 1. Acoustic energy & speech transition peaks
        acousticWindows.filter { !it.isSilence && (it.rmsEnergy > meanRms * 1.45 || it.energyDelta > 0.06) }
            .forEach { w ->
                val s = (w.startMs - 8_000L).coerceAtLeast(0L)
                val e = (w.endMs + 16_000L).coerceAtMost(durationMs)
                if (e - s >= 8_000L) raw.add(s to e)
            }

        // 2. YAMNet non-speech excitement peaks
        audioEvents.filter { it.label != "Speech" && it.confidence >= 0.3f }
            .forEach { ev ->
                val s = (ev.startMs - 9_000L).coerceAtLeast(0L)
                val e = (ev.endMs + 15_000L).coerceAtMost(durationMs)
                if (e - s >= 8_000L) raw.add(s to e)
            }

        // 3. Visual motion / scene / face reaction peaks
        visualTelemetry.filter { it.motionScore > 0.22 || it.sceneCutScore > 0.4 || it.faces.isNotEmpty() }
            .forEach { v ->
                val s = (v.timestampMs - 8_000L).coerceAtLeast(0L)
                val e = (v.timestampMs + 18_000L).coerceAtMost(durationMs)
                if (e - s >= 8_000L) raw.add(s to e)
            }

        // 4. Fallback evenly spaced scan windows for quiet or uniform videos
        if (raw.isEmpty() && durationMs > 10_000L) {
            val step = (durationMs / 6L).coerceAtLeast(25_000L)
            var t = 0L
            while (t + 15_000L <= durationMs) {
                raw.add(t to (t + 25_000L).coerceAtMost(durationMs))
                t += step
            }
        }

        // Quick temporal deduplication before Stage 3 ranking
        val dedup = mutableListOf<Pair<Long, Long>>()
        for (pair in raw.sortedBy { it.first }) {
            val overlaps = dedup.any { DuplicateSuppressor.temporalOverlapRatio(it.first, it.second, pair.first, pair.second) > 0.45 }
            if (!overlaps) dedup.add(pair)
        }
        return dedup.take(28)
    }

    private fun rankPreliminaryCandidates(
        projectId: Long,
        clippingMode: com.convation.clipingai.domain.model.ClippingMode,
        weights: HighlightWeights,
        candidates: List<Pair<Long, Long>>,
        acousticWindows: List<AcousticWindow>,
        audioEvents: List<AudioEventDetection>,
        visualTelemetry: List<FrameVisualTelemetry>
    ): List<HighlightClip> {
        val prelimClips = candidates.map { (s, e) ->
            val acSlice = acousticWindows.filter { it.startMs in s..e }
            val avgRms = acSlice.map { it.rmsEnergy }.average().takeIf { !it.isNaN() } ?: 0.04
            val maxDelta = acSlice.maxOfOrNull { it.energyDelta } ?: 0.02
            val speechDensity = if (acSlice.isEmpty()) 0.5 else acSlice.count { !it.isSilence }.toDouble() / acSlice.size
            val evSlice = audioEvents.filter { it.startMs in s..e && it.label != "Speech" }
            val visSlice = visualTelemetry.filter { it.timestampMs in s..e }

            val audioScore = (avgRms * 220.0 + maxDelta * 180.0 + (evSlice.maxOfOrNull { it.confidence * 30.0 } ?: 0.0))
                .coerceIn(15.0, 96.0)
            val visualScore = if (visSlice.isEmpty()) 48.0 else {
                val motion = visSlice.map { it.motionScore }.average()
                val faces = visSlice.count { it.faces.isNotEmpty() }.toDouble() / visSlice.size
                (30.0 + motion * 85.0 + faces * 25.0).coerceIn(15.0, 96.0)
            }
            val emotionScore = (audioScore * 0.6 + (if (evSlice.any { it.label == "Laughter" }) 28.0 else 12.0)).coerceIn(0.0, 100.0)
            val semanticEst = (42.0 + speechDensity * 38.0).coerceIn(20.0, 88.0)
            val standaloneEst = if (speechDensity > 0.4) 72.0 else 50.0
            val hookEst = (45.0 + maxDelta * 200.0).coerceIn(25.0, 90.0)
            val sceneScore = (75.0 - (1.0 - speechDensity) * 25.0).coerceIn(20.0, 95.0)

            val finalScore = weights.computeScore(
                semantic = semanticEst,
                emotion = emotionScore,
                audio = audioScore,
                visual = visualScore,
                standalone = standaloneEst,
                hook = hookEst,
                scene = sceneScore
            ).roundToInt().coerceIn(0, 100)

            val category = when {
                evSlice.any { it.label == "Laughter" } -> HighlightCategory.FUNNY_MOMENT
                clippingMode == com.convation.clipingai.domain.model.ClippingMode.GAMING && visualScore >= 60.0 ->
                    HighlightCategory.GAMING_CLUTCH
                audioScore >= 70.0 -> HighlightCategory.REACTION
                else -> HighlightCategory.GENERAL_HIGHLIGHT
            }
            val reason = buildString {
                append("Preliminary ${clippingMode.displayName} peak")
                evSlice.firstOrNull()?.let { append(" (${it.label})") }
                if (audioScore >= 65.0) append(" • High vocal energy")
                if (visualScore >= 65.0) append(" • Active visual motion")
            }

            HighlightClip(
                projectId = projectId,
                startMs = s,
                endMs = e,
                score = finalScore,
                category = category,
                reason = reason,
                transcriptExcerpt = "[Preliminary scan — selective Whisper transcription running…]",
                breakdown = FactorBreakdown(semanticEst, emotionScore, audioScore, visualScore, standaloneEst, hookEst, sceneScore),
                refinementStage = RefinementStage.PRELIMINARY,
                qualityNotes = "Preliminary"
            )
        }
        return DuplicateSuppressor.suppressDuplicates(prelimClips, maxClips = 16)
    }

    private fun analyzeVisualFrames(
        uri: Uri,
        durationMs: Long,
        processingMode: ProcessingMode,
        transNetFile: File?,
        yuNetFile: File?
    ): List<FrameVisualTelemetry> {
        if (durationMs <= 0L) return emptyList()

        val maxSampledFrames = when (processingMode) {
            ProcessingMode.LITE -> 45
            ProcessingMode.BALANCED -> 90
            ProcessingMode.QUALITY -> 140
        }
        val minStepMs = when (processingMode) {
            ProcessingMode.LITE -> 5_000L
            ProcessingMode.BALANCED -> 2_500L
            ProcessingMode.QUALITY -> 1_500L
        }
        val stepMs = maxOf(minStepMs, durationMs / maxSampledFrames)

        val retriever = MediaMetadataRetriever()
        val sampled = mutableListOf<Pair<Long, Bitmap>>()
        val yuNetSession = onnxRunner.createSession(yuNetFile)

        try {
            retriever.setDataSource(context, uri)
            var tMs = 500L
            while (tMs < durationMs && sampled.size < maxSampledFrames && !cancelRequested) {
                val frame = retriever.getFrameAtTime(tMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    val thumb = Bitmap.createScaledBitmap(frame, 320, 180, true)
                    if (thumb !== frame) frame.recycle()
                    sampled.add(tMs to thumb)
                }
                tMs += stepMs
            }

            if (sampled.isEmpty()) return emptyList()

            val sceneScores = onnxRunner.computeSceneBoundaryScores(transNetFile, sampled)
            val telemetry = mutableListOf<FrameVisualTelemetry>()

            for (i in sampled.indices) {
                val (ts, bmp) = sampled[i]
                val motion = if (i == 0) 0.0 else onnxRunner.computeMeanLumaDifference(sampled[i - 1].second, bmp)
                val faces = onnxRunner.detectFacesYuNet(yuNetSession, bmp)
                telemetry.add(
                    FrameVisualTelemetry(
                        timestampMs = ts,
                        sceneCutScore = sceneScores.getOrElse(i) { 0.0 },
                        motionScore = motion,
                        faces = faces
                    )
                )
            }
            return telemetry
        } finally {
            sampled.forEach { (_, bmp) -> runCatching { bmp.recycle() } }
            runCatching { yuNetSession?.close() }
            runCatching { retriever.release() }
        }
    }

    private fun sampleWindowFramesRgb(
        uri: Uri,
        startMs: Long,
        endMs: Long
    ): Triple<ByteArray, IntArray, IntArray>? {
        val span = (endMs - startMs).coerceAtLeast(1_000L)
        val timestamps = listOf(startMs + span / 5, startMs + span / 2, startMs + (span * 4) / 5)
        val retriever = MediaMetadataRetriever()
        val widths = mutableListOf<Int>()
        val heights = mutableListOf<Int>()
        val byteStream = ByteArrayOutputStream()

        try {
            retriever.setDataSource(context, uri)
            for (ts in timestamps) {
                val frame = retriever.getFrameAtTime(ts * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                val (rgb, w, h) = onnxRunner.bitmapToRgb24(frame, targetWidth = 336)
                frame.recycle()
                byteStream.write(rgb)
                widths.add(w)
                heights.add(h)
            }
        } finally {
            runCatching { retriever.release() }
        }

        if (widths.isEmpty()) return null
        return Triple(byteStream.toByteArray(), widths.toIntArray(), heights.toIntArray())
    }
}
