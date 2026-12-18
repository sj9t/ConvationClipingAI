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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.convation.clipingai.data.ai.AnalysisProgressState
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.domain.model.YouTubeShortsPreset
import com.convation.clipingai.domain.model.YouTubeVideoMetadata
import com.convation.clipingai.domain.model.YouTubeVideoSummary
import com.convation.clipingai.domain.util.VideoFormatters
import com.convation.clipingai.domain.util.YouTubeUtils
import com.convation.clipingai.ui.components.StatusChip
import com.convation.clipingai.ui.theme.StudioColors

@Composable
fun YouTubeClipperScreen(
    metadata: YouTubeVideoMetadata?,
    isFetching: Boolean,
    activeProject: VideoProject?,
    transcriptSegments: List<TranscriptSegment>,
    highlights: List<HighlightClip>,
    videoSummary: YouTubeVideoSummary?,
    analysisProgress: AnalysisProgressState,
    onFetchMetadata: (String) -> Unit,
    onInspectPermittedYtDlp: (String) -> Unit,
    onImportPermittedYtDlp: (String) -> Unit,
    onAttachLocalVideo: () -> Unit,
    onAttachAuthorizedStreamUrl: (String) -> Unit,
    onApplyShortsPreset: (YouTubeShortsPreset) -> Unit,
    onStartAnalysis: () -> Unit,
    onOpenMomentFinder: () -> Unit,
    onOpenClipInEditor: (HighlightClip) -> Unit,
    modifier: Modifier = Modifier
) {
    var youtubeUrlInput by remember { mutableStateOf("") }
    var authorizedStreamInput by remember { mutableStateOf("") }
    var transcriptQuery by remember { mutableStateOf("") }
    var selectedShortsPreset by remember { mutableStateOf<YouTubeShortsPreset?>(null) }

    val matchingTranscript = remember(transcriptSegments, transcriptQuery) {
        YouTubeUtils.searchTranscript(transcriptSegments, transcriptQuery)
    }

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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.SmartDisplay, contentDescription = null, tint = StudioColors.Primary)
                    Text("YouTube Video Import", style = MaterialTheme.typography.titleMedium)
                }

                OutlinedTextField(
                    value = youtubeUrlInput,
                    onValueChange = { youtubeUrlInput = it },
                    label = { Text("Paste YouTube URL (watch, shorts, live)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onFetchMetadata(youtubeUrlInput) },
                    enabled = youtubeUrlInput.isNotBlank() && !isFetching,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isFetching) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Loading YouTube Metadata…")
                    } else {
                        Icon(Icons.Outlined.Link, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Load Official YouTube Info")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onInspectPermittedYtDlp(youtubeUrlInput) },
                        enabled = youtubeUrlInput.isNotBlank() && !isFetching,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("yt-dlp Inspect")
                    }
                    OutlinedButton(
                        onClick = { onImportPermittedYtDlp(youtubeUrlInput) },
                        enabled = youtubeUrlInput.isNotBlank() && !isFetching,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Permitted Download")
                    }
                }
            }
        }

        if (metadata != null) {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!metadata.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = metadata.thumbnailUrl,
                                contentDescription = metadata.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 128.dp, height = 74.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(metadata.title, style = MaterialTheme.typography.titleSmall)
                            Text("Channel: ${metadata.channelName}", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (metadata.durationMs > 0L) {
                                    StatusChip(
                                        text = VideoFormatters.formatDuration(metadata.durationMs),
                                        tint = StudioColors.AccentCyan
                                    )
                                }
                                StatusChip(text = metadata.liveStatus.label, tint = StudioColors.Primary)
                            }
                        }
                    }

                    Text(
                        text = metadata.accessNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioColors.Warning
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onAttachLocalVideo,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.VideoLibrary, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Attach Video File")
                        }
                        if (!metadata.directStreamUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { onAttachAuthorizedStreamUrl(metadata.directStreamUrl) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Import Direct Stream")
                            }
                        }
                    }

                    OutlinedTextField(
                        value = authorizedStreamInput,
                        onValueChange = { authorizedStreamInput = it },
                        label = { Text("Or paste authorized .mp4 / .m3u8 stream URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { onAttachAuthorizedStreamUrl(authorizedStreamInput) },
                        enabled = authorizedStreamInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Import Authorized Stream")
                    }
                }
            }

            if (metadata.chapters.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioColors.Surface)
                            .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Detected Chapters (${metadata.chapters.size})", style = MaterialTheme.typography.titleSmall)
                        metadata.chapters.forEach { ch ->
                            Text(
                                text = "${VideoFormatters.formatDuration(ch.startMs)} • ${ch.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        if (activeProject != null) {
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
                    Text(
                        text = "Shorts Presets & AI Highlight Finder",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Active authorized source: ${activeProject.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioColors.AccentCyan
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        YouTubeShortsPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = selectedShortsPreset == preset,
                                onClick = {
                                    selectedShortsPreset = preset
                                    onApplyShortsPreset(preset)
                                },
                                label = { Text(preset.label) }
                            )
                        }
                    }

                    if (analysisProgress.isRunning) {
                        LinearProgressIndicator(
                            progress = { (analysisProgress.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("${analysisProgress.stageName}: ${analysisProgress.detail}", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onStartAnalysis, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Analyze Video")
                            }
                            OutlinedButton(onClick = onOpenMomentFinder) {
                                Text("Moments (${highlights.count { !it.isRejected }})")
                            }
                        }
                    }
                }
            }
        }

        if (videoSummary != null && (transcriptSegments.isNotEmpty() || highlights.isNotEmpty())) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(StudioColors.Surface)
                        .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("YouTube Video Analysis Summary", style = MaterialTheme.typography.titleSmall)
                    Text(videoSummary.summaryText, style = MaterialTheme.typography.bodySmall, color = StudioColors.TextPrimary)
                    if (videoSummary.topics.isNotEmpty()) {
                        Text("Topics: ${videoSummary.topics.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = StudioColors.AccentCyan)
                    }
                    Text(
                        text = "Moments: ${videoSummary.importantMomentsCount} important • ${videoSummary.funnyMomentsCount} funny • ${videoSummary.educationalCount} educational",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (videoSummary.bestQuotes.isNotEmpty()) {
                        Text("Best Quotes:", style = MaterialTheme.typography.labelMedium)
                        videoSummary.bestQuotes.forEach { q ->
                            Text("• \"$q\"", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (highlights.any { !it.isRejected }) {
            item {
                Text("Detected YouTube Highlights", style = MaterialTheme.typography.titleMedium)
            }
            items(highlights.filter { !it.isRejected }.take(8), key = { it.id }) { clip ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioColors.Surface)
                        .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "${VideoFormatters.formatDuration(clip.startMs)} – ${VideoFormatters.formatDuration(clip.endMs)} • Score ${clip.score}/100",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(clip.category.displayName, style = MaterialTheme.typography.bodySmall, color = StudioColors.AccentCyan)
                        Text(clip.reason, style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = { onOpenClipInEditor(clip) }) {
                        Icon(Icons.Outlined.ContentCut, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clip")
                    }
                }
            }
        }

        if (transcriptSegments.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = transcriptQuery,
                    onValueChange = { transcriptQuery = it },
                    placeholder = { Text("Search video transcript by keyword…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            items(matchingTranscript.take(25), key = { it.id }) { seg ->
                Text(
                    text = "[${VideoFormatters.formatDuration(seg.startMs)}] ${seg.text}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioColors.TextPrimary
                )
            }
        }
    }
}
