package com.convation.clipingai.data.repository

import android.net.Uri
import com.convation.clipingai.data.local.ProjectDao
import com.convation.clipingai.data.local.ProjectEntity
import com.convation.clipingai.data.media.VideoImportService
import com.convation.clipingai.domain.model.AnalysisStatus
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.VideoProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class ProjectRepository(
    private val projectDao: ProjectDao,
    private val videoImportService: VideoImportService
) {

    fun observeAllProjects(): Flow<List<VideoProject>> =
        projectDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    fun observeProject(projectId: Long): Flow<VideoProject?> =
        projectDao.observeById(projectId).map { it?.toDomain() }

    suspend fun importOrOpenVideo(
        uri: Uri,
        defaultClippingMode: ClippingMode,
        defaultProcessingMode: ProcessingMode
    ): Result<VideoProject> {
        val uriString = uri.toString()
        val existing = projectDao.getBySourceUri(uriString)
        if (existing != null) {
            val now = System.currentTimeMillis()
            projectDao.updateLastOpened(existing.id, now)
            projectDao.updateStatus(existing.id, AnalysisStatus.IMPORTED.name)
            return Result.success(
                existing.copy(
                    lastOpenedAtEpochMs = now,
                    status = AnalysisStatus.IMPORTED.name
                ).toDomain()
            )
        }

        val importedResult = videoImportService.importVideo(
            uri = uri,
            defaultClippingMode = defaultClippingMode,
            defaultProcessingMode = defaultProcessingMode
        )

        return importedResult.map { imported ->
            val insertedId = projectDao.insert(ProjectEntity.fromDomain(imported))
            imported.copy(id = insertedId)
        }
    }

    suspend fun markOpened(projectId: Long) {
        projectDao.updateLastOpened(projectId, System.currentTimeMillis())
    }

    suspend fun updateClippingMode(projectId: Long, mode: ClippingMode) {
        projectDao.updateClippingMode(projectId, mode.name)
    }

    suspend fun updateProcessingMode(projectId: Long, mode: ProcessingMode) {
        projectDao.updateProcessingMode(projectId, mode.name)
    }

    suspend fun verifySourceAccess(project: VideoProject): Boolean = withContext(Dispatchers.IO) {
        val readable = videoImportService.isUriReadable(project.sourceUri)
        val targetStatus = if (readable) AnalysisStatus.IMPORTED else AnalysisStatus.UNAVAILABLE
        if (project.status != targetStatus) {
            projectDao.updateStatus(project.id, targetStatus.name)
        }
        readable
    }

    suspend fun deleteProject(project: VideoProject) {
        projectDao.deleteById(project.id)
        videoImportService.deleteThumbnail(project.thumbnailPath)
    }
}
