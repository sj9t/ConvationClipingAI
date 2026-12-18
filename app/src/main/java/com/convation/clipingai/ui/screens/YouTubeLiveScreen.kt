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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.convation.clipingai.data.youtube.LiveDashboardState
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.LiveClippingControlMode
import com.convation.clipingai.domain.model.LiveDetectedEvent
import com.convation.clipingai.domain.model.LiveMonitorState
import com.convation.clipingai.domain.model.YouTubeVideoMetadata
import com.convation.clipingai.domain.util.VideoFormatters
import com.convation.clipingai.ui.components.StatusChip
import com.convation.clipingai.ui.components.VideoPlayerPanel
import com.convation.clipingai.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun YouTubeLiveScreen(
    liveState: LiveDashboardState,
    youtubeMetadata: YouTubeVideoMetadata?,
    defaultClippingMode: ClippingMode,
    onCheckYouTubeLiveUrl: (String) -> Unit,
    onUpdateLiveSettings: (bufferSec: Int, mode: LiveClippingControlMode, minScore: Int, storageLimitMb: Int) -> Unit,
    onStartMonitoring: (streamUrl: String, mode: ClippingMode) -> Unit,
    onStopMonitoring: () -> Unit,
    onManualCapture: (ClippingMode) -> Unit,
    onApproveEvent: (LiveDetectedEvent, ClippingMode) -> Unit,
    onDismissEvent: (String) -> Unit,
    onOpenSavedClip: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var youtubeLiveUrl by remember { mutableStateOf("") }
    var authorizedHlsUrl by remember { mutableStateOf(liveState.streamUrl) }
    var selectedMode by remember { mutableStateOf(defaultClippingMode) }

    val isMonitoring = liveState.monitorState == LiveMonitorState.MONITORING ||
        liveState.monitorState == LiveMonitorState.CONNECTING ||
        liveState.monitorState == LiveMonitorState.RECONNECTING

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Sensors, contentDescription = null, tint = StudioColors.AccentCyan)
                        Text("YouTube Live Clipper", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusChip(
                        text = liveState.monitorState.label,
                        tint = when (liveState.monitorState) {
                            LiveMonitorState.MONITORING -> StudioColors.Success
                            LiveMonitorState.RECONNECTING -> StudioColors.Warning
                            LiveMonitorState.UNSUPPORTED -> StudioColors.Error
                            else -> StudioColors.AccentCyan
                        }
                    )
                }

                OutlinedTextField(
                    value = youtubeLiveUrl,
                    onValueChange = { youtubeLiveUrl = it },
                    label = { Text("YouTube Live URL (status & stream info)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { onCheckYouTubeLiveUrl(youtubeLiveUrl) },
                    enabled = youtubeLiveUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Check Live Stream Status")
                }

                if (youtubeMetadata != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!youtubeMetadata.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = youtubeMetadata.thumbnailUrl,
                                contentDescription = youtubeMetadata.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(width = 96.dp, height = 56.dp).clip(RoundedCornerShape(8.dp))
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(youtubeMetadata.title, style = MaterialTheme.typography.titleSmall)
                            Text("${youtubeMetadata.channelName} • ${youtubeMetadata.liveStatus.label}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                OutlinedTextField(
                    value = authorizedHlsUrl,
                    onValueChange = { authorizedHlsUrl = it },
                    label = { Text("Authorized Live HLS Stream URL (.m3u8)") },
                    placeholder = { Text("https://.../playlist.m3u8") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Only unencrypted, creator-authorized HLS (.m3u8) streams are monitored. Convation Cliping AI never bypasses YouTube DRM or platform protections.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (isMonitoring && liveState.streamUrl.isNotBlank()) {
            item {
                VideoPlayerPanel(
                    sourceUri = liveState.streamUrl,
                    fallbackDurationMs = 0L
                )
            }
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
                Text("Rolling Buffer & Live Intelligence", style = MaterialTheme.typography.titleSmall)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30, 60, 90, 120).forEach { sec ->
                        FilterChip(
                            selected = liveState.bufferSeconds == sec,
                            onClick = {
                                onUpdateLiveSettings(sec, liveState.controlMode, liveState.minScoreThreshold, liveState.storageLimitMb)
                            },
                            label = { Text("${sec}s") }
                        )
                    }
                }

                Text(
                    text = String.format(
                        Locale.US,
                        "Rolling Buffer: %ds / %ds (%.1f MB / %d MB limit)",
                        liveState.currentBufferedSeconds,
                        liveState.bufferSeconds,
                        liveState.currentBufferSizeMb,
                        liveState.storageLimitMb
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioColors.AccentCyan
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveClippingControlMode.entries.forEach { mode ->
                        FilterChip(
                            selected = liveState.controlMode == mode,
                            onClick = {
                                onUpdateLiveSettings(liveState.bufferSeconds, mode, liveState.minScoreThreshold, liveState.storageLimitMb)
                            },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
                Text(liveState.controlMode.summary, style = MaterialTheme.typography.bodySmall)

                Text("Minimum AI Score Threshold: ${liveState.minScoreThreshold}+", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = liveState.minScoreThreshold.toFloat(),
                    onValueChange = {
                        onUpdateLiveSettings(liveState.bufferSeconds, liveState.controlMode, it.roundToInt(), liveState.storageLimitMb)
                    },
                    valueRange = 50f..95f
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClippingMode.entries.forEach { m ->
                        FilterChip(
                            selected = selectedMode == m,
                            onClick = { selectedMode = m },
                            label = { Text(m.displayName) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isMonitoring) {
                        Button(
                            onClick = onStopMonitoring,
                            colors = ButtonDefaults.buttonColors(containerColor = StudioColors.Error, contentColor = Color.White),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop")
                        }
                        OutlinedButton(
                            onClick = { onManualCapture(selectedMode) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.BookmarkAdd, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Capture Clip")
                        }
                    } else {
                        Button(
                            onClick = { onStartMonitoring(authorizedHlsUrl, selectedMode) },
                            enabled = authorizedHlsUrl.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Sensors, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Start AI Live Monitoring")
                        }
                    }
                }

                Text("AI Status: ${liveState.aiStatusText}", style = MaterialTheme.typography.bodySmall)
                if (!liveState.errorNote.isNullOrBlank()) {
                    Text(liveState.errorNote, style = MaterialTheme.typography.bodySmall, color = StudioColors.Warning)
                }
            }
        }

        if (liveState.rollingTranscript.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioColors.Surface)
                        .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Live Transcript", style = MaterialTheme.typography.titleSmall)
                    liveState.rollingTranscript.takeLast(6).forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall, color = StudioColors.TextPrimary)
                    }
                }
            }
        }

        item {
            Text("Real-Time Detected Moments & Saved Clips (${liveState.events.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(liveState.events, key = { it.id }) { ev ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioColors.Surface)
                    .border(
                        1.dp,
                        if (ev.awaitingApproval) StudioColors.Warning else StudioColors.SurfaceBorder,
                        RoundedCornerShape(14.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${VideoFormatters.formatDuration(ev.streamTimestampMs)} • ${ev.title}",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    StatusChip(
                        text = if (ev.isSaved) "Saved" else "${ev.score}/100",
                        tint = if (ev.isSaved) StudioColors.Success else StudioColors.AccentCyan
                    )
                }
                Text(ev.reason, style = MaterialTheme.typography.bodySmall)
                if (ev.transcript.isNotBlank()) {
                    Text("\"${ev.transcript}\"", style = MaterialTheme.typography.bodySmall, color = StudioColors.TextPrimary)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ev.awaitingApproval) {
                        Button(onClick = { onApproveEvent(ev, selectedMode) }) {
                            Icon(Icons.Outlined.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Approve & Save")
                        }
                        OutlinedButton(onClick = { onDismissEvent(ev.id) }) {
                            Icon(Icons.Outlined.Close, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Dismiss")
                        }
                    } else if (ev.savedProjectId != null) {
                        OutlinedButton(onClick = { onOpenSavedClip(ev.savedProjectId) }) {
                            Icon(Icons.Outlined.ContentCut, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Open in Studio")
                        }
                    }
                }
            }
        }
    }
}
