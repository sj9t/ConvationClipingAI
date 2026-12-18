package com.convation.clipingai.data.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class AudioEventDetection(
    val startMs: Long,
    val endMs: Long,
    val label: String,
    val confidence: Float
)

data class FaceBox(
    val centerXNorm: Float,
    val centerYNorm: Float,
    val widthNorm: Float,
    val heightNorm: Float,
    val confidence: Float
)

data class FrameVisualTelemetry(
    val timestampMs: Long,
    val sceneCutScore: Double,
    val motionScore: Double,
    val faces: List<FaceBox>
)

class OnnxModelRunner {

    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    /**
     * Runs YAMNet ONNX on 0.975s (15600 samples) windows when [yamnetModelFile] exists.
     */
    suspend fun classifyAudioEvents(
        yamnetModelFile: File?,
        audioExtractor: AudioExtractor,
        pcmFile: File,
        durationMs: Long
    ): List<AudioEventDetection> = withContext(Dispatchers.Default) {
        if (yamnetModelFile == null || !yamnetModelFile.exists()) return@withContext emptyList()

        val detections = mutableListOf<AudioEventDetection>()
        val windowSamples = 15_600
        val stepSamples = 16_000L // 1s stride
        val totalSamples = (durationMs * AudioExtractor.TARGET_SAMPLE_RATE) / 1000L

        createSession(yamnetModelFile)?.use { session ->
            val inputName = session.inputNames.firstOrNull() ?: return@use
            var pos = 0L
            while (pos + windowSamples <= totalSamples) {
                val samples = audioExtractor.readFloatWindow(pcmFile, pos, windowSamples)
                if (samples.size == windowSamples) {
                    val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(samples), longArrayOf(samples.size.toLong()))
                    tensor.use { inputTensor ->
                        session.run(mapOf(inputName to inputTensor)).use { result ->
                            val rawScores = extractFloatScores(result[0].value)
                            if (rawScores.isNotEmpty()) {
                                val startMs = (pos * 1000L) / AudioExtractor.TARGET_SAMPLE_RATE
                                mapYamnetAudioSetScores(rawScores)?.let { (label, conf) ->
                                    detections.add(AudioEventDetection(startMs, startMs + 1000L, label, conf))
                                }
                            }
                        }
                    }
                }
                pos += stepSamples
            }
        }
        detections
    }

    /**
     * Runs YuNet ONNX face detector on a sampled frame scaled to 320x240.
     */
    fun detectFacesYuNet(session: OrtSession?, frame: Bitmap): List<FaceBox> {
        if (session == null) return emptyList()
        val targetW = 320
        val targetH = 240
        val resized = if (frame.width == targetW && frame.height == targetH) {
            frame
        } else {
            Bitmap.createScaledBitmap(frame, targetW, targetH, true)
        }

        val pixels = IntArray(targetW * targetH)
        resized.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (resized !== frame) resized.recycle()

        // NCHW BGR float32 [1, 3, 240, 320]
        val inputData = FloatArray(3 * targetW * targetH)
        val planeSize = targetW * targetH
        for (i in pixels.indices) {
            val p = pixels[i]
            inputData[i] = Color.blue(p).toFloat()
            inputData[planeSize + i] = Color.green(p).toFloat()
            inputData[2 * planeSize + i] = Color.red(p).toFloat()
        }

        val inputName = session.inputNames.firstOrNull() ?: return emptyList()
        val boxes = mutableListOf<FaceBox>()
        OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(inputData),
            longArrayOf(1, 3, targetH.toLong(), targetW.toLong())
        ).use { tensor ->
            runCatching {
                session.run(mapOf(inputName to tensor)).use { outputs ->
                    // YuNet standard outputs loc / conf / iou or post-processed [N, 15]
                    if (outputs.size() == 1) {
                        val raw = extract2DFloatArray(outputs[0].value)
                        raw.forEach { row ->
                            if (row.size >= 15) {
                                val score = row[14]
                                if (score >= 0.6f) {
                                    val x = row[0] / targetW
                                    val y = row[1] / targetH
                                    val w = row[2] / targetW
                                    val h = row[3] / targetH
                                    boxes.add(
                                        FaceBox(
                                            centerXNorm = (x + w / 2f).coerceIn(0f, 1f),
                                            centerYNorm = (y + h / 2f).coerceIn(0f, 1f),
                                            widthNorm = w.coerceIn(0f, 1f),
                                            heightNorm = h.coerceIn(0f, 1f),
                                            confidence = score
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        return boxes
    }

    /**
     * Runs TransNetV2 ONNX if installed on batches of 48x27 RGB frames, or computes deterministic
     * histogram + luminance delta shot transition scores when TransNetV2 is not installed.
     */
    fun computeSceneBoundaryScores(
        transNetModelFile: File?,
        sampledFrames: List<Pair<Long, Bitmap>>
    ): List<Double> {
        if (sampledFrames.isEmpty()) return emptyList()

        if (transNetModelFile != null && transNetModelFile.exists() && sampledFrames.size >= 8) {
            val neuralScores = runTransNetOnnx(transNetModelFile, sampledFrames)
            if (neuralScores.size == sampledFrames.size) {
                return neuralScores
            }
        }

        // Deterministic luminance + RGB histogram delta fallback
        val scores = MutableList(sampledFrames.size) { 0.0 }
        var prevHist: FloatArray? = null
        for (i in sampledFrames.indices) {
            val hist = computeColorHistogram(sampledFrames[i].second)
            if (prevHist != null) {
                var l1 = 0.0
                for (b in hist.indices) {
                    l1 += abs(hist[b] - prevHist[b])
                }
                scores[i] = (l1 * 0.5).coerceIn(0.0, 1.0)
            }
            prevHist = hist
        }
        return scores
    }

    fun createSession(modelFile: File?): OrtSession? {
        if (modelFile == null || !modelFile.exists()) return null
        return runCatching {
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
            }
            env.createSession(modelFile.absolutePath, opts)
        }.getOrNull()
    }

    private fun runTransNetOnnx(
        modelFile: File,
        sampledFrames: List<Pair<Long, Bitmap>>
    ): List<Double> = runCatching {
        val session = createSession(modelFile) ?: return emptyList()
        session.use { s ->
            val inputName = s.inputNames.firstOrNull() ?: return emptyList()
            val windowSize = 100
            val w = 48
            val h = 27
            val allScores = mutableListOf<Double>()

            var start = 0
            while (start < sampledFrames.size) {
                val end = min(start + windowSize, sampledFrames.size)
                val count = end - start
                val buf = FloatArray(windowSize * h * w * 3)
                var idx = 0
                for (slot in 0 until windowSize) {
                    val bmp = sampledFrames[if (slot < count) start + slot else end - 1].second
                    val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
                    val pixels = IntArray(w * h)
                    scaled.getPixels(pixels, 0, w, 0, 0, w, h)
                    if (scaled !== bmp) scaled.recycle()
                    for (p in pixels) {
                        buf[idx++] = Color.red(p).toFloat()
                        buf[idx++] = Color.green(p).toFloat()
                        buf[idx++] = Color.blue(p).toFloat()
                    }
                }
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(buf),
                    longArrayOf(1, windowSize.toLong(), h.toLong(), w.toLong(), 3)
                ).use { tensor ->
                    s.run(mapOf(inputName to tensor)).use { out ->
                        val raw = extractFloatScores(out[0].value)
                        for (j in 0 until count) {
                            val v = raw.getOrElse(j) { 0f }.toDouble()
                            val prob = if (v < 0.0 || v > 1.0) {
                                1.0 / (1.0 + kotlin.math.exp(-v))
                            } else {
                                v
                            }
                            allScores.add(prob.coerceIn(0.0, 1.0))
                        }
                    }
                }
                start = end
            }
            allScores
        }
    }.getOrDefault(emptyList())

    private fun computeColorHistogram(bmp: Bitmap): FloatArray {
        val small = Bitmap.createScaledBitmap(bmp, 48, 27, true)
        val pixels = IntArray(48 * 27)
        small.getPixels(pixels, 0, 48, 0, 0, 48, 27)
        if (small !== bmp) small.recycle()

        val bins = FloatArray(24) // 8 bins per R,G,B
        for (p in pixels) {
            bins[(Color.red(p) ushr 5)] += 1f
            bins[8 + (Color.green(p) ushr 5)] += 1f
            bins[16 + (Color.blue(p) ushr 5)] += 1f
        }
        val norm = (pixels.size * 3).toFloat().coerceAtLeast(1f)
        for (i in bins.indices) bins[i] /= norm
        return bins
    }

    private fun extractFloatScores(value: Any?): FloatArray = when (value) {
        is FloatArray -> value
        is Array<*> -> {
            val first = value.firstOrNull()
            when (first) {
                is FloatArray -> first
                is Array<*> -> {
                    // Handle 3D [1, N, 1] outputs (e.g. TransNetV2 [1, 100, 1]) by flattening rows
                    FloatArray(first.size) { rowIdx ->
                        (first[rowIdx] as? FloatArray)?.firstOrNull() ?: 0f
                    }
                }
                else -> FloatArray(0)
            }
        }
        else -> FloatArray(0)
    }

    private fun extract2DFloatArray(value: Any?): List<FloatArray> = when (value) {
        is Array<*> -> value.mapNotNull { it as? FloatArray }
        else -> emptyList()
    }

    /**
     * Maps AudioSet 521-class YAMNet indices (Speech=0, Laughter=13, Shout=10, Screaming=11,
     * Applause=61, Cheering=62, Music=132) to highlight audio events.
     */
    private fun mapYamnetAudioSetScores(scores: FloatArray): Pair<String, Float>? {
        if (scores.size < 140) return null
        val candidates = listOf(
            "Laughter" to max(scores[13], scores[14]),
            "Applause" to scores[61],
            "Cheering" to scores[62],
            "Shouting" to max(scores[10], scores[11]),
            "Music" to scores[132],
            "Speech" to scores[0]
        )
        val best = candidates.maxByOrNull { it.second } ?: return null
        return if (best.second >= 0.25f) best else null
    }

    fun computeMeanLumaDifference(a: Bitmap, b: Bitmap): Double {
        val sa = Bitmap.createScaledBitmap(a, 32, 18, true)
        val sb = Bitmap.createScaledBitmap(b, 32, 18, true)
        val pa = IntArray(32 * 18)
        val pb = IntArray(32 * 18)
        sa.getPixels(pa, 0, 32, 0, 0, 32, 18)
        sb.getPixels(pb, 0, 32, 0, 0, 32, 18)
        if (sa !== a) sa.recycle()
        if (sb !== b) sb.recycle()
        var diff = 0.0
        for (i in pa.indices) {
            val la = 0.299 * Color.red(pa[i]) + 0.587 * Color.green(pa[i]) + 0.114 * Color.blue(pa[i])
            val lb = 0.299 * Color.red(pb[i]) + 0.587 * Color.green(pb[i]) + 0.114 * Color.blue(pb[i])
            diff += abs(la - lb) / 255.0
        }
        return (diff / pa.size).coerceIn(0.0, 1.0)
    }

    fun bitmapToRgb24(bitmap: Bitmap, targetWidth: Int = 384): Triple<ByteArray, Int, Int> {
        val scale = min(1f, targetWidth.toFloat() / max(1, bitmap.width))
        val w = max(16, ((bitmap.width * scale).toInt() / 2) * 2)
        val h = max(16, ((bitmap.height * scale).toInt() / 2) * 2)
        val scaled = if (w == bitmap.width && h == bitmap.height) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        }
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== bitmap) scaled.recycle()

        val rgb = ByteArray(w * h * 3)
        var outIdx = 0
        for (p in pixels) {
            rgb[outIdx++] = Color.red(p).toByte()
            rgb[outIdx++] = Color.green(p).toByte()
            rgb[outIdx++] = Color.blue(p).toByte()
        }
        return Triple(rgb, w, h)
    }
}
