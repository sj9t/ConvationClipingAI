package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.TranscriptSegment

data class ClipQualityReport(
    val passed: Boolean,
    val issues: List<String>
) {
    val summary: String
        get() = if (passed) "Verified" else issues.joinToString(" • ")
}

object ClipQualityChecker {

    private val SENTENCE_ENDINGS = charArrayOf('.', '!', '?', '।')

    fun inspect(
        clip: HighlightClip,
        segmentsInClip: List<TranscriptSegment>,
        audioSyncDriftMs: Long = 0L
    ): ClipQualityReport {
        val issues = mutableListOf<String>()

        if (clip.durationMs < 5_000L) {
            issues.add("Clip shorter than 5s")
        }

        val text = clip.transcriptExcerpt.trim()
        if (text.isNotBlank() && !text.startsWith("[")) {
            val firstChar = text.first()
            if (firstChar.isLetter() && firstChar.isLowerCase()) {
                issues.add("Starts mid-sentence")
            }
            if (text.last() !in SENTENCE_ENDINGS) {
                issues.add("Incomplete trailing sentence")
            }
        }

        if (segmentsInClip.isNotEmpty()) {
            val firstSeg = segmentsInClip.first()
            val lastSeg = segmentsInClip.last()
            if (firstSeg.startMs < clip.startMs - 400L || lastSeg.endMs > clip.endMs + 400L) {
                issues.add("Abrupt speech cut")
            }
        }

        if (kotlin.math.abs(audioSyncDriftMs) > 150L) {
            issues.add("A/V sync drift ${audioSyncDriftMs}ms")
        }

        return ClipQualityReport(
            passed = issues.isEmpty(),
            issues = issues
        )
    }
}
