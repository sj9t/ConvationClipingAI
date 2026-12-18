package com.convation.clipingai.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.convation.clipingai.domain.model.FactorBreakdown
import com.convation.clipingai.domain.model.GeneratedHooks
import com.convation.clipingai.domain.model.HighlightCategory
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.RefinementStage
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.model.WordTiming
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val entityJson = Json { ignoreUnknownKeys = true }

@Entity(
    tableName = "transcript_segments",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class TranscriptSegmentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val projectId: Long,
    val segmentIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val language: String,
    val wordsJson: String
) {
    fun toDomain(): TranscriptSegment = TranscriptSegment(
        id = id,
        projectId = projectId,
        segmentIndex = segmentIndex,
        startMs = startMs,
        endMs = endMs,
        text = text,
        language = language,
        words = runCatching { entityJson.decodeFromString<List<WordTiming>>(wordsJson) }
            .getOrDefault(emptyList())
    )

    companion object {
        fun fromDomain(segment: TranscriptSegment): TranscriptSegmentEntity = TranscriptSegmentEntity(
            id = segment.id,
            projectId = segment.projectId,
            segmentIndex = segment.segmentIndex,
            startMs = segment.startMs,
            endMs = segment.endMs,
            text = segment.text,
            language = segment.language,
            wordsJson = entityJson.encodeToString(segment.words)
        )
    }
}

@Entity(
    tableName = "highlight_clips",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class HighlightClipEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val projectId: Long,
    val startMs: Long,
    val endMs: Long,
    val score: Int,
    val category: String,
    val reason: String,
    val transcriptExcerpt: String,
    val breakdownJson: String,
    val hooksJson: String,
    val thumbnailPath: String? = null,
    val refinementStage: String = RefinementStage.VERIFIED.name,
    val qualityNotes: String = "OK",
    val isSelected: Boolean,
    val isRejected: Boolean,
    val exportedPath: String?
) {
    fun toDomain(): HighlightClip = HighlightClip(
        id = id,
        projectId = projectId,
        startMs = startMs,
        endMs = endMs,
        score = score,
        category = runCatching { HighlightCategory.valueOf(category) }
            .getOrDefault(HighlightCategory.GENERAL_HIGHLIGHT),
        reason = reason,
        transcriptExcerpt = transcriptExcerpt,
        breakdown = runCatching { entityJson.decodeFromString<FactorBreakdown>(breakdownJson) }
            .getOrDefault(FactorBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)),
        hooks = runCatching { entityJson.decodeFromString<GeneratedHooks>(hooksJson) }
            .getOrDefault(GeneratedHooks()),
        thumbnailPath = thumbnailPath,
        refinementStage = runCatching { RefinementStage.valueOf(refinementStage) }
            .getOrDefault(RefinementStage.VERIFIED),
        qualityNotes = qualityNotes,
        isSelected = isSelected,
        isRejected = isRejected,
        exportedPath = exportedPath
    )

    companion object {
        fun fromDomain(clip: HighlightClip): HighlightClipEntity = HighlightClipEntity(
            id = clip.id,
            projectId = clip.projectId,
            startMs = clip.startMs,
            endMs = clip.endMs,
            score = clip.score,
            category = clip.category.name,
            reason = clip.reason,
            transcriptExcerpt = clip.transcriptExcerpt,
            breakdownJson = entityJson.encodeToString(clip.breakdown),
            hooksJson = entityJson.encodeToString(clip.hooks),
            thumbnailPath = clip.thumbnailPath,
            refinementStage = clip.refinementStage.name,
            qualityNotes = clip.qualityNotes,
            isSelected = clip.isSelected,
            isRejected = clip.isRejected,
            exportedPath = clip.exportedPath
        )
    }
}

@Entity(tableName = "installed_models")
data class InstalledModelEntity(
    @PrimaryKey
    val modelId: String,
    val primaryPath: String,
    val auxiliaryPath: String?,
    val fileSizeBytes: Long,
    val sha256: String,
    val installedAtEpochMs: Long,
    val isActiveForRole: Boolean
)
