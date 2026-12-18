package com.convation.clipingai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.convation.clipingai.domain.model.AnalysisStatus
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.domain.util.VideoFormatters
import com.convation.clipingai.ui.theme.StudioColors
import java.io.File

@Composable
fun ProjectCard(
    project: VideoProject,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDeleteClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isSelected) StudioColors.Primary else StudioColors.SurfaceBorder

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioColors.Surface)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 104.dp, height = 64.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            if (!project.thumbnailPath.isNullOrBlank()) {
                AsyncImage(
                    model = File(project.thumbnailPath),
                    contentDescription = project.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Movie,
                    contentDescription = null,
                    tint = StudioColors.TextSecondary
                )
            }

            Surface(
                color = StudioColors.Background.copy(alpha = 0.84f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            ) {
                Text(
                    text = VideoFormatters.formatDuration(project.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = project.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = VideoFormatters.formatResolution(
                        project.width,
                        project.height,
                        project.rotationDegrees
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "•",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = VideoFormatters.formatFileSize(project.fileSizeBytes),
                    style = MaterialTheme.typography.bodySmall
                )
                Icon(
                    imageVector = if (project.hasAudio) Icons.Outlined.VolumeUp else Icons.Outlined.VolumeOff,
                    contentDescription = if (project.hasAudio) "Audio present" else "No audio",
                    tint = if (project.hasAudio) StudioColors.AccentCyan else StudioColors.Warning,
                    modifier = Modifier.size(14.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusChip(
                    text = project.clippingMode.displayName,
                    tint = StudioColors.Primary
                )
                StatusChip(
                    text = project.status.label,
                    tint = if (project.status == AnalysisStatus.UNAVAILABLE) {
                        StudioColors.Error
                    } else {
                        StudioColors.Success
                    }
                )
            }
        }

        if (onDeleteClick != null) {
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Remove project",
                    tint = StudioColors.TextSecondary
                )
            }
        }
    }
}

@Composable
fun StatusChip(
    text: String,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
