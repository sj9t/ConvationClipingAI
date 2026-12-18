package com.convation.clipingai.data.youtube

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

@Serializable
private data class YouTubeUploadSnippet(
    val title: String,
    val description: String,
    val tags: List<String>,
    val categoryId: String = "22"
)

@Serializable
private data class YouTubeUploadStatus(
    val privacyStatus: String = "private"
)

@Serializable
private data class YouTubeUploadMetadataPayload(
    val snippet: YouTubeUploadSnippet,
    val status: YouTubeUploadStatus
)

class YouTubeUploadService(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Generates a high-res JPEG thumbnail from [sourceUri] at [frameTimeMs], saves it under
     * app files + Gallery Pictures, and returns the saved File & shareable URI.
     */
    suspend fun generateThumbnail(
        sourceUri: Uri,
        frameTimeMs: Long,
        baseName: String
    ): Result<Pair<File, Uri>> = withContext(Dispatchers.IO) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            val bmp = try {
                retriever.setDataSource(context, sourceUri)
                retriever.getFrameAtTime(frameTimeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: error("Could not extract thumbnail frame.")
            } finally {
                runCatching { retriever.release() }
            }

            val dir = File(context.filesDir, "exports").apply { mkdirs() }
            val safe = baseName.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "thumb" }
            val outFile = File(dir, "${safe}_thumb_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            bmp.recycle()

            saveImageToGallery(outFile)
            val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            outFile to shareUri
        }
    }

    fun buildOpenYouTubeShareIntent(videoShareUri: Uri, title: String): Intent {
        val base = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, videoShareUri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            `package` = "com.google.android.youtube"
        }
        val canOpenYouTubeDirectly = context.packageManager.resolveActivity(base, 0) != null
        return if (canOpenYouTubeDirectly) {
            base
        } else {
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    putExtra(Intent.EXTRA_STREAM, videoShareUri)
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Share to YouTube"
            )
        }
    }

    /**
     * Explicit user-approved resumable upload via official YouTube Data API v3.
     * Never called automatically without explicit user confirmation & OAuth token.
     */
    suspend fun uploadWithOAuthToken(
        videoFile: File,
        oauthAccessToken: String,
        title: String,
        description: String,
        tags: List<String>,
        privacyStatus: String = "private"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(videoFile.exists() && videoFile.length() > 0L) { "Exported video file not found." }
            require(oauthAccessToken.isNotBlank()) { "OAuth access token is required." }

            val payload = YouTubeUploadMetadataPayload(
                snippet = YouTubeUploadSnippet(
                    title = title.take(100),
                    description = description.take(5000),
                    tags = tags.map { it.removePrefix("#") }.take(15)
                ),
                status = YouTubeUploadStatus(privacyStatus = privacyStatus)
            )
            val initReq = Request.Builder()
                .url("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
                .addHeader("Authorization", "Bearer ${oauthAccessToken.trim()}")
                .addHeader("X-Upload-Content-Length", videoFile.length().toString())
                .addHeader("X-Upload-Content-Type", "video/mp4")
                .post(json.encodeToString(payload).toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()

            val uploadUrl = client.newCall(initReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("YouTube upload init failed (HTTP ${resp.code}): ${resp.body?.string().orEmpty().take(200)}")
                }
                resp.header("Location") ?: error("Missing resumable upload Location header.")
            }

            val uploadReq = Request.Builder()
                .url(uploadUrl)
                .put(videoFile.asRequestBody("video/mp4".toMediaType()))
                .build()

            client.newCall(uploadReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("YouTube upload failed (HTTP ${resp.code}): ${resp.body?.string().orEmpty().take(200)}")
                }
                resp.body?.string().orEmpty()
            }
        }
    }

    private fun saveImageToGallery(file: File) {
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ConvationClipingAI")
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
            context.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
        }
    }
}
