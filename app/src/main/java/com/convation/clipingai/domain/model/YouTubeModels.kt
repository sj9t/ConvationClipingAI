package com.convation.clipingai.domain.model

enum class YouTubeLiveStatus(val label: String) {
    NONE("VOD / Not Live"),
    LIVE("LIVE"),
    UPCOMING("Upcoming"),
    ENDED("Stream Ended"),
    UNKNOWN("Status Unknown")
}

data class YouTubeChapter(
    val title: String,
    val startMs: Long,
    val endMs: Long
)

data class YouTubeVideoMetadata(
    val videoId: String,
    val sourceUrl: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
    val description: String = "",
    val chapters: List<YouTubeChapter> = emptyList(),
    val liveStatus: YouTubeLiveStatus = YouTubeLiveStatus.UNKNOWN,
    val accessNote: String = "",
    val isAuthorizedStreamAvailable: Boolean = false,
    val directStreamUrl: String? = null
)

data class YouTubeVideoSummary(
    val summaryText: String,
    val topics: List<String>,
    val bestQuotes: List<String>,
    val funnyMomentsCount: Int,
    val educationalCount: Int,
    val importantMomentsCount: Int
)

enum class YouTubeShortsPreset(val label: String, val maxSeconds: Int) {
    S15("15s Short", 15),
    S30("30s Short", 30),
    S60("60s Short", 60),
    S180("3m Short", 180)
}

data class YouTubePublishCheck(
    val isVertical916: Boolean,
    val isWithinShortsLimit: Boolean,
    val durationSec: Long,
    val warnings: List<String>
)

enum class LiveClippingControlMode(val displayName: String, val summary: String) {
    MANUAL("Manual", "You tap Capture to save the current rolling buffer."),
    ASSISTED("Assisted", "AI detects moments and asks you to approve saving."),
    AUTOMATIC("Automatic", "AI automatically captures and saves clips meeting your score threshold.")
}

enum class LiveMonitorState(val label: String) {
    IDLE("Idle"),
    CONNECTING("Connecting"),
    MONITORING("Monitoring Live"),
    RECONNECTING("Reconnecting"),
    UNSUPPORTED("Authorization Required"),
    DISCONNECTED("Disconnected")
}

data class LiveDetectedEvent(
    val id: String,
    val streamTimestampMs: Long,
    val category: HighlightCategory,
    val score: Int,
    val title: String,
    val reason: String,
    val transcript: String,
    val awaitingApproval: Boolean,
    val isSaved: Boolean,
    val savedProjectId: Long? = null,
    val savedClipPath: String? = null
)
