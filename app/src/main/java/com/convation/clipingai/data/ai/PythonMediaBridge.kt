package com.convation.clipingai.data.ai

import com.chaquo.python.Python
import com.convation.clipingai.domain.model.YouTubeChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class PythonYtChapter(
    val title: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 0L
)

@Serializable
data class PythonYtInspectResult(
    val ok: Boolean = false,
    val id: String = "",
    val title: String = "",
    val channel: String = "",
    val thumbnail: String = "",
    val durationMs: Long = 0L,
    val description: String = "",
    val isLive: Boolean = false,
    val chapters: List<PythonYtChapter> = emptyList(),
    val directUrl: String = "",
    val restrictedReason: String = "",
    val error: String = ""
)

@Serializable
data class PythonYtDownloadResult(
    val ok: Boolean = false,
    val filePath: String = "",
    val title: String = "",
    val error: String = ""
)

@Serializable
data class PythonTranscriptAnalysis(
    val topics: List<String> = emptyList(),
    val scores: List<Double> = emptyList()
)

class PythonMediaBridge {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun inspectMediaMetadata(url: String): Result<PythonYtInspectResult> = withContext(Dispatchers.IO) {
        runCatching {
            val py = Python.getInstance()
            val module = py.getModule("yt_media_bridge")
            val raw = module.callAttr("inspect_media_metadata", url).toString()
            val parsed = json.decodeFromString<PythonYtInspectResult>(raw)
            if (!parsed.ok) error(parsed.error.ifBlank { "yt-dlp metadata inspection failed." })
            parsed
        }
    }

    suspend fun downloadPermittedMedia(url: String, outputDir: File): Result<PythonYtDownloadResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val py = Python.getInstance()
                val module = py.getModule("yt_media_bridge")
                val raw = module.callAttr("download_permitted_media", url, outputDir.absolutePath).toString()
                val parsed = json.decodeFromString<PythonYtDownloadResult>(raw)
                if (!parsed.ok) error(parsed.error.ifBlank { "Permitted media download failed." })
                parsed
            }
        }

    fun analyzeTranscript(segmentsJson: String): PythonTranscriptAnalysis? = runCatching {
        val py = Python.getInstance()
        val module = py.getModule("transcript_scoring")
        val raw = module.callAttr("analyze_transcript_segments", segmentsJson).toString()
        json.decodeFromString<PythonTranscriptAnalysis>(raw)
    }.getOrNull()

    fun toDomainChapters(chapters: List<PythonYtChapter>): List<YouTubeChapter> =
        chapters.map { YouTubeChapter(it.title, it.startMs, it.endMs) }
}
