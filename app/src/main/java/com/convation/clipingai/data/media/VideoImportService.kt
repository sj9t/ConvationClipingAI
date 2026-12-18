package com.convation.clipingai.data.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.convation.clipingai.domain.model.AnalysisStatus
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.domain.util.VideoFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.min

class VideoImportService(private val context: Context) {

    suspend fun importVideo(
        uri: Uri,
        defaultClippingMode: ClippingMode,
        defaultProcessingMode: ProcessingMode
    ): Result<VideoProject> = withContext(Dispatchers.IO) {
        runCatching {
            takePersistableReadPermission(uri)

            val docFile = DocumentFile.fromSingleUri(context, uri)
            val rawName = queryDisplayName(uri) ?: docFile?.name
            val fileSizeBytes = queryFileSize(uri) ?: docFile?.length() ?: 0L
            val mimeType = context.contentResolver.getType(uri)
                ?: docFile?.type
                ?: "video/*"

            val retriever = MediaMetadataRetriever()
            var durationMs = 0L
            var width = 0
            var height = 0
            var rotation = 0
            var fps: Float? = null
            var bitrate: Long? = null
            var hasAudio = false
            var thumbnailPath: String? = null

            try {
                if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                    retriever.setDataSource(uri.path!!)
                } else {
                    retriever.setDataSource(context, uri)
                }

                val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                    .equals("yes", ignoreCase = true)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
                rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                    ?.toFloatOrNull()
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull()
                hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                    .equals("yes", ignoreCase = true)

                if (!hasVideo && width <= 0 && durationMs <= 0L) {
                    error("Selected file does not contain a readable video stream.")
                }

                val sampleUs = if (durationMs > 2000L) 1_000_000L else 0L
                val frame = retriever.getFrameAtTime(
                    sampleUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )
                if (frame != null) {
                    thumbnailPath = saveScaledThumbnail(frame)
                    frame.recycle()
                }
            } finally {
                runCatching { retriever.release() }
            }

            val now = System.currentTimeMillis()
            VideoProject(
                title = VideoFormatters.sanitizeProjectTitle(rawName),
                sourceUri = uri.toString(),
                mimeType = mimeType,
                fileSizeBytes = fileSizeBytes,
                durationMs = durationMs,
                width = width,
                height = height,
                rotationDegrees = rotation,
                fps = fps,
                bitrateBps = bitrate,
                hasAudio = hasAudio,
                thumbnailPath = thumbnailPath,
                createdAtEpochMs = now,
                lastOpenedAtEpochMs = now,
                clippingMode = defaultClippingMode,
                processingMode = defaultProcessingMode,
                status = AnalysisStatus.IMPORTED
            )
        }
    }

    fun isUriReadable(uriString: String): Boolean {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun deleteThumbnail(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    private fun takePersistableReadPermission(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    private fun queryDisplayName(uri: Uri): String? =
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()

    private fun queryFileSize(uri: Uri): Long? =
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()

    private fun saveScaledThumbnail(source: Bitmap): String? =
        runCatching {
            val dir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val maxEdge = 480f
            val scale = min(maxEdge / source.width, maxEdge / source.height).coerceAtMost(1f)
            val targetW = (source.width * scale).toInt().coerceAtLeast(1)
            val targetH = (source.height * scale).toInt().coerceAtLeast(1)

            val scaled = if (targetW != source.width || targetH != source.height) {
                Bitmap.createScaledBitmap(source, targetW, targetH, true)
            } else {
                source
            }

            val outputFile = File(dir, "thumb_${UUID.randomUUID()}.jpg")
            FileOutputStream(outputFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (scaled !== source) {
                scaled.recycle()
            }
            outputFile.absolutePath
        }.getOrNull()
}
