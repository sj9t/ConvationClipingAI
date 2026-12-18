package com.convation.clipingai.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TranscriptDao {
    @Query("SELECT * FROM transcript_segments WHERE projectId = :projectId ORDER BY segmentIndex ASC")
    fun observeForProject(projectId: Long): Flow<List<TranscriptSegmentEntity>>

    @Query("SELECT * FROM transcript_segments WHERE projectId = :projectId ORDER BY segmentIndex ASC")
    suspend fun getForProject(projectId: Long): List<TranscriptSegmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(segments: List<TranscriptSegmentEntity>)

    @Query("UPDATE transcript_segments SET text = :newText WHERE id = :segmentId")
    suspend fun updateText(segmentId: Long, newText: String)

    @Query("DELETE FROM transcript_segments WHERE projectId = :projectId")
    suspend fun deleteForProject(projectId: Long)
}

@Dao
interface HighlightDao {
    @Query("SELECT * FROM highlight_clips WHERE projectId = :projectId ORDER BY score DESC, startMs ASC")
    fun observeForProject(projectId: Long): Flow<List<HighlightClipEntity>>

    @Query("SELECT * FROM highlight_clips WHERE projectId = :projectId ORDER BY score DESC, startMs ASC")
    suspend fun getForProject(projectId: Long): List<HighlightClipEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(clips: List<HighlightClipEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(clip: HighlightClipEntity): Long

    @Query("UPDATE highlight_clips SET thumbnailPath = :path WHERE id = :clipId")
    suspend fun updateThumbnailPath(clipId: Long, path: String)

    @Query("DELETE FROM highlight_clips WHERE id = :clipId")
    suspend fun deleteById(clipId: Long)

    @Query("UPDATE highlight_clips SET isSelected = :selected WHERE id = :clipId")
    suspend fun setSelected(clipId: Long, selected: Boolean)

    @Query("UPDATE highlight_clips SET isRejected = :rejected, isSelected = 0 WHERE id = :clipId")
    suspend fun setRejected(clipId: Long, rejected: Boolean)

    @Query("UPDATE highlight_clips SET startMs = :startMs, endMs = :endMs WHERE id = :clipId")
    suspend fun updateBounds(clipId: Long, startMs: Long, endMs: Long)

    @Query("UPDATE highlight_clips SET hooksJson = :hooksJson WHERE id = :clipId")
    suspend fun updateHooks(clipId: Long, hooksJson: String)

    @Query("UPDATE highlight_clips SET exportedPath = :path WHERE id = :clipId")
    suspend fun updateExportedPath(clipId: Long, path: String)

    @Query("DELETE FROM highlight_clips WHERE projectId = :projectId")
    suspend fun deleteForProject(projectId: Long)
}

@Dao
interface ModelInstallDao {
    @Query("SELECT * FROM installed_models")
    fun observeAll(): Flow<List<InstalledModelEntity>>

    @Query("SELECT * FROM installed_models WHERE modelId = :modelId LIMIT 1")
    suspend fun getById(modelId: String): InstalledModelEntity?

    @Query("SELECT * FROM installed_models")
    suspend fun getAll(): List<InstalledModelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InstalledModelEntity)

    @Query("DELETE FROM installed_models WHERE modelId = :modelId")
    suspend fun deleteById(modelId: String)
}
