package com.convation.clipingai.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.convation.clipingai.domain.model.AnalysisStatus
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.VideoProject

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true)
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
    val clippingMode: String,
    val processingMode: String,
    val status: String
) {
    fun toDomain(): VideoProject = VideoProject(
        id = id,
        title = title,
        sourceUri = sourceUri,
        mimeType = mimeType,
        fileSizeBytes = fileSizeBytes,
        durationMs = durationMs,
        width = width,
        height = height,
        rotationDegrees = rotationDegrees,
        fps = fps,
        bitrateBps = bitrateBps,
        hasAudio = hasAudio,
        thumbnailPath = thumbnailPath,
        createdAtEpochMs = createdAtEpochMs,
        lastOpenedAtEpochMs = lastOpenedAtEpochMs,
        clippingMode = enumValueOrDefault(clippingMode, ClippingMode.GENERAL),
        processingMode = enumValueOrDefault(processingMode, ProcessingMode.BALANCED),
        status = enumValueOrDefault(status, AnalysisStatus.IMPORTED)
    )

    companion object {
        fun fromDomain(project: VideoProject): ProjectEntity = ProjectEntity(
            id = project.id,
            title = project.title,
            sourceUri = project.sourceUri,
            mimeType = project.mimeType,
            fileSizeBytes = project.fileSizeBytes,
            durationMs = project.durationMs,
            width = project.width,
            height = project.height,
            rotationDegrees = project.rotationDegrees,
            fps = project.fps,
            bitrateBps = project.bitrateBps,
            hasAudio = project.hasAudio,
            thumbnailPath = project.thumbnailPath,
            createdAtEpochMs = project.createdAtEpochMs,
            lastOpenedAtEpochMs = project.lastOpenedAtEpochMs,
            clippingMode = project.clippingMode.name,
            processingMode = project.processingMode.name,
            status = project.status.name
        )

        private inline fun <reified T : Enum<T>> enumValueOrDefault(raw: String, fallback: T): T =
            runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }
}
