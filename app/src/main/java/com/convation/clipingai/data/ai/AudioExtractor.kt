package com.convation.clipingai.data.ai

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class AcousticWindow(
    val secondIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val rmsEnergy: Double,
    val dbLevel: Double,
    val isSilence: Boolean,
    val energyDelta: Double
)

data class ExtractedAudioResult(
    val pcmFile: File,
    val totalSamples16k: Long,
    val durationMs: Long,
    val acousticWindows: List<AcousticWindow>
)

class AudioExtractor(private val context: Context) {

    /**
     * Decodes the audio track of [videoUri] into a 16kHz mono 16-bit PCM raw file on disk
     * so even 1–2 hour videos stay within strict RAM budgets on 8GB Android devices.
     */
    suspend fun extract16kMonoPcm(
        videoUri: Uri,
        cacheKey: String? = null,
        onProgress: (Float) -> Unit = {}
    ): Result<ExtractedAudioResult> = withContext(Dispatchers.IO) {
        runCatching {
            val outDir = File(context.cacheDir, "audio_pcm").apply { mkdirs() }
            val outFile = if (!cacheKey.isNullOrBlank()) {
                File(outDir, "pcm_${cacheKey}.raw")
            } else {
                File(outDir, "pcm_${System.currentTimeMillis()}.raw")
            }

            if (!cacheKey.isNullOrBlank() && outFile.exists() && outFile.length() > 32_000L) {
                val samples = outFile.length() / 2L
                val windows = analyzeAcousticWindows(outFile)
                onProgress(1f)
                return@runCatching ExtractedAudioResult(
                    pcmFile = outFile,
                    totalSamples16k = samples,
                    durationMs = (samples * 1000L) / TARGET_SAMPLE_RATE,
                    acousticWindows = windows
                )
            }

            val writeFile = if (!cacheKey.isNullOrBlank()) {
                File(outDir, "pcm_${cacheKey}.raw.part")
            } else {
                outFile
            }

            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            var totalSamplesWritten = 0L
            var trackDurationUs = 0L

            try {
                if (videoUri.scheme == "file" && !videoUri.path.isNullOrBlank()) {
                    extractor.setDataSource(videoUri.path!!)
                } else {
                    extractor.setDataSource(context, videoUri, null)
                }
                val audioTrackIndex = (0 until extractor.trackCount).firstOrNull { idx ->
                    val mime = extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)
                    mime?.startsWith("audio/") == true
                } ?: error("No audio track found in video.")

                extractor.selectTrack(audioTrackIndex)
                val inputFormat = extractor.getTrackFormat(audioTrackIndex)
                val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                    ?: error("Missing audio MIME type.")
                trackDurationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                    inputFormat.getLong(MediaFormat.KEY_DURATION)
                } else {
                    0L
                }

                var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else {
                    44_100
                }
                var channelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else {
                    2
                }

                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(inputFormat, null, null, 0)
                codec.start()

                val bufferInfo = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                val monoChunk = FloatArray(8192)

                DataOutputStream(BufferedOutputStream(FileOutputStream(writeFile), 64 * 1024)).use { dos ->
                    while (!outputDone) {
                        if (!inputDone) {
                            val inIdx = codec.dequeueInputBuffer(10_000L)
                            if (inIdx >= 0) {
                                val inBuf = codec.getInputBuffer(inIdx)
                                val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(
                                        inIdx,
                                        0,
                                        0,
                                        0L,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    val ptsUs = extractor.sampleTime
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, 0)
                                    if (trackDurationUs > 0L && ptsUs > 0L) {
                                        onProgress((ptsUs.toFloat() / trackDurationUs.toFloat()).coerceIn(0f, 1f))
                                    }
                                    extractor.advance()
                                }
                            }
                        }

                        val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                        when {
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                val outFmt = codec.outputFormat
                                if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                    sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                }
                                if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                    channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                }
                            }

