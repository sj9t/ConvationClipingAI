package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.AspectRatioFormat
import com.convation.clipingai.domain.model.HighlightCategory
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.model.YouTubeChapter
import com.convation.clipingai.domain.model.YouTubePublishCheck
import com.convation.clipingai.domain.model.YouTubeVideoSummary
import java.util.Locale

object YouTubeUtils {

    private val VIDEO_ID_REGEX = Regex(
        "(?:youtube\\.com/(?:watch\\?v=|shorts/|live/|embed/)|youtu\\.be/)([A-Za-z0-9_-]{11})"
    )

    private val CHAPTER_LINE_REGEX = Regex(
        "^\\s*(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})\\s+[-–—]?\\s*(.+?)\\s*$"
    )

    private val ISO_DURATION_REGEX = Regex(
        "^PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?$"
    )

    fun extractVideoId(inputUrl: String): String? {
        val trimmed = inputUrl.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.matches(Regex("^[A-Za-z0-9_-]{11}$"))) return trimmed
        return VIDEO_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    }

    fun isYouTubeLiveUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("/live/") || lower.contains("live=1")
    }

    fun parseIso8601DurationMs(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        val match = ISO_DURATION_REGEX.matchEntire(iso.trim()) ?: return 0L
        val h = match.groupValues[1].toLongOrNull() ?: 0L
        val m = match.groupValues[2].toLongOrNull() ?: 0L
        val s = match.groupValues[3].toLongOrNull() ?: 0L
        return ((h * 3600L) + (m * 60L) + s) * 1000L
    }

    fun parseChaptersFromDescription(description: String, totalDurationMs: Long): List<YouTubeChapter> {
        if (description.isBlank()) return emptyList()
        val rawPoints = mutableListOf<Pair<Long, String>>()
        description.lines().forEach { line ->
            val match = CHAPTER_LINE_REGEX.matchEntire(line) ?: return@forEach
            val h = match.groupValues[1].toLongOrNull() ?: 0L
            val m = match.groupValues[2].toLongOrNull() ?: 0L
            val s = match.groupValues[3].toLongOrNull() ?: 0L
            val title = match.groupValues[4].trim()
            if (title.isNotEmpty()) {
                val ms = ((h * 3600L) + (m * 60L) + s) * 1000L
                rawPoints.add(ms to title)
            }
        }
        val sorted = rawPoints.distinctBy { it.first }.sortedBy { it.first }
        if (sorted.size < 2) return emptyList()

        return sorted.mapIndexed { idx, (startMs, title) ->
            val endMs = if (idx < sorted.lastIndex) {
                sorted[idx + 1].first
            } else {
                totalDurationMs.coerceAtLeast(startMs + 1000L)
            }
            YouTubeChapter(title = title, startMs = startMs, endMs = endMs)
        }
    }

    fun searchTranscript(segments: List<TranscriptSegment>, query: String): List<TranscriptSegment> {
        val q = query.trim()
        if (q.isEmpty()) return segments
        return segments.filter { it.text.contains(q, ignoreCase = true) }
    }

    fun buildVideoAnalysisSummary(
        segments: List<TranscriptSegment>,
        highlights: List<HighlightClip>,
        chapters: List<YouTubeChapter>
    ): YouTubeVideoSummary {
        val stopWords = setOf(
            "this", "that", "with", "from", "have", "they", "what", "when", "where",
            "about", "which", "their", "there", "your", "just", "like", "know", "very",
            "really", "actually", "because", "then", "than", "into", "also", "more"
        )
        val allText = segments.joinToString(" ") { it.text }
        val topics = allText.lowercase(Locale.US)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 4 && it !in stopWords }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(6)
            .map { it.key.replaceFirstChar { ch -> ch.titlecase(Locale.US) } }

        val bestQuotes = highlights
            .filter { !it.isRejected && it.transcriptExcerpt.isNotBlank() }
            .sortedByDescending { it.score }
            .take(3)
            .map { it.transcriptExcerpt }

        val summaryText = buildString {
            if (chapters.isNotEmpty()) {
                append("Covers ${chapters.size} chapters (${chapters.take(3).joinToString(", ") { it.title }}). ")
            }
            if (segments.isNotEmpty()) {
                val opener = segments.first().text.take(120)
                val closer = segments.last().text.take(120)
                append("Opens with: \"$opener\" ")
                if (segments.size > 2) append("Concludes around: \"$closer\" ")
            }
            if (highlights.isNotEmpty()) {
                append("Identified ${highlights.count { !it.isRejected }} key highlights.")
            } else if (isEmpty()) {
                append("Run AI analysis on an authorized video stream to generate a full summary.")
            }
        }.trim()

        return YouTubeVideoSummary(
            summaryText = summaryText,
            topics = topics,
            bestQuotes = bestQuotes,
            funnyMomentsCount = highlights.count { !it.isRejected && it.category == HighlightCategory.FUNNY_MOMENT },
            educationalCount = highlights.count { !it.isRejected && it.category == HighlightCategory.EDUCATIONAL_INSIGHT },
            importantMomentsCount = highlights.count { !it.isRejected && it.score >= 75 }
        )
    }

    fun validateYouTubeShortsExport(
        aspectRatio: AspectRatioFormat,
        durationMs: Long
    ): YouTubePublishCheck {
        val durationSec = (durationMs / 1000L).coerceAtLeast(0L)
        val isVertical = aspectRatio == AspectRatioFormat.RATIO_9_16
        val withinLimit = durationSec in 1L..180L
        val warnings = buildList {
            if (!isVertical) add("YouTube Shorts require 9:16 vertical aspect ratio (selected ${aspectRatio.label}).")
            if (durationSec > 180L) add("Duration (${durationSec}s) exceeds the 3-minute (180s) YouTube Shorts maximum.")
            if (durationSec < 1L) add("Clip duration is under 1 second.")
        }
        return YouTubePublishCheck(
            isVertical916 = isVertical,
            isWithinShortsLimit = withinLimit,
            durationSec = durationSec,
            warnings = warnings
        )
    }
}
