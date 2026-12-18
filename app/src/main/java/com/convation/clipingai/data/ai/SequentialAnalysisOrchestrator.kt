package com.convation.clipingai.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.convation.clipingai.data.local.HighlightClipEntity
import com.convation.clipingai.data.local.HighlightDao
import com.convation.clipingai.data.local.TranscriptDao
import com.convation.clipingai.data.local.TranscriptSegmentEntity
import com.convation.clipingai.domain.model.DurationPreset
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.HighlightWeights
import com.convation.clipingai.domain.model.ModelRole
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.TranscriptLanguage
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.domain.model.WordTiming
import com.convation.clipingai.domain.util.SubtitleFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.min

data class AnalysisProgressState(
    val isRunning: Boolean = false,
    val stageName: String = "",
    val progressPercent: Int = 0,
    val detail: String = ""
)

data class AnalysisRunSummary(
    val segmentsCount: Int,
    val highlightsCount: Int,
    val usedWhisper: Boolean,
    val usedVlm: Boolean,
    val usedYamnet: Boolean,
    val usedYuNet: Boolean,
    val visualTelemetry: List<FrameVisualTelemetry>
)

class SequentialAnalysisOrchestrator(
    private val context: Context,
    private val audioExtractor: AudioExtractor,
    private val onnxRunner: OnnxModelRunner,
    private val highlightEngine: HighlightDetectionEngine,
    private val modelManager: ModelManagerRepository,
    private val transcriptDao: TranscriptDao,
    private val highlightDao: HighlightDao
) {
    @Volatile
    private var cancelRequested = false

    fun requestCancel() {
        cancelRequested = true
        WhisperNativeBridge.cancel()
        VlmNativeBridge.cancel()
    }

    /**
     * Runs the complete multi-modal analysis sequentially so only one heavy AI model
     * occupies RAM at any given moment (safe for 8GB Android devices).
     */
    suspend fun analyzeProject(
        project: VideoProject,
        language: TranscriptLanguage,
        durationPreset: DurationPreset,
        customDurationSec: Int?,
        weights: HighlightWeights,
        onProgress: (AnalysisProgressState) -> Unit
    ): Result<AnalysisRunSummary> = withContext(Dispatchers.Default) {
        cancelRequested = false
        var pcmFile: File? = null

        fun report(stage: String, pct: Int, detail: String) {
            onProgress(AnalysisProgressState(true, stage, pct, detail))
            StudioBackgroundService.updateProgress(context, "Analyzing ${project.title}", "$stage: $detail", pct)
        }

        runCatching {
            val uri = Uri.parse(project.sourceUri)

            // 1. Audio extraction + acoustic signal profiling
            report("Audio Extraction", 5, "Decoding 16kHz mono audio…")
            var acousticWindows = emptyList<AcousticWindow>()
            var totalSamples16k = 0L
            var effectiveDurationMs = project.durationMs

            if (project.hasAudio) {
                val extracted = audioExtractor.extract16kMonoPcm(uri) { frac ->
                    report("Audio Extraction", 5 + (frac * 15).toInt(), "Decoding audio ${(frac * 100).toInt()}%")
                }.getOrThrow()
                pcmFile = extracted.pcmFile
                acousticWindows = extracted.acousticWindows
                totalSamples16k = extracted.totalSamples16k
                if (extracted.durationMs > 0L) {
                    effectiveDurationMs = extracted.durationMs
                }
            }

            if (cancelRequested || !coroutineContext.isActive) error("Analysis cancelled.")

            // 2. Whisper.cpp offline transcription (chunked 5-minute windows, then unloaded)
            val whisperModel = modelManager.findActiveModelPath(ModelRole.SPEECH_ASR)
            var segments = emptyList<TranscriptSegment>()
            var usedWhisper = false

            if (whisperModel != null && pcmFile != null && totalSamples16k > 0L) {
                report("Speech Transcription", 22, "Loading Whisper.cpp…")
                if (WhisperNativeBridge.loadModel(whisperModel.primaryPath)) {
                    try {
                        usedWhisper = true
                        segments = transcribeInChunks(
                            projectId = project.id,
                            pcmFile = pcmFile!!,
                            totalSamples = totalSamples16k,
                            language = language,
                            onChunkProgress = { pct ->
                                report("Speech Transcription", 24 + (pct * 0.28).toInt(), "Transcribing ($pct%)…")
                            }
                        )
                        transcriptDao.deleteForProject(project.id)
                        if (segments.isNotEmpty()) {
                            transcriptDao.insertAll(segments.map { TranscriptSegmentEntity.fromDomain(it) })
                        }
                    } finally {
                        // Crucial: release Whisper memory before loading ONNX or Qwen3-VL
                        WhisperNativeBridge.unload()
                    }
                }
            } else {
                segments = transcriptDao.getForProject(project.id).map { it.toDomain() }
            }

            if (cancelRequested || !coroutineContext.isActive) error("Analysis cancelled.")

            // 3. YAMNet audio event detection (if installed)
            val yamnetModel = modelManager.findActiveModelPath(ModelRole.AUDIO_EVENTS)
            var audioEvents = emptyList<AudioEventDetection>()
            if (yamnetModel != null && pcmFile != null && effectiveDurationMs > 0L) {
                report("Audio Events", 54, "Detecting laughter, applause & vocal spikes…")
                audioEvents = onnxRunner.classifyAudioEvents(
                    yamnetModelFile = File(yamnetModel.primaryPath),
                    audioExtractor = audioExtractor,
                    pcmFile = pcmFile!!,
                    durationMs = effectiveDurationMs
                )
            }

            if (cancelRequested || !coroutineContext.isActive) error("Analysis cancelled.")

            // 4. Visual frame sampling + TransNetV2 scene boundaries + YuNet face tracking
            report("Visual Analysis", 62, "Sampling video frames & detecting scenes/faces…")
            val transNetFile = modelManager.findActiveModelPath(ModelRole.SCENE_BOUNDARY)?.let { File(it.primaryPath) }
            val yuNetFile = modelManager.findActiveModelPath(ModelRole.FACE_TRACKING)?.let { File(it.primaryPath) }
            val visualTelemetry = analyzeVisualFrames(
                uri = uri,
                durationMs = effectiveDurationMs,
                processingMode = project.processingMode,
                transNetFile = transNetFile,
                yuNetFile = yuNetFile
            )

            if (cancelRequested || !coroutineContext.isActive) error("Analysis cancelled.")

            // 5. Optional Qwen3-VL-2B-Instruct sequential multimodal evaluation
            val vlmModel = if (project.processingMode != ProcessingMode.LITE) {
                modelManager.findActiveModelPath(ModelRole.VISION_LANGUAGE)
            } else {
                null
            }
            var vlmLoaded = false
            if (vlmModel != null) {
                report("Multimodal Understanding", 78, "Loading Qwen3-VL-2B-Instruct…")
                VlmNativeBridge.init(context.applicationInfo.nativeLibraryDir)
                vlmLoaded = VlmNativeBridge.loadModel(
                    modelPath = vlmModel.primaryPath,
                    mmprojPath = vlmModel.auxiliaryPath,
                    nCtx = 2048,
                    threads = 4
                )
            }

            val highlights: List<HighlightClip>
            try {
                report("Highlight Scoring", 88, "Scoring & refining clip boundaries…")
                highlights = highlightEngine.detectHighlights(
                    projectId = project.id,
                    videoDurationMs = effectiveDurationMs,
                    clippingMode = project.clippingMode,
                    durationPreset = durationPreset,
                    customDurationSec = customDurationSec,
                    weights = weights,
                    segments = segments,
                    acousticWindows = acousticWindows,
                    audioEvents = audioEvents,
                    visualTelemetry = visualTelemetry,
                    vlmEnabled = vlmLoaded,
                    sampleRgbForWindow = { startMs, endMs ->
                        sampleWindowFramesRgb(uri, startMs, endMs)
                    }
                )
            } finally {
                if (vlmLoaded) {
                    VlmNativeBridge.unload()
                }
            }

            highlightDao.deleteForProject(project.id)
            if (highlights.isNotEmpty()) {
                highlightDao.insertAll(highlights.map { HighlightClipEntity.fromDomain(it) })
            }

            report("Complete", 100, "Found ${highlights.size} highlight clips.")
            AnalysisRunSummary(
                segmentsCount = segments.size,
                highlightsCount = highlights.size,
                usedWhisper = usedWhisper,
                usedVlm = vlmLoaded,
                usedYamnet = audioEvents.isNotEmpty(),
                usedYuNet = yuNetFile != null,
                visualTelemetry = visualTelemetry
            )
        }.also {
            runCatching { pcmFile?.delete() }
            StudioBackgroundService.stop(context)
            onProgress(AnalysisProgressState(isRunning = false))
        }
    }

    private fun transcribeInChunks(
        projectId: Long,
        pcmFile: File,
        totalSamples: Long,
        language: TranscriptLanguage,
        onChunkProgress: (Int) -> Unit
    ): List<TranscriptSegment> {
        val chunkSamples = AudioExtractor.TARGET_SAMPLE_RATE * 300 // 5 minutes per chunk
        val allSegments = mutableListOf<TranscriptSegment>()
        var offsetSamples = 0L
        var segIdx = 0

        while (offsetSamples < totalSamples && !cancelRequested) {
            val count = min(chunkSamples.toLong(), totalSamples - offsetSamples).toInt()
            val pcm = audioExtractor.readFloatWindow(pcmFile, offsetSamples, count)
            if (pcm.isEmpty()) break

            val chunkStartMs = (offsetSamples * 1000L) / AudioExtractor.TARGET_SAMPLE_RATE
            val chunkBasePct = ((offsetSamples.toDouble() / totalSamples.toDouble()) * 100.0).toInt()
            val chunkSpanPct = ((count.toDouble() / totalSamples.toDouble()) * 100.0).toInt().coerceAtLeast(1)

            val nativeSegs = WhisperNativeBridge.transcribe(
                pcm = pcm,
                language = language.whisperCode,
                initialPrompt = language.initialPrompt,
                threads = 4
            ) { localPct ->
                onChunkProgress((chunkBasePct + (localPct * chunkSpanPct) / 100).coerceIn(0, 100))
            }

            nativeSegs.forEach { s ->
                val cleaned = SubtitleFormatter.cleanAndPunctuate(s.text)
                if (cleaned.isNotBlank()) {
                    allSegments.add(
                        TranscriptSegment(
                            projectId = projectId,
                            segmentIndex = segIdx++,
                            startMs = chunkStartMs + s.startMs,
                            endMs = chunkStartMs + s.endMs,
                            text = cleaned,
                            language = language.whisperCode,
                            words = s.words.map { w ->
                                WordTiming(
                                    text = w.text.trim(),
                                    startMs = chunkStartMs + w.startMs,
                                    endMs = chunkStartMs + w.endMs,
                                    probability = w.prob
                                )
                            }.filter { it.text.isNotEmpty() }
                        )
                    )
                }
            }
            offsetSamples += count
        }
        return allSegments
    }

    private fun analyzeVisualFrames(
        uri: Uri,
        durationMs: Long,
        processingMode: ProcessingMode,
        transNetFile: File?,
        yuNetFile: File?
    ): List<FrameVisualTelemetry> {
        if (durationMs <= 0L) return emptyList()

        val maxSampledFrames = when (processingMode) {
            ProcessingMode.LITE -> 60
            ProcessingMode.BALANCED -> 120
            ProcessingMode.QUALITY -> 180
        }
        val minStepMs = when (processingMode) {
            ProcessingMode.LITE -> 4_000L
            ProcessingMode.BALANCED -> 2_000L
            ProcessingMode.QUALITY -> 1_000L
        }
        val stepMs = maxOf(minStepMs, durationMs / maxSampledFrames)

        val retriever = MediaMetadataRetriever()
        val sampled = mutableListOf<Pair<Long, Bitmap>>()
        val yuNetSession = onnxRunner.createSession(yuNetFile)

        try {
            retriever.setDataSource(context, uri)
            var tMs = 500L
            while (tMs < durationMs && sampled.size < maxSampledFrames && !cancelRequested) {
                val frame = retriever.getFrameAtTime(tMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    val thumb = Bitmap.createScaledBitmap(frame, 320, 180, true)
                    if (thumb !== frame) frame.recycle()
                    sampled.add(tMs to thumb)
                }
                tMs += stepMs
            }

            if (sampled.isEmpty()) return emptyList()

            val sceneScores = onnxRunner.computeSceneBoundaryScores(transNetFile, sampled)
            val telemetry = mutableListOf<FrameVisualTelemetry>()

            for (i in sampled.indices) {
                val (ts, bmp) = sampled[i]
                val motion = if (i == 0) 0.0 else onnxRunner.computeMeanLumaDifference(sampled[i - 1].second, bmp)
                val faces = onnxRunner.detectFacesYuNet(yuNetSession, bmp)
                telemetry.add(
                    FrameVisualTelemetry(
                        timestampMs = ts,
                        sceneCutScore = sceneScores.getOrElse(i) { 0.0 },
                        motionScore = motion,
                        faces = faces
                    )
                )
            }
            return telemetry
        } finally {
            sampled.forEach { (_, bmp) -> runCatching { bmp.recycle() } }
            runCatching { yuNetSession?.close() }
            runCatching { retriever.release() }
        }
    }

    private fun sampleWindowFramesRgb(
        uri: Uri,
        startMs: Long,
        endMs: Long
    ): Triple<ByteArray, IntArray, IntArray>? {
        val span = (endMs - startMs).coerceAtLeast(1_000L)
        val timestamps = listOf(
            startMs + span / 5,
            startMs + span / 2,
            startMs + (span * 4) / 5
        )
        val retriever = MediaMetadataRetriever()
        val widths = mutableListOf<Int>()
        val heights = mutableListOf<Int>()
        val byteStream = ByteArrayOutputStream()

        try {
            retriever.setDataSource(context, uri)
            for (ts in timestamps) {
                val frame = retriever.getFrameAtTime(ts * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                val (rgb, w, h) = onnxRunner.bitmapToRgb24(frame, targetWidth = 336)
                frame.recycle()
                byteStream.write(rgb)
                widths.add(w)
                heights.add(h)
            }
        } finally {
            runCatching { retriever.release() }
        }

        if (widths.isEmpty()) return null
        return Triple(byteStream.toByteArray(), widths.toIntArray(), heights.toIntArray())
    }
}
