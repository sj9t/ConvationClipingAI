package com.convation.clipingai.domain.model

import kotlinx.serialization.Serializable

enum class TranscriptLanguage(
    val displayName: String,
    val whisperCode: String,
    val initialPrompt: String
) {
    HINGLISH(
        displayName = "Hinglish (Hindi + English)",
        whisperCode = "auto",
        initialPrompt = "Hindi and English mixed Hinglish conversation. Namaste, yaar, basically, actually."
    ),
    HINDI(
        displayName = "Hindi",
        whisperCode = "hi",
        initialPrompt = "यह हिंदी में बातचीत है।"
    ),
    ENGLISH(
        displayName = "English",
        whisperCode = "en",
        initialPrompt = ""
    ),
    AUTO(
        displayName = "Auto Detect",
        whisperCode = "auto",
        initialPrompt = ""
    )
}

@Serializable
data class WordTiming(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val probability: Float = 1f
)

@Serializable
data class TranscriptSegment(
    val id: Long = 0L,
    val projectId: Long,
    val segmentIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val language: String = "auto",
    val words: List<WordTiming> = emptyList()
)
