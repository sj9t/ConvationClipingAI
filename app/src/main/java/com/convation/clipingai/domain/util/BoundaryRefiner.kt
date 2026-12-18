package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.DurationPreset
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.TranscriptSegment
import kotlin.math.max
import kotlin.math.min

object BoundaryRefiner {

    private val SENTENCE_ENDINGS = charArrayOf('.', '!', '?', '।')

    /**
     * Refines a candidate [anchorStartMs]..[anchorEndMs] window so it:
     * - starts slightly before the sentence/moment,
     * - preserves complete sentences from [segments],
     * - includes a short post-moment reaction tail,
     * - respects [durationPreset] or [customDurationSec].
     */
    fun refineWindow(
        anchorStartMs: Long,
        anchorEndMs: Long,
        videoDurationMs: Long,
        segments: List<TranscriptSegment>,
        durationPreset: DurationPreset,
        customDurationSec: Int? = null
    ): Pair<Long, Long> {
        val safeTotal = videoDurationMs.coerceAtLeast(1_000L)
        val targetDurationMs = when (durationPreset) {
            DurationPreset.AI_RECOMMENDED -> null
            DurationPreset.CUSTOM -> (customDurationSec ?: 30).coerceIn(8, 180) * 1000L
            else -> (durationPreset.targetSeconds ?: 30) * 1000L
        }

        val minDurationMs = targetDurationMs?.let { (it * 0.75).toLong().coerceAtLeast(8_000L) } ?: 12_000L
        val maxDurationMs = targetDurationMs ?: 65_000L

        if (segments.isEmpty()) {
            val desired = targetDurationMs ?: (anchorEndMs - anchorStartMs).coerceIn(15_000L, 45_000L)
            val center = (anchorStartMs + anchorEndMs) / 2L
            val start = (center - desired / 2L).coerceIn(0L, max(0L, safeTotal - desired))
            val end = min(safeTotal, start + desired)
            return start to end
        }

        val overlappingIdx = segments.indexOfFirst { it.endMs >= anchorStartMs && it.startMs <= anchorEndMs }
            .takeIf { it >= 0 } ?: 0

        var startIdx = overlappingIdx
        while (startIdx > 0) {
            val prevText = segments[startIdx - 1].text.trim()
            if (prevText.isNotEmpty() && prevText.last() in SENTENCE_ENDINGS) break
            if (segments[overlappingIdx].startMs - segments[startIdx - 1].startMs > 8_000L) break
            startIdx--
        }

        var endIdx = overlappingIdx
        while (endIdx < segments.lastIndex) {
            val curSeg = segments[endIdx]
            val curSpan = curSeg.endMs - segments[startIdx].startMs
            val trimmedCur = curSeg.text.trim()
            val endsSentence = trimmedCur.isNotEmpty() && trimmedCur.last() in SENTENCE_ENDINGS
            if (curSpan >= minDurationMs && endsSentence) break
            if (curSpan >= maxDurationMs) break
            endIdx++
        }

        // Expand slightly backward/forward if still shorter than target minDurationMs
        while (segments[endIdx].endMs - segments[startIdx].startMs < minDurationMs) {
            val expandedBack = if (startIdx > 0 && (segments[endIdx].endMs - segments[startIdx - 1].startMs) <= maxDurationMs) {
                startIdx--
                true
            } else {
                false
            }
            val expandedFwd = if (endIdx < segments.lastIndex && (segments[endIdx + 1].endMs - segments[startIdx].startMs) <= maxDurationMs) {
                endIdx++
                true
            } else {
                false
            }
            if (!expandedBack && !expandedFwd) break
        }

        val leadInPadMs = 700L
        val reactionTailMs = 1_400L
        val refinedStart = (segments[startIdx].startMs - leadInPadMs).coerceAtLeast(0L)
        var refinedEnd = (segments[endIdx].endMs + reactionTailMs).coerceAtMost(safeTotal)

        if (targetDurationMs != null && refinedEnd - refinedStart > targetDurationMs + 4_000L) {
            refinedEnd = min(safeTotal, refinedStart + targetDurationMs)
        }
        return refinedStart to max(refinedStart + 3_000L, refinedEnd).coerceAtMost(safeTotal)
    }
}

object DuplicateSuppressor {

    fun suppressDuplicates(
        rankedClips: List<HighlightClip>,
        maxClips: Int = 20,
        minTimeGapMs: Long = 3_000L,
        maxOverlapRatio: Double = 0.35,
        maxTextSimilarity: Double = 0.65
    ): List<HighlightClip> {
        val sorted = rankedClips.sortedByDescending { it.score }
        val kept = mutableListOf<HighlightClip>()

        for (candidate in sorted) {
            val isDuplicate = kept.any { existing ->
                val overlap = temporalOverlapRatio(existing.startMs, existing.endMs, candidate.startMs, candidate.endMs)
                val tooClose = kotlin.math.abs(existing.startMs - candidate.startMs) < minTimeGapMs &&
                    kotlin.math.abs(existing.endMs - candidate.endMs) < minTimeGapMs
                val textSim = jaccardSimilarity(existing.transcriptExcerpt, candidate.transcriptExcerpt)
                overlap >= maxOverlapRatio || tooClose || textSim >= maxTextSimilarity
            }
            if (!isDuplicate) {
                kept.add(candidate)
                if (kept.size >= maxClips) break
            }
        }
        return kept
    }

    fun temporalOverlapRatio(s1: Long, e1: Long, s2: Long, e2: Long): Double {
        val inter = (min(e1, e2) - max(s1, s2)).coerceAtLeast(0L)
        if (inter == 0L) return 0.0
        val minLen = min(e1 - s1, e2 - s2).coerceAtLeast(1L)
        return inter.toDouble() / minLen.toDouble()
    }

    fun jaccardSimilarity(a: String, b: String): Double {
        val tokensA = tokenize(a)
        val tokensB = tokenize(b)
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0
        val intersection = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size
        return if (union == 0) 0.0 else intersection.toDouble() / union.toDouble()
    }

    private fun tokenize(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .toSet()
}
