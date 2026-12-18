package com.convation.clipingai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.convation.clipingai.data.ai.AnalysisProgressState
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.DurationPreset
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.TranscriptLanguage
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.domain.util.VideoFormatters
import com.convation.clipingai.ui.components.VideoPlayerPanel
import com.convation.clipingai.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ClipperScreen(
    project: VideoProject?,
    transcriptSegments: List<TranscriptSegment>,
    analysisProgress: AnalysisProgressState,
    transcriptLanguage: TranscriptLanguage,
    durationPreset: DurationPreset,
    customDurationSec: Int,
    onImportVideo: () -> Unit,
    onChangeClippingMode: (Long, ClippingMode) -> Unit,
    onChangeProcessingMode: (Long, ProcessingMode) -> Unit,
    onSetTranscriptLanguage: (TranscriptLanguage) -> Unit,
    onSetDurationPreset: (DurationPreset) -> Unit,
    onSetCustomDurationSec: (Int) -> Unit,
    onStartAnalysis: () -> Unit,
    onCancelAnalysis: () -> Unit,
    onUpdateTranscriptSegment: (Long, String) -> Unit,
    onExportSrt: (VideoProject) -> Unit,
    onVerifyAccess: (VideoProject) -> Unit,
    modifier: Modifier = Modifier
) {
    if (project == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = "No Active Video Selected", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Import a video or select one from My Projects to play, transcribe, and extract highlights.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onImportVideo,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioColors.Primary,
                    contentColor = Color.White
                )
            ) {
                Icon(imageVector = Icons.Outlined.VideoLibrary, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Import Video")
            }
        }
        return
    }

    var editingSegmentId by remember { mutableStateOf<Long?>(null) }
    var editingText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${
                            VideoFormatters.formatResolution(
                                project.width,
                                project.height,
                                project.rotationDegrees
                            )
                        } • ${VideoFormatters.formatDuration(project.durationMs)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                OutlinedButton(onClick = { onVerifyAccess(project) }) {
                    Icon(imageVector = Icons.Outlined.Verified, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Verify")
                }
            }
        }

        item {
            VideoPlayerPanel(
                sourceUri = project.sourceUri,
                fallbackDurationMs = project.durationMs
            )
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(StudioColors.Surface)
                    .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(text = "AI Clipping Configuration", style = MaterialTheme.typography.titleSmall)

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClippingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = project.clippingMode == mode,
                            onClick = { onChangeClippingMode(project.id, mode) },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
                Text(text = project.clippingMode.focusSummary, style = MaterialTheme.typography.bodySmall)

                Text(text = "Speech Language", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TranscriptLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = transcriptLanguage == lang,
                            onClick = { onSetTranscriptLanguage(lang) },
                            label = { Text(lang.displayName) }
                        )
                    }
                }

                Text(text = "Target Clip Duration", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DurationPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = durationPreset == preset,
                            onClick = { onSetDurationPreset(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }

                if (durationPreset == DurationPreset.CUSTOM) {
                    Text(
                        text = "Custom Target: ${customDurationSec}s",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioColors.TextPrimary
                    )
                    Slider(
                        value = customDurationSec.toFloat(),
                        onValueChange = { onSetCustomDurationSec(it.roundToInt()) },
                        valueRange = 10f..180f
                    )
                }

                Text(text = "Processing Profile", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProcessingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = project.processingMode == mode,
                            onClick = { onChangeProcessingMode(project.id, mode) },
                            label = { Text(mode.displayName) }
                        )
                    }
                }

                if (analysisProgress.isRunning) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = analysisProgress.stageName,
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioColors.AccentCyan
                            )
                            Text(
                                text = "${analysisProgress.progressPercent}%",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (analysisProgress.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(text = analysisProgress.detail, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(
                            onClick = onCancelAnalysis,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Cancel, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cancel Analysis")
                        }
                    }
                } else {
                    Button(
                        onClick = onStartAnalysis,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioColors.Primary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start AI Highlight Analysis")
                    }
                }
            }
        }

        item {
            MetadataInspectorCard(project = project)
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Transcript (${transcriptSegments.size} segments)",
                    style = MaterialTheme.typography.titleMedium
                )
                if (transcriptSegments.isNotEmpty()) {
                    TextButton(onClick = { onExportSrt(project) }) {
                        Icon(Icons.Outlined.Subtitles, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Export .SRT")
                    }
                }
            }
        }

        if (transcriptSegments.isEmpty()) {
            item {
                Text(
                    text = "Run AI Highlight Analysis (with Whisper model installed in AI Models) to generate timestamped Hindi, English, or Hinglish transcripts.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            items(transcriptSegments, key = { it.id }) { seg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioColors.Surface)
                        .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${VideoFormatters.formatDuration(seg.startMs)} – ${VideoFormatters.formatDuration(seg.endMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioColors.AccentCyan
                        )
                        TextButton(
                            onClick = {
                                if (editingSegmentId == seg.id) {
                                    onUpdateTranscriptSegment(seg.id, editingText)
                                    editingSegmentId = null
                                } else {
                                    editingSegmentId = seg.id
                                    editingText = seg.text
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text(if (editingSegmentId == seg.id) "Save" else "Edit")
                        }
                    }

                    if (editingSegmentId == seg.id) {
                        OutlinedTextField(
                            value = editingText,
                            onValueChange = { editingText = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(text = seg.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataInspectorCard(project: VideoProject) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(text = "Stream Metadata", style = MaterialTheme.typography.titleSmall)
        MetadataRow("MIME Type", project.mimeType)
        MetadataRow(
            "Display Resolution",
            VideoFormatters.formatResolution(project.width, project.height, project.rotationDegrees)
        )
        MetadataRow("Rotation", "${project.rotationDegrees}°")
        MetadataRow("Frame Rate", project.fps?.let { String.format(Locale.US, "%.2f fps", it) } ?: "Unavailable")
        MetadataRow("Bitrate", VideoFormatters.formatBitrate(project.bitrateBps))
        MetadataRow("File Size", VideoFormatters.formatFileSize(project.fileSizeBytes))
        MetadataRow("Audio Stream", if (project.hasAudio) "Present" else "Not detected")
        MetadataRow("Source Status", project.status.label)
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = StudioColors.TextPrimary
        )
    }
}
