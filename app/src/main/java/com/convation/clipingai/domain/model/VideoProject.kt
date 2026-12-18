package com.convation.clipingai.domain.model

data class VideoProject(
    val id: Long = 0L,
    val title: String,
    val sourceUri: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val fps: Float?,
    val bitrateBps: Long?,
    val hasAudio: Boolean,
    val thumbnailPath: String?,
    val createdAtEpochMs: Long,
    val lastOpenedAtEpochMs: Long,
    val clippingMode: ClippingMode,
    val processingMode: ProcessingMode,
    val status: AnalysisStatus
) {
    val displayWidth: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) height else width

    val displayHeight: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) width else height
}

data class DeviceCapabilities(
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val isLowMemoryDevice: Boolean,
    val supportedAbis: List<String>,
    val supportsArm64: Boolean,
    val hasHardwareAvcEncoder: Boolean,
    val hasHardwareAvcDecoder: Boolean,
    val hasHardwareHevcDecoder: Boolean,
    val recommendedProcessingMode: ProcessingMode
) {
    val totalRamGb: Double
        get() = totalRamBytes / (1024.0 * 1024.0 * 1024.0)

    val availableRamGb: Double
        get() = availableRamBytes / (1024.0 * 1024.0 * 1024.0)
}
