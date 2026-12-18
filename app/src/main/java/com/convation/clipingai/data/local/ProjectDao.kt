package com.convation.clipingai.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    @Query("SELECT * FROM projects ORDER BY lastOpenedAtEpochMs DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId")
    fun observeById(projectId: Long): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :projectId")
    suspend fun getById(projectId: Long): ProjectEntity?

    @Query("SELECT * FROM projects WHERE sourceUri = :sourceUri LIMIT 1")
    suspend fun getBySourceUri(sourceUri: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ProjectEntity): Long

    @Query("UPDATE projects SET lastOpenedAtEpochMs = :timestampMs WHERE id = :projectId")
    suspend fun updateLastOpened(projectId: Long, timestampMs: Long)

    @Query("UPDATE projects SET clippingMode = :clippingMode WHERE id = :projectId")
    suspend fun updateClippingMode(projectId: Long, clippingMode: String)

    @Query("UPDATE projects SET processingMode = :processingMode WHERE id = :projectId")
    suspend fun updateProcessingMode(projectId: Long, processingMode: String)

    @Query("UPDATE projects SET status = :status WHERE id = :projectId")
    suspend fun updateStatus(projectId: Long, status: String)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteById(projectId: Long)
}
