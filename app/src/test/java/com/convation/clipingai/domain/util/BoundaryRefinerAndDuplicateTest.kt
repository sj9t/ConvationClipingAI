package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.DurationPreset
import com.convation.clipingai.domain.model.FactorBreakdown
import com.convation.clipingai.domain.model.HighlightCategory
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.TranscriptSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundaryRefinerAndDuplicateTest {

    @Test
    fun `refineWindow expands backward to sentence start and preserves sentence completion`() {
        val segments = listOf(
            TranscriptSegment(projectId = 1, segmentIndex = 0, startMs = 0L, endMs = 4_000L, text = "Intro done."),
            TranscriptSegment(projectId = 1, segmentIndex = 1, startMs = 4_500L, endMs = 9_000L, text = "Here is the setup"),
            TranscriptSegment(projectId = 1, segmentIndex = 2, startMs = 9_100L, endMs = 17_000L, text = "and here is the big reveal!"),
            TranscriptSegment(projectId = 1, segmentIndex = 3, startMs = 17_500L, endMs = 24_000L, text = "Next unrelated topic.")
        )

        val (startMs, endMs) = BoundaryRefiner.refineWindow(
            anchorStartMs = 10_000L,
            anchorEndMs = 15_000L,
            videoDurationMs = 60_000L,
            segments = segments,
            durationPreset = DurationPreset.AI_RECOMMENDED
        )

        // Should start shortly before segment 1 (4500 - 700 = 3800) instead of cutting mid-sentence at 10000
        assertTrue(startMs <= 4_500L)
        // Should include sentence end at 17000 plus reaction tail
        assertTrue(endMs >= 17_000L)
    }

    @Test
    fun `suppressDuplicates removes overlapping or text-similar lower-scoring clips`() {
        val breakdown = FactorBreakdown(80.0, 70.0, 70.0, 60.0, 80.0, 70.0, 70.0)
        val c1 = HighlightClip(
            id = 1,
            projectId = 1,
            startMs = 10_000L,
            endMs = 35_000L,
            score = 92,
            category = HighlightCategory.UNEXPECTED_STATEMENT,
            reason = "Top moment",
            transcriptExcerpt = "Nobody expected this sudden turn in the discussion today",
            breakdown = breakdown
        )
        val c2Duplicate = HighlightClip(
            id = 2,
            projectId = 1,
            startMs = 14_000L,
            endMs = 38_000L,
            score = 78,
            category = HighlightCategory.UNEXPECTED_STATEMENT,
            reason = "Overlapping",
            transcriptExcerpt = "Nobody expected this sudden turn in the discussion today",
            breakdown = breakdown
        )
        val c3Distinct = HighlightClip(
            id = 3,
            projectId = 1,
            startMs = 120_000L,
            endMs = 150_000L,
            score = 85,
            category = HighlightCategory.FUNNY_MOMENT,
            reason = "Distinct funny story",
            transcriptExcerpt = "Wait until you hear what happened during the live stream finale",
            breakdown = breakdown
        )

        val kept = DuplicateSuppressor.suppressDuplicates(listOf(c2Duplicate, c3Distinct, c1))
        assertEquals(2, kept.size)
        assertEquals(1L, kept[0].id)
        assertEquals(3L, kept[1].id)
    }
}
