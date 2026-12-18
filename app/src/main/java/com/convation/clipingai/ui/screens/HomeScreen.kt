package com.convation.clipingai.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.convation.clipingai.R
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.convation.clipingai.domain.model.ModelCatalog
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.ui.StudioUiState
import com.convation.clipingai.ui.components.ProjectCard
import com.convation.clipingai.ui.components.StatusChip
import com.convation.clipingai.ui.theme.StudioColors

@Composable
fun HomeScreen(
    uiState: StudioUiState,
    onImportVideo: () -> Unit,
    onStartAnalysis: () -> Unit,
    onOpenProject: (VideoProject) -> Unit,
    onNavigateToProjects: () -> Unit,
    onNavigateToFinder: () -> Unit,
    onNavigateToModels: () -> Unit,
    onNavigateToYouTube: () -> Unit,
    onNavigateToYouTubeLive: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(StudioColors.Surface)
                    .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(18.dp))
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusChip(text = "Open-Source Studio", tint = StudioColors.AccentCyan)
                    StatusChip(text = "Offline-First", tint = StudioColors.Success)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "Convation Cliping AI Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(12.dp))
                    )
                    Text(
                        text = "Convation Cliping AI",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Turn long podcasts, interviews, lectures, and gaming videos into captioned, reframed short-form clips completely on-device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioColors.TextSecondary
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onImportVideo,
                        enabled = !uiState.isImporting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioColors.Primary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (uiState.isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Importing…")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.VideoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Import Video")
                        }
                    }

                    OutlinedButton(
                        onClick = onStartAnalysis,
                        enabled = uiState.selectedProject != null && !uiState.analysisProgress.isRunning,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Analyze")
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    icon = Icons.Outlined.SmartDisplay,
                    title = "YouTube Clipper",
                    subtitle = "URL + AI Shorts",
                    onClick = onNavigateToYouTube,
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Outlined.Sensors,
                    title = "YouTube Live",
                    subtitle = uiState.liveDashboard.monitorState.label,
                    onClick = onNavigateToYouTubeLive,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    icon = Icons.Outlined.Tune,
                    title = "Saved Highlights",
                    subtitle = "${uiState.highlights.count { !it.isRejected }} moments",
                    onClick = onNavigateToFinder,
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Outlined.Memory,
                    title = "AI Models",
                    subtitle = "${uiState.installedModels.size}/${ModelCatalog.allModels.size} installed",
                    onClick = onNavigateToModels,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            val activeProject = uiState.selectedProject
            if (activeProject != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Active Workspace",
                        style = MaterialTheme.typography.titleMedium
                    )
                    ProjectCard(
                        project = activeProject,
                        isSelected = true,
                        onClick = { onOpenProject(activeProject) }
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Projects (${uiState.projects.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                if (uiState.projects.isNotEmpty()) {
                    TextButton(onClick = onNavigateToProjects) {
                        Text("View All")
                    }
                }
            }
        }

        if (uiState.projects.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioColors.Surface)
                        .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(14.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = StudioColors.TextSecondary,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "No videos imported yet",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Import a long video, download open-source models in AI Models, and start highlight detection.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            items(uiState.projects.take(5), key = { it.id }) { project ->
                ProjectCard(
                    project = project,
                    isSelected = project.id == uiState.selectedProject?.id,
                    onClick = { onOpenProject(project) }
                )
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = StudioColors.AccentCyan,
                modifier = Modifier.size(20.dp)
            )
            TextButton(
                onClick = onClick,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
            ) {
                Text("Open", style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(text = subtitle, style = MaterialTheme.typography.bodySmall)
    }
}
