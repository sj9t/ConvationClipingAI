package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.FactorBreakdown
import com.convation.clipingai.domain.model.HighlightCategory
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.TranscriptSegment
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipQualityCheckerTest {

    @Test
    fun `inspect detects incomplete sentences and abrupt speech cuts`() {
        val breakdown = FactorBreakdown(70.0, 70.0, 70.0, 70.0, 70.0, 70.0, 70.0)
        val poorClip = HighlightClip(
            projectId = 1L,
            startMs = 10_000L,
            endMs = 20_000L,
            score = 80,
            category = HighlightCategory.GENERAL_HIGHLIGHT,
            reason = "Test",
            transcriptExcerpt = "started mid sentence without punctuation",
            breakdown = breakdown
        )
        val segs = listOf(
            TranscriptSegment(projectId = 1L, segmentIndex = 0, startMs = 9_000L, endMs = 21_500L, text = "started mid sentence")
        )

        val badReport = ClipQualityChecker.inspect(poorClip, segs, audioSyncDriftMs = 220L)
        assertFalse(badReport.passed)
        assertTrue(badReport.issues.any { it.contains("mid-sentence") })
        assertTrue(badReport.issues.any { it.contains("Incomplete") })
        assertTrue(badReport.issues.any { it.contains("Abrupt") })
        assertTrue(badReport.issues.any { it.contains("sync drift") })

        val cleanClip = poorClip.copy(transcriptExcerpt = "Complete sentence from start to finish.")
        val cleanSegs = listOf(
            TranscriptSegment(projectId = 1L, segmentIndex = 0, startMs = 10_200L, endMs = 19_500L, text = "Complete sentence from start to finish.")
        )
        val goodReport = ClipQualityChecker.inspect(cleanClip, cleanSegs, audioSyncDriftMs = 12L)
        assertTrue(goodReport.passed)
    }
}