                            outIdx >= 0 -> {
                                val outBuf = codec.getOutputBuffer(outIdx)
                                if (outBuf != null && bufferInfo.size > 0) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                    val totalShorts = shortBuf.remaining()
                                    val ch = channelCount.coerceAtLeast(1)
                                    val frames = totalShorts / ch

                                    val mono = if (frames <= monoChunk.size) monoChunk else FloatArray(frames)
                                    for (f in 0 until frames) {
                                        var sum = 0f
                                        for (c in 0 until ch) {
                                            sum += shortBuf.get() / 32768f
                                        }
                                        mono[f] = sum / ch
                                    }

                                    totalSamplesWritten += resampleAndWrite16k(
                                        mono = mono,
                                        frameCount = frames,
                                        srcRate = sampleRate,
                                        dos = dos
                                    )
                                }
                                codec.releaseOutputBuffer(outIdx, false)
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    outputDone = true
                                }
                            }
                        }
                    }
                }
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { extractor.release() }
            }

            if (writeFile != outFile) {
                if (outFile.exists()) outFile.delete()
                if (!writeFile.renameTo(outFile)) {
                    writeFile.copyTo(outFile, overwrite = true)
                    writeFile.delete()
                }
            }

            val acousticWindows = analyzeAcousticWindows(outFile)
            val durationMs = (totalSamplesWritten * 1000L) / TARGET_SAMPLE_RATE
            onProgress(1f)

            ExtractedAudioResult(
                pcmFile = outFile,
                totalSamples16k = totalSamplesWritten,
                durationMs = max(durationMs, trackDurationUs / 1000L),
                acousticWindows = acousticWindows
            )
        }
    }

    fun readFloatWindow(
        pcmFile: File,
        startSample: Long,
        sampleCount: Int
    ): FloatArray {
        val byteOffset = startSample * 2L
        val fileLen = pcmFile.length()
        if (byteOffset >= fileLen || sampleCount <= 0) return FloatArray(0)
        val availableSamples = ((fileLen - byteOffset) / 2L).toInt()
        val toRead = min(sampleCount, availableSamples)
        val bytes = ByteArray(toRead * 2)
        FileInputStream(pcmFile).use { fis ->
            var skipped = 0L
            while (skipped < byteOffset) {
                val s = fis.skip(byteOffset - skipped)
                if (s <= 0) break
                skipped += s
            }
            var readTotal = 0
            while (readTotal < bytes.size) {
                val r = fis.read(bytes, readTotal, bytes.size - readTotal)
                if (r <= 0) break
                readTotal += r
            }
        }
        val shortBuf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(toRead) { shortBuf.get() / 32768f }
    }

    private fun resampleAndWrite16k(
        mono: FloatArray,
        frameCount: Int,
        srcRate: Int,
        dos: DataOutputStream
    ): Long {
        if (frameCount <= 0 || srcRate <= 0) return 0L
        var written = 0L
        if (srcRate == TARGET_SAMPLE_RATE) {
            for (i in 0 until frameCount) {
                val s = (mono[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                dos.writeByte(s.toInt() and 0xFF)
                dos.writeByte((s.toInt() shr 8) and 0xFF)
                written++
            }
            return written
        }
        val step = srcRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        var pos = 0.0
        while (pos < frameCount - 1) {
            val idx = pos.toInt()
            val frac = (pos - idx).toFloat()
            val sample = mono[idx] * (1f - frac) + mono[idx + 1] * frac
            val s = (sample.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            dos.writeByte(s.toInt() and 0xFF)
            dos.writeByte((s.toInt() shr 8) and 0xFF)
            written++
            pos += step
        }
        return written
    }

    private fun analyzeAcousticWindows(pcmFile: File): List<AcousticWindow> {
        val windows = mutableListOf<AcousticWindow>()
        val samplesPerSec = TARGET_SAMPLE_RATE
        val bytesPerSec = samplesPerSec * 2
        val buf = ByteArray(bytesPerSec)
        var secIdx = 0
        var prevRms = 0.0

        FileInputStream(pcmFile).use { fis ->
            while (true) {
                var read = 0
                while (read < buf.size) {
                    val r = fis.read(buf, read, buf.size - read)
                    if (r <= 0) break
                    read += r
                }
                if (read < 320) break

                val count = read / 2
                val sb = ByteBuffer.wrap(buf, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                var sumSq = 0.0
                for (i in 0 until count) {
                    val v = sb.get() / 32768.0
                    sumSq += v * v
                }
                val rms = sqrt(sumSq / count)
                val db = 20.0 * log10(max(rms, 1e-6))
                val delta = abs(rms - prevRms)
                prevRms = rms

                windows.add(
                    AcousticWindow(
                        secondIndex = secIdx,
                        startMs = secIdx * 1000L,
                        endMs = (secIdx + 1) * 1000L,
                        rmsEnergy = rms,
                        dbLevel = db,
                        isSilence = db < -42.0,
                        energyDelta = delta
                    )
                )
                secIdx++
            }
        }
        return windows
    }

    companion object {
        const val TARGET_SAMPLE_RATE = 16_000
    }
}
