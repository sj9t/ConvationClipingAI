package com.convation.clipingai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.domain.util.VideoFormatters
import com.convation.clipingai.ui.components.StatusChip
import com.convation.clipingai.ui.components.VideoPlayerPanel
import com.convation.clipingai.ui.theme.StudioColors

private enum class HighlightSort(val label: String) {
    SCORE("AI Score"),
    TIMELINE("Timeline")
}

@Composable
fun MomentFinderScreen(
    project: VideoProject?,
    highlights: List<HighlightClip>,
    isAnalyzing: Boolean,
    onRegenerateHighlights: () -> Unit,
    onToggleSelect: (HighlightClip) -> Unit,
    onReject: (HighlightClip) -> Unit,
    onAdjustBounds: (HighlightClip, Long, Long) -> Unit,
    onRegenerateHooks: (HighlightClip) -> Unit,
    onOpenInEditor: (HighlightClip) -> Unit,
    onSendSelectedToEditor: () -> Unit,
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
            Text("Import and analyze a video to inspect detected highlights.", style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    var sortMode by remember { mutableStateOf(HighlightSort.SCORE) }
    var seekCounter by remember { mutableIntStateOf(0) }
    var seekTrigger by remember { mutableStateOf<Pair<Long, Int>?>(null) }

    val visibleHighlights = remember(highlights, sortMode) {
        val active = highlights.filter { !it.isRejected }
        when (sortMode) {
            HighlightSort.SCORE -> active.sortedByDescending { it.score }
            HighlightSort.TIMELINE -> active.sortedBy { it.startMs }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "AI Moment Finder", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "${visibleHighlights.size} moments • ${visibleHighlights.count { it.isSelected }} selected",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedButton(
                    onClick = onRegenerateHighlights,
                    enabled = !isAnalyzing
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Regenerate")
                }
            }
        }

        item {
            VideoPlayerPanel(
                sourceUri = project.sourceUri,
                fallbackDurationMs = project.durationMs,
                seekToTrigger = seekTrigger
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HighlightSort.entries.forEach { option ->
                        FilterChip(
                            selected = sortMode == option,
                            onClick = { sortMode = option },
                            label = { Text(option.label) }
                        )
                    }
                }

                Button(
                    onClick = onSendSelectedToEditor,
                    enabled = visibleHighlights.isNotEmpty()
                ) {
                    Icon(Icons.Outlined.ContentCut, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit Selected")
                }
            }
        }

        if (visibleHighlights.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioColors.Surface)
                        .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(14.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = StudioColors.AccentCyan)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("No highlights detected yet", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap Regenerate above or Start AI Highlight Analysis in AI Clipper.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            items(visibleHighlights, key = { it.id }) { clip ->
                HighlightCard(
                    clip = clip,
                    onPreview = {
                        seekCounter++
                        seekTrigger = clip.startMs to seekCounter
                    },
                    onToggleSelect = { onToggleSelect(clip) },
                    onReject = { onReject(clip) },
                    onAdjustBounds = { ds, de -> onAdjustBounds(clip, ds, de) },
                    onRegenerateHooks = { onRegenerateHooks(clip) },
                    onOpenInEditor = { onOpenInEditor(clip) }
                )
            }
        }
    }
}

@Composable
private fun HighlightCard(
    clip: HighlightClip,
    onPreview: () -> Unit,
    onToggleSelect: () -> Unit,
    onReject: () -> Unit,
    onAdjustBounds: (Long, Long) -> Unit,
    onRegenerateHooks: () -> Unit,
    onOpenInEditor: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioColors.Surface)
            .border(
                1.dp,
                if (clip.isSelected) StudioColors.Primary else StudioColors.SurfaceBorder,
                RoundedCornerShape(16.dp)
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = clip.isSelected, onCheckedChange = { onToggleSelect() })
                Column {
                    Text(
                        text = "${VideoFormatters.formatDuration(clip.startMs)} – ${VideoFormatters.formatDuration(clip.endMs)} (${clip.durationMs / 1000}s)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusChip(text = "${clip.score}/100", tint = StudioColors.Success)
                        StatusChip(text = clip.category.displayName, tint = StudioColors.AccentCyan)
                    }
                }
            }

            Row {
                IconButton(onClick = onPreview) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Preview moment", tint = StudioColors.Primary)
                }
                IconButton(onClick = onReject) {
                    Icon(Icons.Outlined.Close, contentDescription = "Reject moment", tint = StudioColors.Error)
                }
            }
        }

        Text(text = clip.reason, style = MaterialTheme.typography.bodySmall, color = StudioColors.TextPrimary)
        Text(
            text = "\"${clip.transcriptExcerpt}\"",
            style = MaterialTheme.typography.bodySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = "Factors • Sem ${clip.breakdown.semantic.toInt()} | Emo ${clip.breakdown.emotion.toInt()} | Aud ${clip.breakdown.audio.toInt()} | Vis ${clip.breakdown.visual.toInt()} | Ctx ${clip.breakdown.standalone.toInt()} | Hook ${clip.breakdown.hook.toInt()}",
            style = MaterialTheme.typography.bodySmall
        )

        if (clip.hooks.openingHooks.isNotEmpty() || clip.hooks.videoTitles.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.SurfaceElevated)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Hook: ${clip.hooks.openingHooks.firstOrNull().orEmpty()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioColors.AccentCyan
                )
                Text(
                    text = "Shorts Title: ${clip.hooks.youtubeShortsTitle}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioColors.TextPrimary
                )
                if (clip.hooks.hashtags.isNotEmpty()) {
                    Text(
                        text = clip.hooks.hashtags.joinToString(" "),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onAdjustBounds(-1000L, 0L) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("-1s Start")
                }
                TextButton(onClick = { onAdjustBounds(1000L, 0L) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("+1s Start")
                }
                TextButton(onClick = { onAdjustBounds(0L, 1000L) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("+1s End")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onRegenerateHooks, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("Hooks")
                }
                OutlinedButton(onClick = onOpenInEditor, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text("Edit")
                }
            }
        }
    }
}
