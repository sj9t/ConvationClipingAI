package com.convation.clipingai.data.youtube

import com.convation.clipingai.domain.model.YouTubeLiveStatus
import com.convation.clipingai.domain.model.YouTubeVideoMetadata
import com.convation.clipingai.domain.util.YouTubeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
private data class OEmbedResponse(
    val title: String = "",
    val author_name: String = "",
    val thumbnail_url: String? = null
)

@Serializable
private data class YtApiVideoListResponse(
    val items: List<YtApiVideoItem> = emptyList()
)

@Serializable
private data class YtApiVideoItem(
    val id: String = "",
    val snippet: YtApiSnippet? = null,
    val contentDetails: YtApiContentDetails? = null,
    val liveStreamingDetails: YtApiLiveDetails? = null,
    val status: YtApiStatus? = null
)

@Serializable
private data class YtApiSnippet(
    val title: String = "",
    val description: String = "",
    val channelTitle: String = "",
    val liveBroadcastContent: String = "none",
    val thumbnails: YtApiThumbnails? = null
)

@Serializable
private data class YtApiThumbnails(
    val high: YtApiThumbnail? = null,
    val medium: YtApiThumbnail? = null,
    val standard: YtApiThumbnail? = null
)

@Serializable
private data class YtApiThumbnail(val url: String? = null)

@Serializable
private data class YtApiContentDetails(val duration: String? = null)

@Serializable
private data class YtApiLiveDetails(
    val actualStartTime: String? = null,
    val actualEndTime: String? = null
)

@Serializable
private data class YtApiStatus(
    val privacyStatus: String = "public",
    val embeddable: Boolean = true
)

class YouTubeMetadataService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Fetches public metadata via official YouTube oEmbed and (when [apiKey] is provided)
     * official YouTube Data API v3. Never bypasses DRM, login walls, or platform restrictions.
     */
    suspend fun fetchMetadata(
        inputUrl: String,
        apiKey: String
    ): Result<YouTubeVideoMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val videoId = YouTubeUtils.extractVideoId(inputUrl)
                ?: error("Enter a valid YouTube video, Shorts, or Live URL.")

            val canonicalUrl = "https://www.youtube.com/watch?v=$videoId"

            if (apiKey.isNotBlank()) {
                fetchViaDataApi(videoId, canonicalUrl, apiKey.trim())?.let { return@runCatching it }
            }

            fetchViaOEmbed(videoId, canonicalUrl, inputUrl)
        }
    }

    private fun fetchViaDataApi(
        videoId: String,
        canonicalUrl: String,
        apiKey: String
    ): YouTubeVideoMetadata? {
        val url = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
            .addQueryParameter("part", "snippet,contentDetails,liveStreamingDetails,status")
            .addQueryParameter("id", videoId)
            .addQueryParameter("key", apiKey)
            .build()

        val req = Request.Builder().url(url).build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<YtApiVideoListResponse>(body)
                val item = parsed.items.firstOrNull() ?: return@runCatching null
                val snippet = item.snippet ?: return@runCatching null
                val durationMs = YouTubeUtils.parseIso8601DurationMs(item.contentDetails?.duration)
                val chapters = YouTubeUtils.parseChaptersFromDescription(snippet.description, durationMs)
                val liveStatus = when {
                    snippet.liveBroadcastContent.equals("live", true) -> YouTubeLiveStatus.LIVE
                    snippet.liveBroadcastContent.equals("upcoming", true) -> YouTubeLiveStatus.UPCOMING
                    item.liveStreamingDetails?.actualEndTime != null -> YouTubeLiveStatus.ENDED
                    else -> YouTubeLiveStatus.NONE
                }
                val thumb = snippet.thumbnails?.standard?.url
                    ?: snippet.thumbnails?.high?.url
                    ?: snippet.thumbnails?.medium?.url
                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

                val privacy = item.status?.privacyStatus ?: "public"
                val accessNote = if (privacy != "public") {
                    "This video is marked '$privacy'. Attach your own authorized creator video file or permitted stream URL."
                } else {
                    "Metadata loaded via YouTube Data API v3. To respect YouTube ToS and DRM protections, attach an authorized local video file or permitted .m3u8/.mp4 stream URL to run AI clipping."
                }

                YouTubeVideoMetadata(
                    videoId = videoId,
                    sourceUrl = canonicalUrl,
                    title = snippet.title,
                    channelName = snippet.channelTitle,
                    thumbnailUrl = thumb,
                    durationMs = durationMs,
                    description = snippet.description,
                    chapters = chapters,
                    liveStatus = liveStatus,
                    accessNote = accessNote
                )
            }
        }.getOrNull()
    }

    private fun fetchViaOEmbed(
        videoId: String,
        canonicalUrl: String,
        rawUrl: String
    ): YouTubeVideoMetadata {
        val oembedUrl = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
            .addQueryParameter("url", canonicalUrl)
            .addQueryParameter("format", "json")
            .build()

        val req = Request.Builder().url(oembedUrl).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("YouTube metadata unavailable (HTTP ${resp.code}). Video may be private, age-restricted, or deleted.")
            }
            val body = resp.body?.string().orEmpty()
            val parsed = json.decodeFromString<OEmbedResponse>(body)
            val inferredLive = if (YouTubeUtils.isYouTubeLiveUrl(rawUrl)) {
                YouTubeLiveStatus.LIVE
            } else {
                YouTubeLiveStatus.UNKNOWN
            }
            return YouTubeVideoMetadata(
                videoId = videoId,
                sourceUrl = canonicalUrl,
                title = parsed.title.ifBlank { "YouTube Video ($videoId)" },
                channelName = parsed.author_name.ifBlank { "Unknown Channel" },
                thumbnailUrl = parsed.thumbnail_url ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                durationMs = 0L,
                liveStatus = inferredLive,
                accessNote = "Public metadata loaded via YouTube oEmbed. Add an optional YouTube Data API v3 key in Settings for duration/chapters/live status. To respect YouTube ToS & DRM, attach your authorized video file or permitted HLS/MP4 stream URL to process."
            )
        }
    }
}
