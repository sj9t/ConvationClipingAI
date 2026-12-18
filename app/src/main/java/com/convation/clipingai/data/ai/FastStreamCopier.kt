package com.convation.clipingai.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.min

data class StreamCopyResult(
    val outputFile: File,
    val actualStartUs: Long,
    val actualEndUs: Long,
    val audioSyncDriftMs: Long
)

class FastStreamCopier(private val context: Context) {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val thumbDispatcher = Dispatchers.IO.limitedParallelism(3)

    /**
     * Zero-re-encode stream copy extraction using MediaExtractor + MediaMuxer.
     * Ideal for immediate raw clip extraction when no burned-in effects are required.
     */
    suspend fun extractStreamCopy(
        sourceUri: Uri,
        startMs: Long,
        endMs: Long,
        outputBaseName: String
    ): Result<StreamCopyResult> = withContext(Dispatchers.IO) {
        runCatching {
            val outDir = File(context.filesDir, "exports").apply { mkdirs() }
            val safe = outputBaseName.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "fast_clip" }
            val outFile = File(outDir, "${safe}_${startMs / 1000}_${System.currentTimeMillis()}.mp4")

            val extractor = MediaExtractor()
            var muxer: MediaMuxer? = null

            var firstVideoPtsUs = -1L
            var firstAudioPtsUs = -1L
            var lastVideoPtsUs = -1L

            try {
                if (sourceUri.scheme == "file" && !sourceUri.path.isNullOrBlank()) {
                    extractor.setDataSource(sourceUri.path!!)
                } else {
                    extractor.setDataSource(context, sourceUri, null)
                }
                val trackCount = extractor.trackCount
                val trackIndexMap = mutableMapOf<Int, Int>()
                var maxBufSize = 256 * 1024

                muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

                var videoTrackIdx = -1
                var audioTrackIdx = -1
                for (i in 0 until trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/") && videoTrackIdx < 0) {
                        videoTrackIdx = i
                        val muxIdx = muxer.addTrack(format)
                        trackIndexMap[i] = muxIdx
                        extractor.selectTrack(i)
                        if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                            maxBufSize = maxOf(maxBufSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                        }
                    } else if (mime.startsWith("audio/") && audioTrackIdx < 0) {
                        audioTrackIdx = i
                        val muxIdx = muxer.addTrack(format)
                        trackIndexMap[i] = muxIdx
                        extractor.selectTrack(i)
                        if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                            maxBufSize = maxOf(maxBufSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                        }
                    }
                }

                require(trackIndexMap.isNotEmpty()) { "No compatible video/audio streams for stream copy." }

                muxer.start()

                val startUs = (startMs * 1000L).coerceAtLeast(0L)
                val endUs = (endMs * 1000L).coerceAtLeast(startUs + 500_000L)
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

                val buffer = ByteBuffer.allocate(maxBufSize)
                val info = MediaCodec.BufferInfo()

                while (true) {
                    val sampleTrack = extractor.sampleTrackIndex
                    if (sampleTrack < 0) break

                    val sampleTimeUs = extractor.sampleTime
                    if (sampleTimeUs > endUs && sampleTrack == videoTrackIdx) {
                        break
                    }
                    if (sampleTimeUs > endUs + 250_000L) {
                        extractor.advance()
                        continue
                    }

                    val muxIdx = trackIndexMap[sampleTrack]
                    if (muxIdx != null) {
                        info.offset = 0
                        info.size = extractor.readSampleData(buffer, 0)
                        if (info.size < 0) break
                        info.presentationTimeUs = sampleTimeUs
                        @Suppress("DEPRECATION")
                        info.flags = extractor.sampleFlags

                        if (sampleTrack == videoTrackIdx) {
                            if (firstVideoPtsUs < 0L) firstVideoPtsUs = sampleTimeUs
                            lastVideoPtsUs = sampleTimeUs
                        } else if (sampleTrack == audioTrackIdx && firstAudioPtsUs < 0L) {
                            firstAudioPtsUs = sampleTimeUs
                        }

                        muxer.writeSampleData(muxIdx, buffer, info)
                    }
                    extractor.advance()
                }
            } finally {
                runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
                runCatching { extractor.release() }
            }

            val driftMs = if (firstVideoPtsUs >= 0L && firstAudioPtsUs >= 0L) {
                abs(firstVideoPtsUs - firstAudioPtsUs) / 1000L
            } else {
                0L
            }

            StreamCopyResult(
                outputFile = outFile,
                actualStartUs = firstVideoPtsUs.coerceAtLeast(0L),
                actualEndUs = lastVideoPtsUs.coerceAtLeast(firstVideoPtsUs.coerceAtLeast(0L)),
                audioSyncDriftMs = driftMs
            )
        }
    }

    /**
     * Generates per-highlight thumbnails in parallel with bounded concurrency (3 workers).
     */
    suspend fun generateHighlightThumbnailsParallel(
        sourceUri: Uri,
        projectId: Long,
        clipMidpointsMs: List<Pair<Long, Long>>
    ): Map<Long, String> = coroutineScope {
        val dir = File(context.filesDir, "thumbnails/highlights").apply { mkdirs() }
        clipMidpointsMs.map { (clipId, midpointMs) ->
            async(thumbDispatcher) {
                val outPath = runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, sourceUri)
                        val frame = retriever.getFrameAtTime(
                            midpointMs * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        ) ?: return@runCatching null
                        val scale = min(360f / frame.width.coerceAtLeast(1), 360f / frame.height.coerceAtLeast(1))
                            .coerceAtMost(1f)
                        val w = (frame.width * scale).toInt().coerceAtLeast(1)
                        val h = (frame.height * scale).toInt().coerceAtLeast(1)
                        val scaled = if (w != frame.width || h != frame.height) {
                            Bitmap.createScaledBitmap(frame, w, h, true)
                        } else frame
                        val file = File(dir, "hl_${projectId}_${clipId}.jpg")
                        FileOutputStream(file).use { fos ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                        }
                        if (scaled !== frame) scaled.recycle()
                        frame.recycle()
                        file.absolutePath
                    } finally {
                        runCatching { retriever.release() }
                    }
                }.getOrNull()
                clipId to outPath
            }
        }.awaitAll().mapNotNull { (id, path) -> path?.let { id to it } }.toMap()
    }
}
