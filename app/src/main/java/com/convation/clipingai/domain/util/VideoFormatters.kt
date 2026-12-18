package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.ProcessingMode
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

object VideoFormatters {

    fun formatDuration(durationMs: Long): String {
        val safeMs = max(0L, durationMs)
        val totalSeconds = safeMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024.0 && index < units.lastIndex) {
            value /= 1024.0
            index++
        }
        return if (index == 0) {
            "${bytes} B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[index])
        }
    }

    fun formatBitrate(bitrateBps: Long?): String {
        if (bitrateBps == null || bitrateBps <= 0L) return "Unknown"
        val mbps = bitrateBps / 1_000_000.0
        return if (mbps >= 1.0) {
            String.format(Locale.US, "%.1f Mbps", mbps)
        } else {
            "${(bitrateBps / 1000.0).roundToInt()} kbps"
        }
    }

    fun formatResolution(width: Int, height: Int, rotationDegrees: Int): String {
        if (width <= 0 || height <= 0) return "Unknown"
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val w = if (rotated) height else width
        val h = if (rotated) width else height
        return "${w}×${h}"
    }

    fun sanitizeProjectTitle(rawName: String?): String {
        val trimmed = rawName?.trim().orEmpty()
        if (trimmed.isEmpty()) return "Untitled Video"
        val withoutExt = trimmed.substringBeforeLast('.', trimmed).ifBlank { trimmed }
        return withoutExt.take(80)
    }

    fun recommendProcessingMode(totalRamBytes: Long, isLowMemoryDevice: Boolean): ProcessingMode {
        val ramGb = totalRamBytes / (1024.0 * 1024.0 * 1024.0)
        return when {
            isLowMemoryDevice || ramGb < 5.5 -> ProcessingMode.LITE
            ramGb < 9.5 -> ProcessingMode.BALANCED
            else -> ProcessingMode.QUALITY
        }
    }
}
