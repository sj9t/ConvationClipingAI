package com.convation.clipingai.data.ai

import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.GeneratedHooks
import com.convation.clipingai.domain.model.HighlightCategory
import kotlinx.serialization.json.Json

class HookTitleGenerator {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Generates hooks, titles, Shorts/Reels captions, and hashtags strictly grounded
     * in the actual transcript text (never fabricating events or claims).
     */
    fun generate(
        transcript: String,
        category: HighlightCategory,
        clippingMode: ClippingMode,
        useLoadedVlm: Boolean
    ): GeneratedHooks {
        val cleaned = transcript.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isBlank()) {
            return GeneratedHooks(
                openingHooks = listOf("Watch This Moment"),
                videoTitles = listOf("${clippingMode.displayName} Highlight"),
                shortDescription = "Clipped directly from the source video.",
                hashtags = listOf("#shorts", "#clips", "#${clippingMode.name.lowercase()}"),
                youtubeShortsTitle = "${clippingMode.displayName} Highlight #shorts",
                instagramReelCaption = "${clippingMode.displayName} moment from the full video."
            )
        }

        if (useLoadedVlm) {
            val sys = "Generate strictly transcript-grounded short-form metadata in JSON only: {\"openingHooks\":[...],\"videoTitles\":[...],\"shortDescription\":\"...\",\"hashtags\":[...],\"youtubeShortsTitle\":\"...\",\"instagramReelCaption\":\"...\"}. Never invent statements not present in the transcript."
            val raw = VlmNativeBridge.generateText(
                systemPrompt = sys,
                userPrompt = "Mode: ${clippingMode.displayName}, Category: ${category.displayName}\nTranscript: ${cleaned.take(700)}",
                maxTokens = 260,
                temperature = 0.25f
            )
            val jsonBlock = Regex("\\{.*\\}", RegexOption.DOT_MATCHES_ALL).find(raw)?.value
            if (jsonBlock != null) {
                runCatching { json.decodeFromString<GeneratedHooks>(jsonBlock) }
                    .getOrNull()
                    ?.takeIf { it.videoTitles.isNotEmpty() }
                    ?.let { return it }
            }
        }

        val sentences = cleaned.split(Regex("(?<=[.!?।])\\s+")).filter { it.isNotBlank() }
        val leadSentence = (sentences.firstOrNull() ?: cleaned).take(72).trimEnd('.', ',', ' ')
        val keyKeywords = cleaned.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 4 }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(4)
            .map { "#${it.key}" }

        val hookLead = when (category) {
            HighlightCategory.UNEXPECTED_STATEMENT -> "Wait Until You Hear This:"
            HighlightCategory.CONTROVERSIAL_DEBATE -> "The Real Debate Here:"
            HighlightCategory.FUNNY_MOMENT -> "This Caught Everyone Off Guard:"
            HighlightCategory.EDUCATIONAL_INSIGHT -> "Here Is What Matters:"
            HighlightCategory.GAMING_CLUTCH -> "Watch How This Played Out:"
            else -> "Listen Closely To This:"
        }

        val openingHooks = listOf(
            hookLead,
            "\"$leadSentence\"",
            "The Key Takeaway (${clippingMode.displayName})"
        )

        val videoTitles = listOf(
            leadSentence.ifBlank { "${clippingMode.displayName} Highlight" },
            "$hookLead $leadSentence".take(85),
            "${category.displayName}: ${sentences.lastOrNull()?.take(48) ?: leadSentence}"
        )

        val hashtags = (listOf("#${clippingMode.name.lowercase()}", "#shorts", "#reels") + keyKeywords)
            .distinct()
            .take(7)

        return GeneratedHooks(
            openingHooks = openingHooks,
            videoTitles = videoTitles,
            shortDescription = cleaned.take(155),
            hashtags = hashtags,
            youtubeShortsTitle = "${leadSentence.take(65)} #shorts",
            instagramReelCaption = "$hookLead \"$leadSentence\"\n\n${hashtags.joinToString(" ")}"
        )
    }
}
