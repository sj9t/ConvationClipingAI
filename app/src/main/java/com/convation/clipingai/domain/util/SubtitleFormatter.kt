package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.TranscriptSegment
import java.util.Locale

object SubtitleFormatter {

    fun cleanAndPunctuate(rawText: String): String {
        val normalized = rawText.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return ""
        val firstChar = normalized.first()
        val capitalized = if (firstChar.isLetter() && firstChar.isLowerCase()) {
            firstChar.titlecase(Locale.getDefault()) + normalized.drop(1)
        } else {
            normalized
        }
        val lastChar = capitalized.last()
        return if (lastChar in charArrayOf('.', '!', '?', '।')) {
            capitalized
        } else {
            "$capitalized."
        }
    }

    fun wrapLines(text: String, maxCharsPerLine: Int = 26): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()

        val lines = mutableListOf<String>()
        var current = StringBuilder()

        for (word in words) {
            if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= maxCharsPerLine) {
                current.append(' ').append(word)
            } else {
                lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) {
            lines.add(current.toString())
        }
        return lines
    }

    fun toSrt(segments: List<TranscriptSegment>): String {
        if (segments.isEmpty()) return ""
        val sb = StringBuilder()
        segments.forEachIndexed { idx, seg ->
            val cleaned = cleanAndPunctuate(seg.text)
            if (cleaned.isNotEmpty()) {
                sb.append(idx + 1).append('\n')
                sb.append(formatSrtTime(seg.startMs))
                    .append(" --> ")
                    .append(formatSrtTime(seg.endMs))
                    .append('\n')
                sb.append(wrapLines(cleaned, maxCharsPerLine = 38).joinToString("\n"))
                sb.append("\n\n")
            }
        }
        return sb.toString().trimEnd() + "\n"
    }

    private fun formatSrtTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1000L
        val millis = safe % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }
}
