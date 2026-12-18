package com.convation.clipingai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.convation.clipingai.domain.util.YouTubeUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.convation.clipingai.data.ai.ExportOutcome
import com.convation.clipingai.domain.model.AspectRatioFormat
import com.convation.clipingai.domain.model.CaptionStyleConfig
import com.convation.clipingai.domain.model.CaptionTemplate
import com.convation.clipingai.domain.model.EditorClipItem
import com.convation.clipingai.domain.model.ExportConfig
import com.convation.clipingai.domain.model.ExportResolution
import com.convation.clipingai.domain.model.ReframeMode
import com.convation.clipingai.domain.model.TextOverlayConfig
import com.convation.clipingai.domain.model.TransitionType
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.domain.util.VideoFormatters
import com.convation.clipingai.ui.components.StatusChip
import com.convation.clipingai.ui.components.VideoPlayerPanel
import com.convation.clipingai.ui.theme.StudioColors

@Composable
fun EditorScreen(
    project: VideoProject?,
    clips: List<EditorClipItem>,
    captionStyle: CaptionStyleConfig,
    textOverlays: List<TextOverlayConfig>,
    exportConfig: ExportConfig,
    isExporting: Boolean,
    exportProgressPercent: Int,
    lastExportOutcome: ExportOutcome?,
    isUploadingYoutube: Boolean,
    onLoadProjectDefaultIntoEditor: () -> Unit,
    onSplitClip: (String) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onSetClipSpeed: (String, Float) -> Unit,
    onMoveClip: (String, Int) -> Unit,
    onRemoveClip: (String) -> Unit,
    onSelectCaptionTemplate: (CaptionTemplate) -> Unit,
    onUpdateCaptionStyle: ((CaptionStyleConfig) -> CaptionStyleConfig) -> Unit,
    onAddTextOverlay: (String) -> Unit,
    onRemoveTextOverlay: (String) -> Unit,
    onPickMusicTrack: () -> Unit,
    onUpdateExportConfig: ((ExportConfig) -> ExportConfig) -> Unit,
    onStartExport: () -> Unit,
    onSaveThumbnail: (VideoProject, Long) -> Unit,
    onShareExported: (ExportOutcome) -> Unit,
    onShareToYouTube: (ExportOutcome) -> Unit,
    onUploadToYouTubeWithOAuth: (ExportOutcome, String, String, String, List<String>, String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (project == null) {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("No Active Project", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Text("Import a video first to edit clips, captions, and vertical reframing.", style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    var newOverlayText by remember { mutableStateOf("") }
    var showYouTubeUploadDialog by remember { mutableStateOf(false) }
    var ytOAuthToken by remember { mutableStateOf("") }
    var ytUploadTitle by remember(project.title) { mutableStateOf("${project.title} #shorts") }
    var ytUploadDescription by remember { mutableStateOf("Clipped with Convation Cliping AI") }
    var ytPrivacy by remember { mutableStateOf("private") }

    val totalTimelineMs = clips.sumOf { (it.durationMs / it.speed).toLong() }
    val publishCheck = YouTubeUtils.validateYouTubeShortsExport(exportConfig.aspectRatio, totalTimelineMs)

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
                    Text(text = "Editing Studio", style = MaterialTheme.typography.headlineSmall)
                    val totalMs = clips.sumOf { (it.durationMs / it.speed).toLong() }
                    Text(
                        text = "${clips.size} clips • ${VideoFormatters.formatDuration(totalMs)} total",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (clips.isEmpty()) {
                    Button(onClick = onLoadProjectDefaultIntoEditor) {
                        Text("Load Source")
                    }
                }
            }
        }

        item {
            val previewClip = clips.firstOrNull()
            VideoPlayerPanel(
                sourceUri = previewClip?.sourceUri ?: project.sourceUri,
                fallbackDurationMs = project.durationMs,
                seekToTrigger = previewClip?.let { it.startMs to 1 }
            )
        }

        // Caption Style Preview Pill
        if (captionStyle.enabled) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(12.dp))
                        .padding(vertical = 16.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val sample = if (captionStyle.template.uppercase) {
                        "LIVE CAPTION STYLE PREVIEW"
                    } else {
                        "Live caption style preview"
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = sample.substringBeforeLast(" "),
                            color = Color(captionStyle.textColorArgb),
                            fontSize = (captionStyle.fontSizeSp * 0.72f).sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = sample.substringAfterLast(" "),
                            color = Color(captionStyle.highlightColorArgb),
                            fontSize = (captionStyle.fontSizeSp * 0.72f).sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item {
            Text(text = "Multi-Clip Timeline", style = MaterialTheme.typography.titleMedium)
        }

        if (clips.isEmpty()) {
            item {
                Text(
                    text = "Timeline is empty. Tap Load Source above or Send Highlights from Moment Finder.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            itemsIndexed(clips, key = { _, item -> item.id }) { idx, item ->
                EditorTimelineCard(
                    index = idx,
                    totalCount = clips.size,
                    clip = item,
                    onSplit = { onSplitClip(item.id) },
                    onTrim = { ds, de -> onTrimClip(item.id, ds, de) },
                    onSetSpeed = { sp -> onSetClipSpeed(item.id, sp) },
                    onMove = { dir -> onMoveClip(item.id, dir) },
                    onRemove = { onRemoveClip(item.id) }
                )
            }
        }

        // Animated Captions Section
        item {
            EditorSectionCard(title = "AI Captions & Templates") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Burn Captions on Export", style = MaterialTheme.typography.bodySmall)
                    Switch(
                        checked = captionStyle.enabled,
                        onCheckedChange = { enabled -> onUpdateCaptionStyle { it.copy(enabled = enabled) } }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Karaoke Word Highlight", style = MaterialTheme.typography.bodySmall)
                    Switch(
                        checked = captionStyle.karaokeWordHighlight,
                        onCheckedChange = { k -> onUpdateCaptionStyle { it.copy(karaokeWordHighlight = k) } }
                    )
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CaptionTemplate.entries.forEach { tpl ->
                        FilterChip(
                            selected = captionStyle.template == tpl,
                            onClick = { onSelectCaptionTemplate(tpl) },
                            label = { Text(tpl.displayName) }
                        )
                    }
                }

                Text("Font Size: ${captionStyle.fontSizeSp.toInt()}sp", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = captionStyle.fontSizeSp,
                    onValueChange = { sz -> onUpdateCaptionStyle { it.copy(fontSizeSp = sz) } },
                    valueRange = 16f..36f
                )

                Text(
                    text = "Vertical Position: ${(captionStyle.verticalPositionFraction * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = captionStyle.verticalPositionFraction,
                    onValueChange = { pos -> onUpdateCaptionStyle { it.copy(verticalPositionFraction = pos) } },
                    valueRange = 0.2f..0.9f
                )
            }
        }

        // Smart Vertical Reframing Section
        item {
            EditorSectionCard(title = "Aspect Ratio & Smart Reframing") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AspectRatioFormat.entries.forEach { ratio ->
                        FilterChip(
                            selected = exportConfig.aspectRatio == ratio,
                            onClick = { onUpdateExportConfig { it.copy(aspectRatio = ratio) } },
                            label = { Text(ratio.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReframeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = exportConfig.reframeMode == mode,
                            onClick = { onUpdateExportConfig { it.copy(reframeMode = mode) } },
                            label = { Text(mode.displayName) }
                        )
                    }
                }

                if (exportConfig.reframeMode == ReframeMode.MANUAL) {
                    Text(
                        text = "Manual Pan Offset: ${(exportConfig.manualHorizontalOffset * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = exportConfig.manualHorizontalOffset,
                        onValueChange = { off -> onUpdateExportConfig { it.copy(manualHorizontalOffset = off) } },
                        valueRange = -0.45f..0.45f
                    )
                }
            }
        }

        // Overlays, Audio, Transitions & Watermark
        item {
            EditorSectionCard(title = "Overlays, Music & Transitions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newOverlayText,
                        onValueChange = { newOverlayText = it },
                        placeholder = { Text("Add text overlay…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onAddTextOverlay(newOverlayText)
                            newOverlayText = ""
                        }
                    ) {
                        Text("Add")
                    }
                }

                textOverlays.forEach { ov ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(ov.text, style = MaterialTheme.typography.bodySmall, color = StudioColors.TextPrimary)
                        IconButton(onClick = { onRemoveTextOverlay(ov.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove overlay")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onPickMusicTrack) {
                        Icon(Icons.Outlined.MusicNote, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (exportConfig.musicUri == null) "Import Music" else "Change Music")
                    }
                    if (exportConfig.musicUri != null) {
                        TextButton(onClick = { onUpdateExportConfig { it.copy(musicUri = null) } }) {
                            Text("Remove")
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransitionType.entries.forEach { t ->
                        FilterChip(
                            selected = exportConfig.transitionType == t,
                            onClick = { onUpdateExportConfig { it.copy(transitionType = t) } },
                            label = { Text(t.displayName) }
                        )
                    }
                }

                OutlinedTextField(
                    value = exportConfig.watermarkText,
                    onValueChange = { wm -> onUpdateExportConfig { it.copy(watermarkText = wm) } },
                    label = { Text("Optional Watermark (blank = none)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Export & YouTube Publishing Controls
        item {
            EditorSectionCard(title = "Export MP4 & YouTube Publishing Prep") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportResolution.entries.forEach { res ->
                        FilterChip(
                            selected = exportConfig.resolution == res,
                            onClick = { onUpdateExportConfig { it.copy(resolution = res) } },
                            label = { Text(res.label) }
                        )
                    }
                }

                if (clips.isNotEmpty()) {
                    Text(
                        text = if (publishCheck.warnings.isEmpty()) {
                            "YouTube Shorts check passed (${publishCheck.durationSec}s, 9:16)"
                        } else {
                            publishCheck.warnings.joinToString(" ")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (publishCheck.warnings.isEmpty()) StudioColors.Success else StudioColors.Warning
                    )
                }

                if (isExporting) {
                    LinearProgressIndicator(
                        progress = { (exportProgressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Rendering MP4 ($exportProgressPercent%)…", style = MaterialTheme.typography.bodySmall)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onStartExport,
                            enabled = clips.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioColors.Primary,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.MovieCreation, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Export MP4")
                        }
                        OutlinedButton(
                            onClick = {
                                val ts = clips.firstOrNull()?.startMs ?: 0L
                                onSaveThumbnail(project, ts)
                            },
                            enabled = clips.isNotEmpty()
                        ) {
                            Text("Thumbnail")
                        }
                    }
                }

                if (lastExportOutcome != null) {
                    StatusChip(text = "Saved MP4 to Gallery", tint = StudioColors.Success)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onShareExported(lastExportOutcome) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Share")
                        }
                        Button(
                            onClick = { onShareToYouTube(lastExportOutcome) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Open YouTube")
                        }
                    }
                    OutlinedButton(
                        onClick = { showYouTubeUploadDialog = true },
                        enabled = !isUploadingYoutube,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isUploadingYoutube) "Uploading to YouTube…" else "Authorized YouTube API Upload")
                    }
                }
            }
        }
    }

    if (showYouTubeUploadDialog && lastExportOutcome != null) {
        AlertDialog(
            onDismissRequest = { showYouTubeUploadDialog = false },
            title = { Text("Authorize YouTube Upload") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Explicit approval required: video uploads only when you tap Confirm Upload.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = ytUploadTitle,
                        onValueChange = { ytUploadTitle = it },
                        label = { Text("Title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = ytUploadDescription,
                        onValueChange = { ytUploadDescription = it },
                        label = { Text("Description") }
                    )
                    OutlinedTextField(
                        value = ytOAuthToken,
                        onValueChange = { ytOAuthToken = it },
                        label = { Text("OAuth 2.0 Access Token") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("private", "unlisted", "public").forEach { p ->
                            FilterChip(
                                selected = ytPrivacy == p,
                                onClick = { ytPrivacy = p },
                                label = { Text(p) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showYouTubeUploadDialog = false
                        onUploadToYouTubeWithOAuth(
                            lastExportOutcome,
                            ytOAuthToken,
                            ytUploadTitle,
                            ytUploadDescription,
                            listOf("#shorts", "#clips"),
                            ytPrivacy
                        )
                    },
                    enabled = ytOAuthToken.isNotBlank() && ytUploadTitle.isNotBlank()
                ) {
                    Text("Confirm Upload")
                }
            },
            dismissButton = {
                TextButton(onClick = { showYouTubeUploadDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun EditorTimelineCard(
    index: Int,
    totalCount: Int,
    clip: EditorClipItem,
    onSplit: () -> Unit,
    onTrim: (Long, Long) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${index + 1}. ${clip.title}", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${VideoFormatters.formatDuration(clip.startMs)} – ${VideoFormatters.formatDuration(clip.endMs)} • ${clip.speed}x",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioColors.AccentCyan
                )
            }
            Row {
                IconButton(onClick = { onMove(-1) }, enabled = index > 0) {
                    Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move up")
                }
                IconButton(onClick = { onMove(1) }, enabled = index < totalCount - 1) {
                    Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move down")
                }
                IconButton(onClick = onSplit) {
                    Icon(Icons.Outlined.CallSplit, contentDescription = "Split clip")
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove clip", tint = StudioColors.Error)
                }
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = { onTrim(-1000L, 0L) }) { Text("-1s In") }
            TextButton(onClick = { onTrim(1000L, 0L) }) { Text("+1s In") }
            TextButton(onClick = { onTrim(0L, -1000L) }) { Text("-1s Out") }
            TextButton(onClick = { onTrim(0L, 1000L) }) { Text("+1s Out") }
            listOf(0.75f, 1.0f, 1.25f, 1.5f).forEach { sp ->
                FilterChip(
                    selected = clip.speed == sp,
                    onClick = { onSetSpeed(sp) },
                    label = { Text("${sp}x") }
                )
            }
        }
    }
}

@Composable
private fun EditorSectionCard(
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
