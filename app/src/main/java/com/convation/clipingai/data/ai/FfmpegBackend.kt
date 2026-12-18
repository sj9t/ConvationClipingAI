package com.convation.clipingai.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Optional FFmpeg processing backend for operations beyond AndroidX Media3 Transformer.
 * Core trimming, 9:16 reframing, Gaussian blur, captions, and H.264/AAC hardware export run
 * natively via Media3 Transformer + MediaExtractor/MediaMuxer with Apache-2.0 licensing.
 */
object FfmpegBackend {

    private val candidatePaths = listOf(
        "/data/data/com.termux/files/usr/bin/ffmpeg",
        "/system/bin/ffmpeg",
        "/vendor/bin/ffmpeg"
    )

    fun findAvailableFfmpegBinary(): String? =
        candidatePaths.firstOrNull { File(it).canExecute() }

    suspend fun runIfAvailable(args: List<String>): Result<String> = withContext(Dispatchers.IO) {
        val binary = findAvailableFfmpegBinary()
            ?: return@withContext Result.failure(
                IllegalStateException("External FFmpeg binary not installed; using Media3 Transformer backend.")
            )
        runCatching {
            val process = ProcessBuilder(listOf(binary) + args)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            val code = process.waitFor()
            if (code != 0) error("FFmpeg exited with code $code: ${output.takeLast(300)}")
            output
        }
    }
}
