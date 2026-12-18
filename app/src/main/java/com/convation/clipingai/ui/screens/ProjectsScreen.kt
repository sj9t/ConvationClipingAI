package com.convation.clipingai.ui.screens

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
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.ui.components.ProjectCard
import com.convation.clipingai.ui.theme.StudioColors

private enum class ProjectSort(val label: String) {
    RECENT("Recent"),
    TITLE("Name"),
    DURATION("Duration")
}

@Composable
fun ProjectsScreen(
    projects: List<VideoProject>,
    selectedProjectId: Long?,
    onImportVideo: () -> Unit,
    onOpenProject: (VideoProject) -> Unit,
    onDeleteProject: (VideoProject) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(ProjectSort.RECENT) }

    val filteredProjects = remember(projects, query, sort) {
        val matching = if (query.isBlank()) {
            projects
        } else {
            projects.filter { it.title.contains(query.trim(), ignoreCase = true) }
        }
        when (sort) {
            ProjectSort.RECENT -> matching.sortedByDescending { it.lastOpenedAtEpochMs }
            ProjectSort.TITLE -> matching.sortedBy { it.title.lowercase() }
            ProjectSort.DURATION -> matching.sortedByDescending { it.durationMs }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "My Projects (${projects.size})",
                style = MaterialTheme.typography.titleMedium
            )
            Button(
                onClick = onImportVideo,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioColors.Primary,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(imageVector = Icons.Outlined.VideoLibrary, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import")
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search imported videos") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProjectSort.entries.forEach { option ->
                FilterChip(
                    selected = sort == option,
                    onClick = { sort = option },
                    label = { Text(option.label) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (filteredProjects.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (projects.isEmpty()) "No projects yet" else "No matching projects",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Imported videos are persisted locally with their metadata and thumbnails.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredProjects, key = { it.id }) { project ->
                    ProjectCard(
                        project = project,
                        isSelected = project.id == selectedProjectId,
                        onClick = { onOpenProject(project) },
                        onDeleteClick = { onDeleteProject(project) }
                    )
                }
            }
        }
    }
}
