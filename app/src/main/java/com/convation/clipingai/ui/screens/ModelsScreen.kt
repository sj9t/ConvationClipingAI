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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.convation.clipingai.data.ai.ModelCompatibilityResult
import com.convation.clipingai.data.ai.ModelDownloadProgress
import com.convation.clipingai.data.local.InstalledModelEntity
import com.convation.clipingai.domain.model.AiModelSpec
import com.convation.clipingai.domain.model.DeviceCapabilities
import com.convation.clipingai.domain.model.LicenseRegistry
import com.convation.clipingai.domain.model.ModelCatalog
import com.convation.clipingai.domain.util.RecommendedModelPlan
import com.convation.clipingai.domain.util.VideoFormatters
import com.convation.clipingai.ui.components.StatusChip
import com.convation.clipingai.ui.theme.StudioColors
import java.util.Locale

@Composable
fun ModelsScreen(
    capabilities: DeviceCapabilities?,
    recommendedPlan: RecommendedModelPlan?,
    installedModels: Map<String, InstalledModelEntity>,
    downloadProgress: ModelDownloadProgress?,
    compatibilityResults: Map<String, ModelCompatibilityResult>,
    onRefreshCapabilities: () -> Unit,
    onDownloadModel: (AiModelSpec) -> Unit,
    onImportLocalModel: (AiModelSpec) -> Unit,
    onCancelDownload: () -> Unit,
    onActivateModel: (AiModelSpec) -> Unit,
    onDeleteModel: (AiModelSpec) -> Unit,
    onTestCompatibility: (AiModelSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    var showLicenseRegistry by remember { mutableStateOf(false) }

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
                    Text(text = "AI Model Manager", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Modular open-source weights with sequential 8GB RAM execution",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { showLicenseRegistry = true }) {
                        Text("Licenses")
                    }
                    OutlinedButton(onClick = onRefreshCapabilities) {
                        Text("Refresh")
                    }
                }
            }
        }

        if (recommendedPlan != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioColors.Surface)
                        .border(1.dp, StudioColors.SurfaceBorder, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Automatic Model Selection Plan", style = MaterialTheme.typography.titleSmall)
                    Text(recommendedPlan.rationale, style = MaterialTheme.typography.bodySmall, color = StudioColors.AccentCyan)
                }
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
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(text = "Device Hardware Report", style = MaterialTheme.typography.titleSmall)
                if (capabilities == null) {
                    Text("Inspecting device memory and codecs…", style = MaterialTheme.typography.bodySmall)
                } else {
                    DiagnosticRow(
                        "Total / Available RAM",
                        String.format(Locale.US, "%.2f GB / %.2f GB", capabilities.totalRamGb, capabilities.availableRamGb)
                    )
                    DiagnosticRow("Supported ABIs", capabilities.supportedAbis.joinToString(", "))
                    DiagnosticRow("HW H.264 Encoder", if (capabilities.hasHardwareAvcEncoder) "Available" else "Software fallback")
                    DiagnosticRow("Recommended Profile", capabilities.recommendedProcessingMode.displayName)
                }
            }
        }

        items(ModelCatalog.allModels, key = { it.id }) { spec ->
            val installed = installedModels[spec.id]
            val activeDl = downloadProgress?.takeIf { it.modelId == spec.id }
            val compat = compatibilityResults[spec.id]
            val ramWarning = capabilities != null && capabilities.totalRamGb < spec.minRamGb - 0.5

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioColors.Surface)
                    .border(
                        1.dp,
                        if (installed?.isActiveForRole == true) StudioColors.Primary else StudioColors.SurfaceBorder,
                        RoundedCornerShape(14.dp)
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = spec.name,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    StatusChip(
                        text = when {
                            activeDl != null -> "Downloading ${(activeDl.progress * 100).toInt()}%"
                            installed?.isActiveForRole == true -> "Active"
                            installed != null -> "Installed"
                            spec.isOptional -> "Optional"
                            else -> "Not Installed"
                        },
                        tint = when {
                            installed?.isActiveForRole == true -> StudioColors.Success
                            installed != null -> StudioColors.AccentCyan
                            else -> StudioColors.Warning
                        }
                    )
                }

                Text(text = spec.description, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = "${spec.role.label} • ${spec.sizeEstimateLabel} • License: ${spec.license} • Min ${spec.minRamGb}GB RAM",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioColors.AccentCyan
                )

                if (ramWarning) {
                    Text(
                        text = "Compatibility warning: device RAM is below recommended ${spec.minRamGb}GB for this model.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioColors.Warning
                    )
                }

                if (installed != null) {
                    Text(
                        text = "Disk: ${VideoFormatters.formatFileSize(installed.fileSizeBytes)} • v${spec.version}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (compat != null) {
                    Text(
                        text = compat.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (compat.passed) StudioColors.Success else StudioColors.Error
                    )
                }

                if (activeDl != null) {
                    LinearProgressIndicator(
                        progress = { activeDl.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = onCancelDownload, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel Download")
                    }
                } else if (installed == null) {
                    if (spec.downloadUrl.isBlank()) {
                        OutlinedButton(
                            onClick = { onImportLocalModel(spec) },
                            enabled = downloadProgress == null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import Local File (${spec.fileName})")
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onDownloadModel(spec) },
                                enabled = downloadProgress == null,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Download (${spec.sizeEstimateLabel})")
                            }
                            OutlinedButton(
                                onClick = { onImportLocalModel(spec) },
                                enabled = downloadProgress == null
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = "Import local model file")
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!installed.isActiveForRole) {
                            OutlinedButton(onClick = { onActivateModel(spec) }) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Use")
                            }
                        }
                        OutlinedButton(onClick = { onTestCompatibility(spec) }, modifier = Modifier.weight(1f)) {
                            Text("Test Model")
                        }
                        IconButton(onClick = { onDeleteModel(spec) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete model", tint = StudioColors.Error)
                        }
                    }
                }
            }
        }
    }

    if (showLicenseRegistry) {
        AlertDialog(
            onDismissRequest = { showLicenseRegistry = false },
            title = { Text("Third-Party License Registry") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(LicenseRegistry.entries, key = { it.name }) { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${item.name} (${item.version})", style = MaterialTheme.typography.titleSmall)
                            Text("${item.category} • License: ${item.license} • Author: ${item.author}", style = MaterialTheme.typography.bodySmall, color = StudioColors.AccentCyan)
                            Text("Source: ${item.sourceUrl}", style = MaterialTheme.typography.bodySmall)
                            Text("Attribution: ${item.attributionRequirement}", style = MaterialTheme.typography.bodySmall)
                            Text("Redistribution: ${item.redistributionNote}", style = MaterialTheme.typography.bodySmall)
                            Text("Commercial: ${item.commercialUseNote}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicenseRegistry = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall)
        Text(text = value, style = MaterialTheme.typography.bodySmall, color = StudioColors.TextPrimary)
    }
}
