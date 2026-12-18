package com.convation.clipingai.data.ai

import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.util.SubtitleFormatter
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class VadSpeechInterval(
    val startMs: Long,
    val endMs: Long,
    val samples: FloatArray
)

class SherpaOnnxEngine {

    /**
     * Runs Silero VAD (via Sherpa-ONNX) on 16kHz mono PCM to detect speech boundaries
     * and filter out silent intervals.
     */
    suspend fun detectSpeechSegments(
        sileroVadOnnxPath: String,
        audioExtractor: AudioExtractor,
        pcmFile: File,
        totalSamples16k: Long
    ): List<VadSpeechInterval> = withContext(Dispatchers.Default) {
        val vadFile = File(sileroVadOnnxPath)
        if (!vadFile.exists()) return@withContext emptyList()

        val config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = vadFile.absolutePath,
                threshold = 0.5f,
                minSilenceDuration = 0.35f,
                minSpeechDuration = 0.25f,
                windowSize = 512,
                maxSpeechDuration = 20.0f
            ),
            sampleRate = AudioExtractor.TARGET_SAMPLE_RATE,
            numThreads = 1,
            provider = "cpu"
        )

        val intervals = mutableListOf<VadSpeechInterval>()
        val vad = runCatching { Vad(assetManager = null, config = config) }.getOrNull()
            ?: return@withContext emptyList()

        try {
            val readChunk = 512 * 100 // ~3.2s per disk read
            var offset = 0L
            while (offset < totalSamples16k) {
                val samples = audioExtractor.readFloatWindow(pcmFile, offset, readChunk)
                if (samples.isEmpty()) break
                var pos = 0
                while (pos + 512 <= samples.size) {
                    vad.acceptWaveform(samples.copyOfRange(pos, pos + 512))
                    pos += 512
                }
                while (!vad.empty()) {
                    val seg = vad.front()
                    vad.pop()
                    val startMs = (seg.start * 1000L) / AudioExtractor.TARGET_SAMPLE_RATE
                    val durMs = (seg.samples.size * 1000L) / AudioExtractor.TARGET_SAMPLE_RATE
                    intervals.add(VadSpeechInterval(startMs, startMs + durMs, seg.samples))
                }
                offset += samples.size
            }
            vad.flush()
            while (!vad.empty()) {
                val seg = vad.front()
                vad.pop()
                val startMs = (seg.start * 1000L) / AudioExtractor.TARGET_SAMPLE_RATE
                val durMs = (seg.samples.size * 1000L) / AudioExtractor.TARGET_SAMPLE_RATE
                intervals.add(VadSpeechInterval(startMs, startMs + durMs, seg.samples))
            }
        } finally {
            runCatching { vad.release() }
        }
        intervals
    }

    /**
     * Transcribes speech intervals using Sherpa-ONNX OfflineRecognizer (Whisper Tiny INT8 ONNX).
     */
    suspend fun transcribeWithWhisperOnnx(
        projectId: Long,
        encoderOnnxPath: String,
        decoderOnnxPath: String,
        tokensPath: String,
        languageCode: String,
        speechIntervals: List<VadSpeechInterval>
    ): List<TranscriptSegment> = withContext(Dispatchers.Default) {
        if (!File(encoderOnnxPath).exists() || !File(decoderOnnxPath).exists() || !File(tokensPath).exists()) {
            return@withContext emptyList()
        }

        val lang = when (languageCode.lowercase()) {
            "hi" -> "hi"
            "en" -> "en"
            else -> ""
        }

        val modelConfig = OfflineModelConfig(
            whisper = OfflineWhisperModelConfig(
                encoder = encoderOnnxPath,
                decoder = decoderOnnxPath,
                language = lang,
                task = "transcribe",
                enableTokenTimestamps = true,
                enableSegmentTimestamps = true
            ),
            tokens = tokensPath,
            numThreads = 2,
            provider = "cpu",
            modelType = "whisper"
        )

        val recognizer = runCatching {
            OfflineRecognizer(
                assetManager = null,
                config = OfflineRecognizerConfig(modelConfig = modelConfig)
            )
        }.getOrNull() ?: return@withContext emptyList()

        val results = mutableListOf<TranscriptSegment>()
        try {
            speechIntervals.forEachIndexed { idx, interval ->
                val stream = recognizer.createStream()
                try {
                    stream.acceptWaveform(interval.samples, AudioExtractor.TARGET_SAMPLE_RATE)
                    recognizer.decode(stream)
                    val res = recognizer.getResult(stream)
                    val cleaned = SubtitleFormatter.cleanAndPunctuate(res.text)
                    if (cleaned.isNotBlank()) {
                        results.add(
                            TranscriptSegment(
                                projectId = projectId,
                                segmentIndex = idx,
                                startMs = interval.startMs,
                                endMs = interval.endMs,
                                text = cleaned,
                                language = res.lang.ifBlank { languageCode }
                            )
                        )
                    }
                } finally {
                    stream.release()
                }
            }
        } finally {
            runCatching { recognizer.release() }
        }
        results
    }
}
