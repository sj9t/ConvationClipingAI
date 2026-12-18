package com.convation.clipingai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.convation.clipingai.data.local.StudioSettings
import com.convation.clipingai.domain.model.CaptionTemplate
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.DurationPreset
import com.convation.clipingai.domain.model.ExportResolution
import com.convation.clipingai.domain.model.HighlightWeights
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.TranscriptLanguage
import com.convation.clipingai.ui.components.StatusChip
import com.convation.clipingai.ui.theme.StudioColors
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: StudioSettings,
    onSetDefaultClippingMode: (ClippingMode) -> Unit,
    onSetDefaultProcessingMode: (ProcessingMode) -> Unit,
    onSetDefaultExportResolution: (ExportResolution) -> Unit,
    onSetDefaultDurationPreset: (DurationPreset) -> Unit,
    onSetDefaultCaptionTemplate: (CaptionTemplate) -> Unit,
    onSetDefaultTranscriptLanguage: (TranscriptLanguage) -> Unit,
    onSetPreferHardwareAcceleration: (Boolean) -> Unit,
    onSetYoutubeApiKey: (String) -> Unit,
    onSaveHighlightWeights: (HighlightWeights) -> Unit,
    modifier: Modifier = Modifier
) {
    var draftWeights by remember(settings.highlightWeights) {
        mutableStateOf(settings.highlightWeights)
    }
    var draftYtApiKey by remember(settings.youtubeApiKey) {
        mutableStateOf(settings.youtubeApiKey)
    }

    LaunchedEffect(settings.highlightWeights) {
        draftWeights = settings.highlightWeights
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(text = "Studio Settings", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "Preferences are stored locally via DataStore. No accounts, ads, or telemetry.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        item {
            SettingsCard(title = "Default Processing Profile") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProcessingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.defaultProcessingMode == mode,
                            onClick = { onSetDefaultProcessingMode(mode) },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
                Text(text = settings.defaultProcessingMode.summary, style = MaterialTheme.typography.bodySmall)
            }
        }

        item {
            SettingsCard(title = "Default Clipping Mode & Language") {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClippingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.defaultClippingMode == mode,
                            onClick = { onSetDefaultClippingMode(mode) },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TranscriptLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = settings.defaultTranscriptLanguage == lang,
                            onClick = { onSetDefaultTranscriptLanguage(lang) },
                            label = { Text(lang.displayName) }
                        )
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Default Duration, Captions & Export") {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DurationPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = settings.defaultDurationPreset == preset,
                            onClick = { onSetDefaultDurationPreset(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CaptionTemplate.entries.forEach { tpl ->
                        FilterChip(
                            selected = settings.defaultCaptionTemplate == tpl,
                            onClick = { onSetDefaultCaptionTemplate(tpl) },
                            label = { Text(tpl.displayName) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportResolution.entries.forEach { res ->
                        FilterChip(
                            selected = settings.defaultExportResolution == res,
                            onClick = { onSetDefaultExportResolution(res) },
                            label = { Text(res.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Prefer Hardware Video Acceleration",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Uses Android MediaCodec H.264/AAC hardware pipelines when supported.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = settings.preferHardwareAcceleration,
                        onCheckedChange = onSetPreferHardwareAcceleration
                    )
                }
            }
        }

        item {
            SettingsCard(title = "Highlight Scoring Weights (Must Sum to 100%)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Current Total: ${draftWeights.total}%",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (draftWeights.isValid) StudioColors.Success else StudioColors.Error
                    )
                    StatusChip(
                        text = if (draftWeights.isValid) "Valid" else "Adjust to 100%",
                        tint = if (draftWeights.isValid) StudioColors.Success else StudioColors.Error
                    )
                }

                WeightSliderRow("Semantic Interestingness", draftWeights.semanticInterestingness) {
                    draftWeights = draftWeights.copy(semanticInterestingness = it)
                }
                WeightSliderRow("Emotional Intensity", draftWeights.emotionalIntensity) {
                    draftWeights = draftWeights.copy(emotionalIntensity = it)
                }
                WeightSliderRow("Audio Excitement", draftWeights.audioExcitement) {
                    draftWeights = draftWeights.copy(audioExcitement = it)
                }
                WeightSliderRow("Visual Interest", draftWeights.visualInterest) {
                    draftWeights = draftWeights.copy(visualInterest = it)
                }
                WeightSliderRow("Standalone Context", draftWeights.standaloneContext) {
                    draftWeights = draftWeights.copy(standaloneContext = it)
                }
                WeightSliderRow("Hook Potential", draftWeights.hookPotential) {
                    draftWeights = draftWeights.copy(hookPotential = it)
                }
                WeightSliderRow("Scene Quality", draftWeights.sceneQuality) {
                    draftWeights = draftWeights.copy(sceneQuality = it)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onSaveHighlightWeights(draftWeights) },
                        enabled = draftWeights.isValid && draftWeights != settings.highlightWeights,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Save Weights")
                    }
                    OutlinedButton(
                        onClick = {
                            draftWeights = HighlightWeights.DEFAULT
                            onSaveHighlightWeights(HighlightWeights.DEFAULT)
                        }
                    ) {
                        Text("Reset")
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Optional YouTube Data API v3 Key") {
                Text(
                    text = "Not required for public oEmbed metadata. Adding your own API key enables exact video duration, description chapters, and live status.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = draftYtApiKey,
                    onValueChange = { draftYtApiKey = it },
                    label = { Text("YouTube Data API v3 Key (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { onSetYoutubeApiKey(draftYtApiKey) }) {
                    Text("Save API Key")
                }
            }
        }

        item {
            SettingsCard(title = "Privacy & Open-Source Guarantee") {
                Text(
                    text = "License: Apache-2.0 • 100% offline inference with Whisper.cpp, llama.cpp (Qwen3-VL), ONNX Runtime, and Android Media3. Network access is used solely when you download optional AI models.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
private fun WeightSliderRow(
    label: String,
    value: Int,
    onChange: (Int) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = "$value%",
                style = MaterialTheme.typography.bodySmall,
                color = StudioColors.TextPrimary
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(0, 60)) },
            valueRange = 0f..60f,
            steps = 59
        )
    }
}
