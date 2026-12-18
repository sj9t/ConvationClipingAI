package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.ProcessingMode
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFormattersTest {

    @Test
    fun `formatDuration formats sub-hour and multi-hour durations`() {
        assertEquals("00:00", VideoFormatters.formatDuration(-500L))
        assertEquals("00:45", VideoFormatters.formatDuration(45_000L))
        assertEquals("12:35", VideoFormatters.formatDuration((12 * 60 + 35) * 1000L))
        assertEquals("01:02:03", VideoFormatters.formatDuration((3600 + 120 + 3) * 1000L))
    }

    @Test
    fun `formatResolution swaps width and height for 90 and 270 rotations`() {
        assertEquals("1920×1080", VideoFormatters.formatResolution(1920, 1080, 0))
        assertEquals("1920×1080", VideoFormatters.formatResolution(1920, 1080, 180))
        assertEquals("1080×1920", VideoFormatters.formatResolution(1920, 1080, 90))
        assertEquals("1080×1920", VideoFormatters.formatResolution(1920, 1080, 270))
        assertEquals("Unknown", VideoFormatters.formatResolution(0, 1080, 0))
    }

    @Test
    fun `formatFileSize formats bytes to gigabytes`() {
        assertEquals("0 B", VideoFormatters.formatFileSize(0L))
        assertEquals("512 B", VideoFormatters.formatFileSize(512L))
        assertEquals("1.5 KB", VideoFormatters.formatFileSize(1536L))
        assertEquals("2.0 MB", VideoFormatters.formatFileSize(2L * 1024L * 1024L))
    }

    @Test
    fun `sanitizeProjectTitle strips extension and falls back when blank`() {
        assertEquals("podcast_ep12", VideoFormatters.sanitizeProjectTitle("podcast_ep12.mp4"))
        assertEquals("Untitled Video", VideoFormatters.sanitizeProjectTitle("   "))
        assertEquals("Untitled Video", VideoFormatters.sanitizeProjectTitle(null))
    }

    @Test
    fun `recommendProcessingMode respects ram tiers and low memory flag`() {
        val gb = 1024L * 1024L * 1024L
        assertEquals(ProcessingMode.LITE, VideoFormatters.recommendProcessingMode(4L * gb, false))
        assertEquals(ProcessingMode.LITE, VideoFormatters.recommendProcessingMode(8L * gb, true))
        assertEquals(ProcessingMode.BALANCED, VideoFormatters.recommendProcessingMode(8L * gb, false))
        assertEquals(ProcessingMode.QUALITY, VideoFormatters.recommendProcessingMode(12L * gb, false))
    }
}
