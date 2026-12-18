package com.convation.clipingai.domain.model

enum class ClippingMode(
    val displayName: String,
    val focusSummary: String
) {
    GENERAL(
        displayName = "General",
        focusSummary = "Balanced detection of engaging, standalone moments."
    ),
    PODCAST(
        displayName = "Podcast",
        focusSummary = "Opinions, debates, funny remarks, strong arguments, quotes, stories."
    ),
    GAMING(
        displayName = "Gaming",
        focusSummary = "Clutches, eliminations, funny fails, intense action, reactions."
    ),
    INTERVIEW(
        displayName = "Interview",
        focusSummary = "Key questions, surprising answers, emotional or bold statements."
    ),
    EDUCATIONAL(
        displayName = "Educational",
        focusSummary = "Clear explanations, facts, discoveries, complete lessons, tips."
    ),
    ENTERTAINMENT(
        displayName = "Entertainment",
        focusSummary = "Reactions, humor, surprises, dramatic beats, interactions."
    )
}

enum class ProcessingMode(
    val displayName: String,
    val summary: String,
    val recommendedMinRamGb: Int
) {
    LITE(
        displayName = "Lite",
        summary = "CPU-friendly sequential pass, sparse frame sampling, lowest RAM usage.",
        recommendedMinRamGb = 4
    ),
    BALANCED(
        displayName = "Balanced",
        summary = "Audio + visual sampling with quantized sequential model execution.",
        recommendedMinRamGb = 6
    ),
    QUALITY(
        displayName = "Quality",
        summary = "Dense frame sampling and full contextual scoring (higher memory & time).",
        recommendedMinRamGb = 10
    )
}

enum class ExportResolution(val label: String, val targetShortSidePx: Int?) {
    P720("720p", 720),
    P1080("1080p", 1080),
    ORIGINAL("Original", null)
}

enum class AnalysisStatus(val label: String) {
    IMPORTED("Imported"),
    UNAVAILABLE("Source Unavailable")
}
