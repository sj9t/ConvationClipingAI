package com.convation.clipingai.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.convation.clipingai.domain.model.CaptionTemplate
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.DurationPreset
import com.convation.clipingai.domain.model.ExportResolution
import com.convation.clipingai.domain.model.HighlightWeights
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.TranscriptLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "studio_settings")

data class StudioSettings(
    val defaultClippingMode: ClippingMode = ClippingMode.GENERAL,
    val defaultProcessingMode: ProcessingMode = ProcessingMode.BALANCED,
    val defaultExportResolution: ExportResolution = ExportResolution.P1080,
    val defaultDurationPreset: DurationPreset = DurationPreset.AI_RECOMMENDED,
    val defaultCaptionTemplate: CaptionTemplate = CaptionTemplate.BOLD_VIRAL,
    val defaultTranscriptLanguage: TranscriptLanguage = TranscriptLanguage.HINGLISH,
    val preferHardwareAcceleration: Boolean = true,
    val highlightWeights: HighlightWeights = HighlightWeights.DEFAULT,
    val youtubeApiKey: String = ""
)

class SettingsRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    val settingsFlow: Flow<StudioSettings> = context.settingsDataStore.data.map { prefs ->
        StudioSettings(
            defaultClippingMode = enumOrDefault(prefs[KEY_CLIPPING_MODE], ClippingMode.GENERAL),
            defaultProcessingMode = enumOrDefault(prefs[KEY_PROCESSING_MODE], ProcessingMode.BALANCED),
            defaultExportResolution = enumOrDefault(prefs[KEY_EXPORT_RESOLUTION], ExportResolution.P1080),
            defaultDurationPreset = enumOrDefault(prefs[KEY_DURATION_PRESET], DurationPreset.AI_RECOMMENDED),
            defaultCaptionTemplate = enumOrDefault(prefs[KEY_CAPTION_TEMPLATE], CaptionTemplate.BOLD_VIRAL),
            defaultTranscriptLanguage = enumOrDefault(prefs[KEY_TRANSCRIPT_LANG], TranscriptLanguage.HINGLISH),
            preferHardwareAcceleration = prefs[KEY_HARDWARE_ACCEL] ?: true,
            highlightWeights = prefs[KEY_HIGHLIGHT_WEIGHTS]?.let { raw ->
                runCatching { json.decodeFromString<HighlightWeights>(raw) }
                    .getOrNull()
                    ?.takeIf { it.isValid }
            } ?: HighlightWeights.DEFAULT,
            youtubeApiKey = prefs[KEY_YOUTUBE_API_KEY] ?: ""
        )
    }

    suspend fun setDefaultClippingMode(mode: ClippingMode) {
        context.settingsDataStore.edit { it[KEY_CLIPPING_MODE] = mode.name }
    }

    suspend fun setDefaultProcessingMode(mode: ProcessingMode) {
        context.settingsDataStore.edit { it[KEY_PROCESSING_MODE] = mode.name }
    }

    suspend fun setDefaultExportResolution(resolution: ExportResolution) {
        context.settingsDataStore.edit { it[KEY_EXPORT_RESOLUTION] = resolution.name }
    }

    suspend fun setDefaultDurationPreset(preset: DurationPreset) {
        context.settingsDataStore.edit { it[KEY_DURATION_PRESET] = preset.name }
    }

    suspend fun setDefaultCaptionTemplate(template: CaptionTemplate) {
        context.settingsDataStore.edit { it[KEY_CAPTION_TEMPLATE] = template.name }
    }

    suspend fun setDefaultTranscriptLanguage(language: TranscriptLanguage) {
        context.settingsDataStore.edit { it[KEY_TRANSCRIPT_LANG] = language.name }
    }

    suspend fun setPreferHardwareAcceleration(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_HARDWARE_ACCEL] = enabled }
    }

    suspend fun setYoutubeApiKey(apiKey: String) {
        context.settingsDataStore.edit { it[KEY_YOUTUBE_API_KEY] = apiKey.trim() }
    }

    suspend fun setHighlightWeights(weights: HighlightWeights): Boolean {
        if (!weights.isValid) return false
        context.settingsDataStore.edit {
            it[KEY_HIGHLIGHT_WEIGHTS] = json.encodeToString(weights)
        }
        return true
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T =
        raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback

    companion object {
        private val KEY_CLIPPING_MODE = stringPreferencesKey("default_clipping_mode")
        private val KEY_PROCESSING_MODE = stringPreferencesKey("default_processing_mode")
        private val KEY_EXPORT_RESOLUTION = stringPreferencesKey("default_export_resolution")
        private val KEY_DURATION_PRESET = stringPreferencesKey("default_duration_preset")
        private val KEY_CAPTION_TEMPLATE = stringPreferencesKey("default_caption_template")
        private val KEY_TRANSCRIPT_LANG = stringPreferencesKey("default_transcript_lang")
        private val KEY_HARDWARE_ACCEL = booleanPreferencesKey("prefer_hardware_accel")
        private val KEY_HIGHLIGHT_WEIGHTS = stringPreferencesKey("highlight_weights_json")
        private val KEY_YOUTUBE_API_KEY = stringPreferencesKey("youtube_api_key")
    }
}
