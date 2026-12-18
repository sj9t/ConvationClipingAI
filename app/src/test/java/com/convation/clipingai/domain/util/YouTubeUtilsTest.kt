package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.AspectRatioFormat
import com.convation.clipingai.domain.model.TranscriptSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeUtilsTest {

    @Test
    fun `extractVideoId handles watch, short, live, embed, and youtu_be urls`() {
        assertEquals("dQw4w9WgXcQ", YouTubeUtils.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUtils.extractVideoId("https://youtu.be/dQw4w9WgXcQ?t=42"))
        assertEquals("dQw4w9WgXcQ", YouTubeUtils.extractVideoId("https://youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUtils.extractVideoId("https://www.youtube.com/live/dQw4w9WgXcQ?feature=share"))
        assertNull(YouTubeUtils.extractVideoId("https://example.com/not-youtube"))
    }

    @Test
    fun `parseIso8601DurationMs parses hours minutes seconds`() {
        assertEquals(0L, YouTubeUtils.parseIso8601DurationMs(null))
        assertEquals(45_000L, YouTubeUtils.parseIso8601DurationMs("PT45S"))
        assertEquals((12 * 60 + 5) * 1000L, YouTubeUtils.parseIso8601DurationMs("PT12M5S"))
        assertEquals((3600 + 2 * 60 + 30) * 1000L, YouTubeUtils.parseIso8601DurationMs("PT1H2M30S"))
    }

    @Test
    fun `parseChaptersFromDescription extracts chapter ranges`() {
        val desc = """
            00:00 Intro
            02:15 Main Debate
            15:30 Final Conclusion
        """.trimIndent()
        val chapters = YouTubeUtils.parseChaptersFromDescription(desc, 20 * 60_000L)
        assertEquals(3, chapters.size)
        assertEquals("Intro", chapters[0].title)
        assertEquals(0L, chapters[0].startMs)
        assertEquals(135_000L, chapters[0].endMs)
        assertEquals(20 * 60_000L, chapters[2].endMs)
    }

    @Test
    fun `searchTranscript and validateYouTubeShortsExport behave accurately`() {
        val segments = listOf(
            TranscriptSegment(projectId = 1, segmentIndex = 0, startMs = 0, endMs = 3000, text = "Kotlin compose performance"),
            TranscriptSegment(projectId = 1, segmentIndex = 1, startMs = 3000, endMs = 6000, text = "Whisper offline speech")
        )
        assertEquals(1, YouTubeUtils.searchTranscript(segments, "whisper").size)

        val valid = YouTubeUtils.validateYouTubeShortsExport(AspectRatioFormat.RATIO_9_16, 45_000L)
        assertTrue(valid.isVertical916)
        assertTrue(valid.isWithinShortsLimit)
        assertTrue(valid.warnings.isEmpty())

        val invalid = YouTubeUtils.validateYouTubeShortsExport(AspectRatioFormat.RATIO_16_9, 200_000L)
        assertFalse(invalid.isVertical916)
        assertFalse(invalid.isWithinShortsLimit)
        assertEquals(2, invalid.warnings.size)
    }
}
