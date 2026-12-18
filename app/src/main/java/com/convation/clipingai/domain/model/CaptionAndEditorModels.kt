package com.convation.clipingai.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class CaptionTemplate(
    val displayName: String,
    val defaultTextColor: Int,
    val defaultHighlightColor: Int,
    val defaultOutlineColor: Int,
    val defaultBgColor: Int,
    val uppercase: Boolean
) {
    BOLD_VIRAL(
        displayName = "Bold Viral",
        defaultTextColor = 0xFFFFFFFF.toInt(),
        defaultHighlightColor = 0xFFFACC15.toInt(),
        defaultOutlineColor = 0xFF000000.toInt(),
        defaultBgColor = 0x00000000,
        uppercase = true
    ),
    MINIMAL(
        displayName = "Minimal",
        defaultTextColor = 0xFFF3F4F6.toInt(),
        defaultHighlightColor = 0xFF38BDF8.toInt(),
        defaultOutlineColor = 0xFF111827.toInt(),
        defaultBgColor = 0x880B0E14.toInt(),
        uppercase = false
    ),
    GAMING(
        displayName = "Gaming",
        defaultTextColor = 0xFFFFFFFF.toInt(),
        defaultHighlightColor = 0xFF22C55E.toInt(),
        defaultOutlineColor = 0xFF052E16.toInt(),
        defaultBgColor = 0xAA090D16.toInt(),
        uppercase = true
    ),
    CINEMATIC(
        displayName = "Cinematic",
        defaultTextColor = 0xFFFDF6E3.toInt(),
        defaultHighlightColor = 0xFFF59E0B.toInt(),
        defaultOutlineColor = 0xFF000000.toInt(),
        defaultBgColor = 0x00000000,
        uppercase = false
    ),
    NEON(
        displayName = "Neon",
        defaultTextColor = 0xFFE0F2FE.toInt(),
        defaultHighlightColor = 0xFF22D3EE.toInt(),
        defaultOutlineColor = 0xFF083344.toInt(),
        defaultBgColor = 0x99020617.toInt(),
        uppercase = true
    ),
    MODERN_PODCAST(
        displayName = "Modern Podcast",
        defaultTextColor = 0xFFFFFFFF.toInt(),
        defaultHighlightColor = 0xFF60A5FA.toInt(),
        defaultOutlineColor = 0xFF0F172A.toInt(),
        defaultBgColor = 0xCC111827.toInt(),
        uppercase = false
    ),
    CLASSIC_SUBTITLE(
        displayName = "Classic Subtitle",
        defaultTextColor = 0xFFFFFFFF.toInt(),
        defaultHighlightColor = 0xFFFFFFFF.toInt(),
        defaultOutlineColor = 0xFF000000.toInt(),
        defaultBgColor = 0xB3000000.toInt(),
        uppercase = false
    )
}

@Serializable
data class CaptionStyleConfig(
    val template: CaptionTemplate = CaptionTemplate.BOLD_VIRAL,
    val enabled: Boolean = true,
    val karaokeWordHighlight: Boolean = true,
    val fontSizeSp: Float = 24f,
    val textColorArgb: Int = CaptionTemplate.BOLD_VIRAL.defaultTextColor,
    val highlightColorArgb: Int = CaptionTemplate.BOLD_VIRAL.defaultHighlightColor,
    val outlineColorArgb: Int = CaptionTemplate.BOLD_VIRAL.defaultOutlineColor,
    val outlineWidthPx: Float = 6f,
    val shadowRadiusPx: Float = 4f,
    val verticalPositionFraction: Float = 0.78f,
    val animationSpeed: Float = 1.0f
)

enum class AspectRatioFormat(val label: String, val ratioWidth: Int, val ratioHeight: Int) {
    RATIO_9_16("9:16", 9, 16),
    RATIO_16_9("16:9", 16, 9),
    RATIO_1_1("1:1", 1, 1),
    RATIO_4_5("4:5", 4, 5);

    val aspectFloat: Float get() = ratioWidth.toFloat() / ratioHeight.toFloat()
}

enum class ReframeMode(val displayName: String) {
    SMART_FACE_TRACK("Smart Face Track"),
    SPEAKER_CENTER("Center Speaker"),
    BLUR_BACKGROUND("Blur Background"),
    ORIGINAL("Original Fit"),
    MANUAL("Manual Offset")
}

enum class TransitionType(val displayName: String) {
    NONE("Cut"),
    FADE("Fade In/Out")
}

data class EditorClipItem(
    val id: String,
    val sourceUri: String,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val speed: Float = 1.0f
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(500L)
}

data class TextOverlayConfig(
    val id: String,
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val verticalPositionFraction: Float = 0.16f,
    val colorArgb: Int = 0xFFFFFFFF.toInt()
)

data class ExportConfig(
    val resolution: ExportResolution = ExportResolution.P1080,
    val aspectRatio: AspectRatioFormat = AspectRatioFormat.RATIO_9_16,
    val reframeMode: ReframeMode = ReframeMode.SMART_FACE_TRACK,
    val manualHorizontalOffset: Float = 0f,
    val videoBitrateMbps: Int = 8,
    val includeCaptions: Boolean = true,
    val watermarkText: String = "",
    val musicUri: String? = null,
    val musicVolume: Float = 0.25f,
    val sourceAudioVolume: Float = 1.0f,
    val transitionType: TransitionType = TransitionType.NONE
)
