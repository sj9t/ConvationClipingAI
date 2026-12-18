package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.TranscriptSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleFormatterTest {

    @Test
    fun `cleanAndPunctuate normalizes whitespace and appends period when missing`() {
        assertEquals("Hello world.", SubtitleFormatter.cleanAndPunctuate("  hello   world "))
        assertEquals("Wait what?", SubtitleFormatter.cleanAndPunctuate("wait what?"))
        assertEquals("यह सही है।", SubtitleFormatter.cleanAndPunctuate("यह सही है।"))
        assertEquals("", SubtitleFormatter.cleanAndPunctuate("   "))
    }

    @Test
    fun `wrapLines splits long captions within max line width`() {
        val lines = SubtitleFormatter.wrapLines(
            "This is a genuinely interesting explanation about mobile AI models",
            maxCharsPerLine = 22
        )
        assertTrue(lines.size >= 3)
        assertTrue(lines.all { it.length <= 22 })
    }

    @Test
    fun `toSrt formats valid numbered SRT blocks`() {
        val srt = SubtitleFormatter.toSrt(
            listOf(
                TranscriptSegment(
                    projectId = 1L,
                    segmentIndex = 0,
                    startMs = 1_250L,
                    endMs = 4_500L,
                    text = "first line"
                ),
                TranscriptSegment(
                    projectId = 1L,
                    segmentIndex = 1,
                    startMs = 65_000L,
                    endMs = 68_100L,
                    text = "second line!"
                )
            )
        )
        assertTrue(srt.contains("1\n00:00:01,250 --> 00:00:04,500\nFirst line."))
        assertTrue(srt.contains("2\n00:01:05,000 --> 00:01:08,100\nSecond line!"))
    }
}
