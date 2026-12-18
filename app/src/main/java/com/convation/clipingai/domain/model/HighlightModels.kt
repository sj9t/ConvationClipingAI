package com.convation.clipingai.domain.model

import kotlinx.serialization.Serializable

enum class HighlightCategory(val displayName: String) {
    UNEXPECTED_STATEMENT("Unexpected statement"),
    CONTROVERSIAL_DEBATE("Controversial debate"),
    FUNNY_MOMENT("Funny moment"),
    EMOTIONAL_STORY("Emotional story"),
    STRONG_ARGUMENT("Strong argument"),
    EDUCATIONAL_INSIGHT("Educational insight"),
    GAMING_CLUTCH("Clutch / action"),
    REACTION("Strong reaction"),
    MEMORABLE_QUOTE("Memorable quote"),
    GENERAL_HIGHLIGHT("Engaging moment")
}

enum class DurationPreset(val label: String, val targetSeconds: Int?) {
    AI_RECOMMENDED("AI Ideal", null),
    S15("15s", 15),
    S20("20s", 20),
    S30("30s", 30),
    S45("45s", 45),
    S60("60s", 60),
    S90("90s", 90),
    S120("120s", 120),
    CUSTOM("Custom", null)
}

@Serializable
data class FactorBreakdown(
    val semantic: Double,
    val emotion: Double,
    val audio: Double,
    val visual: Double,
    val standalone: Double,
    val hook: Double,
    val scene: Double
)

@Serializable
data class GeneratedHooks(
    val openingHooks: List<String> = emptyList(),
    val videoTitles: List<String> = emptyList(),
    val shortDescription: String = "",
    val hashtags: List<String> = emptyList(),
    val youtubeShortsTitle: String = "",
    val instagramReelCaption: String = ""
)

data class HighlightClip(
    val id: Long = 0L,
    val projectId: Long,
    val startMs: Long,
    val endMs: Long,
    val score: Int,
    val category: HighlightCategory,
    val reason: String,
    val transcriptExcerpt: String,
    val breakdown: FactorBreakdown,
    val hooks: GeneratedHooks = GeneratedHooks(),
    val isSelected: Boolean = true,
    val isRejected: Boolean = false,
    val exportedPath: String? = null
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}
