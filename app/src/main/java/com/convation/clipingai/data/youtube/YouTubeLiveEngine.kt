package com.convation.clipingai.data.youtube

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.convation.clipingai.data.ai.AudioExtractor
import com.convation.clipingai.data.ai.HookTitleGenerator
import com.convation.clipingai.data.ai.ModelManagerRepository
import com.convation.clipingai.data.ai.OnnxModelRunner
import com.convation.clipingai.data.ai.StudioBackgroundService
import com.convation.clipingai.data.ai.VlmNativeBridge
import com.convation.clipingai.data.ai.WhisperNativeBridge
import com.convation.clipingai.data.local.HighlightClipEntity
import com.convation.clipingai.data.local.HighlightDao
import com.convation.clipingai.data.local.ProjectDao
import com.convation.clipingai.data.local.ProjectEntity
import com.convation.clipingai.data.local.TranscriptDao
import com.convation.clipingai.data.local.TranscriptSegmentEntity
import com.convation.clipingai.domain.model.AnalysisStatus
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.FactorBreakdown
import com.convation.clipingai.domain.model.HighlightCategory
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.HighlightWeights
import com.convation.clipingai.domain.model.LiveClippingControlMode
import com.convation.clipingai.domain.model.LiveDetectedEvent
import com.convation.clipingai.domain.model.LiveMonitorState
import com.convation.clipingai.domain.model.ModelRole
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.TranscriptLanguage
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.model.VideoProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class BufferedSegment(
    val sequenceNumber: Long,
    val file: File,
    val durationMs: Long,
    val capturedAtMs: Long,
    val transcript: String,
    val rmsEnergy: Double,
    val sceneDelta: Double,
    val eventLabel: String?
)

data class LiveDashboardState(
    val monitorState: LiveMonitorState = LiveMonitorState.IDLE,
    val streamUrl: String = "",
    val streamTitle: String = "",
    val bufferSeconds: Int = 60,
    val storageLimitMb: Int = 512,
    val currentBufferSizeMb: Double = 0.0,
    val currentBufferedSeconds: Int = 0,
    val controlMode: LiveClippingControlMode = LiveClippingControlMode.ASSISTED,
    val minScoreThreshold: Int = 75,
    val aiStatusText: String = "Idle",
    val rollingTranscript: List<String> = emptyList(),
    val events: List<LiveDetectedEvent> = emptyList(),
    val errorNote: String? = null
)

class YouTubeLiveEngine(
    private val context: Context,
    private val audioExtractor: AudioExtractor,
    private val onnxRunner: OnnxModelRunner,
    private val hookTitleGenerator: HookTitleGenerator,
    private val modelManager: ModelManagerRepository,
    private val projectDao: ProjectDao,
    private val transcriptDao: TranscriptDao,
    private val highlightDao: HighlightDao
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(LiveDashboardState())
    val state: StateFlow<LiveDashboardState> = _state.asStateFlow()

    private val ringBuffer = ArrayDeque<BufferedSegment>()
    private val bufferLock = Any()
    private var monitorJob: Job? = null
    private var lastTriggeredEventMs = 0L

    fun updateSettings(
        bufferSeconds: Int = _state.value.bufferSeconds,
        controlMode: LiveClippingControlMode = _state.value.controlMode,
        minScoreThreshold: Int = _state.value.minScoreThreshold,
        storageLimitMb: Int = _state.value.storageLimitMb
    ) {
        _state.value = _state.value.copy(
            bufferSeconds = bufferSeconds.coerceIn(15, 300),
            controlMode = controlMode,
            minScoreThreshold = minScoreThreshold.coerceIn(40, 95),
            storageLimitMb = storageLimitMb.coerceIn(128, 4096)
        )
    }

    /**
     * Monitors an authorized unencrypted HLS (.m3u8) stream URL continuously, maintains
     * a rolling ring buffer on disk, scores live segments, and saves highlights without
     * cutting off preceding context.
     */
    fun startMonitoring(
        scope: CoroutineScope,
        authorizedStreamUrl: String,
        streamTitle: String,
        clippingMode: ClippingMode,
        language: TranscriptLanguage,
        weights: HighlightWeights
    ) {
        stopMonitoring()

        val trimmedUrl = authorizedStreamUrl.trim()
        if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
            _state.value = _state.value.copy(
                monitorState = LiveMonitorState.UNSUPPORTED,
                errorNote = "Enter a permitted direct HLS (.m3u8) stream URL to run live monitoring."
            )
            return
        }

        _state.value = _state.value.copy(
            monitorState = LiveMonitorState.CONNECTING,
            streamUrl = trimmedUrl,
            streamTitle = streamTitle.ifBlank { "Live Stream" },
            aiStatusText = "Connecting to authorized HLS stream…",
            errorNote = null
        )

        monitorJob = scope.launch(Dispatchers.IO) {
            val bufferDir = File(context.cacheDir, "live_buffer").apply {
                mkdirs()
                listFiles()?.forEach { it.delete() }
            }
            synchronized(bufferLock) { ringBuffer.clear() }

            var whisperLoaded = false
            val whisperModel = modelManager.findPreferredWhisperCppModel()
            if (whisperModel != null) {
                VlmNativeBridge.init(context.applicationInfo.nativeLibraryDir)
                whisperLoaded = WhisperNativeBridge.loadModel(whisperModel.primaryPath)
            }

            var activePlaylistUrl = trimmedUrl
            var lastSequence = -1L
            var reconnectAttempts = 0
            var streamClockMs = 0L

            try {
                while (isActive) {
                    val playlistText = fetchText(activePlaylistUrl)
                    if (playlistText == null) {
                        reconnectAttempts++
                        _state.value = _state.value.copy(
                            monitorState = LiveMonitorState.RECONNECTING,
                            aiStatusText = "Connection lost — reconnecting (attempt $reconnectAttempts)…",
                            errorNote = "Stream connection interrupted. Saved clips remain preserved."
                        )
                        StudioBackgroundService.updateProgress(
                            context,
                            "YouTube Live Monitor",
                            "Reconnecting to stream (attempt $reconnectAttempts)…",
                            -1
                        )
                        delay((reconnectAttempts * 2000L).coerceAtMost(12_000L))
                        continue
                    }

                    reconnectAttempts = 0
                    if (playlistText.contains("#EXT-X-STREAM-INF")) {
                        val variant = resolveBestVariantPlaylist(activePlaylistUrl, playlistText)
                        if (variant != null) {
                            activePlaylistUrl = variant
                            continue
                        }
                    }

                    _state.value = _state.value.copy(
                        monitorState = LiveMonitorState.MONITORING,
                        errorNote = null
                    )

                    val (mediaSeq, entries) = parseMediaPlaylist(activePlaylistUrl, playlistText)
                    if (entries.isEmpty()) {
                        _state.value = _state.value.copy(
                            monitorState = LiveMonitorState.UNSUPPORTED,
                            aiStatusText = "Stream ended or playlist contains no accessible segments."
                        )
                        break
                    }

                    var newWork = false
                    entries.forEachIndexed { idx, (segUrl, segDurSec) ->
                        if (!isActive) return@forEachIndexed
                        val seqNum = mediaSeq + idx
                        if (seqNum <= lastSequence) return@forEachIndexed
                        lastSequence = seqNum
                        newWork = true

                        val segFile = File(bufferDir, "seg_${seqNum}.ts")
                        if (!downloadBinary(segUrl, segFile)) return@forEachIndexed

                        val segDurMs = (segDurSec * 1000.0).toLong().coerceAtLeast(1_000L)
                        streamClockMs += segDurMs

                        // Analyze newly arrived live segment
                        val telemetry = analyzeLiveSegment(
                            segFile = segFile,
                            whisperLoaded = whisperLoaded,
                            language = language
                        )

                        val buffered = BufferedSegment(
                            sequenceNumber = seqNum,
                            file = segFile,
                            durationMs = segDurMs,
                            capturedAtMs = streamClockMs,
                            transcript = telemetry.transcript,
                            rmsEnergy = telemetry.rmsEnergy,
                            sceneDelta = telemetry.sceneDelta,
                            eventLabel = telemetry.eventLabel
                        )
                        appendToRollingBuffer(buffered)

                        if (telemetry.transcript.isNotBlank()) {
                            val updatedTranscript = (_state.value.rollingTranscript + telemetry.transcript).takeLast(16)
                            _state.value = _state.value.copy(rollingTranscript = updatedTranscript)
                        }

                        evaluateBufferedMoment(
                            clippingMode = clippingMode,
                            weights = weights,
                            streamClockMs = streamClockMs
                        )
                    }

                    if (playlistText.contains("#EXT-X-ENDLIST")) {
                        _state.value = _state.value.copy(
                            monitorState = LiveMonitorState.DISCONNECTED,
                            aiStatusText = "Live stream ended."
                        )
                        break
                    }

                    delay(if (newWork) 1_000L else 2_500L)
                }
            } finally {
                if (whisperLoaded) WhisperNativeBridge.unload()
                StudioBackgroundService.stop(context)
            }
        }
    }

    fun stopMonitoring() {
        monitorJob?.cancel()
        monitorJob = null
        WhisperNativeBridge.cancel()
        if (_state.value.monitorState != LiveMonitorState.IDLE) {
            _state.value = _state.value.copy(
                monitorState = LiveMonitorState.DISCONNECTED,
                aiStatusText = "Monitoring stopped."
            )
        }
        StudioBackgroundService.stop(context)
    }

    /**
     * Manual Mode or Assisted approval: stitches the current rolling buffer into a saved clip
     * in Room + My Projects / Highlights without discarding context.
     */
    fun captureCurrentBufferNow(
        scope: CoroutineScope,
        clippingMode: ClippingMode,
        existingEventId: String? = null,
        titleOverride: String? = null
    ) {
        scope.launch(Dispatchers.IO) {
            val snapshot = synchronized(bufferLock) { ringBuffer.toList() }
            if (snapshot.isEmpty()) {
                _state.value = _state.value.copy(errorNote = "Rolling buffer is empty; wait for live segments first.")
                return@launch
            }

            val savedProject = persistBufferedClipAsProject(
                segments = snapshot,
                clippingMode = clippingMode,
                title = titleOverride ?: "${_state.value.streamTitle} Live Clip",
                score = _state.value.events.firstOrNull { it.id == existingEventId }?.score ?: 80,
                category = _state.value.events.firstOrNull { it.id == existingEventId }?.category
                    ?: HighlightCategory.REACTION,
                reason = _state.value.events.firstOrNull { it.id == existingEventId }?.reason
                    ?: "Captured from live rolling buffer (${_state.value.bufferSeconds}s)."
            )

            if (savedProject != null) {
                if (existingEventId != null) {
                    _state.value = _state.value.copy(
                        events = _state.value.events.map { ev ->
                            if (ev.id == existingEventId) {
                                ev.copy(
                                    awaitingApproval = false,
                                    isSaved = true,
                                    savedProjectId = savedProject.id,
                                    savedClipPath = savedProject.sourceUri
                                )
                            } else ev
                        }
                    )
                } else {
                    val manualEvent = LiveDetectedEvent(
                        id = UUID.randomUUID().toString(),
                        streamTimestampMs = snapshot.last().capturedAtMs,
                        category = HighlightCategory.REACTION,
                        score = 85,
                        title = savedProject.title,
                        reason = "Manually captured from ${_state.value.bufferSeconds}s rolling buffer.",
                        transcript = snapshot.joinToString(" ") { it.transcript }.trim(),
                        awaitingApproval = false,
                        isSaved = true,
                        savedProjectId = savedProject.id,
                        savedClipPath = savedProject.sourceUri
                    )
                    _state.value = _state.value.copy(events = listOf(manualEvent) + _state.value.events)
                }
            }
        }
    }

    fun dismissEvent(eventId: String) {
        _state.value = _state.value.copy(
            events = _state.value.events.filterNot { it.id == eventId }
        )
    }

    private suspend fun evaluateBufferedMoment(
        clippingMode: ClippingMode,
        weights: HighlightWeights,
        streamClockMs: Long
    ) {
        val snapshot = synchronized(bufferLock) { ringBuffer.toList() }
        if (snapshot.size < 2) return

        val recent = snapshot.takeLast(4)
        val combinedText = recent.joinToString(" ") { it.transcript }.trim()
        val avgRms = recent.map { it.rmsEnergy }.average()
        val maxScene = recent.maxOf { it.sceneDelta }

        val audioScore = (avgRms * 300.0).coerceIn(15.0, 95.0)
        val visualScore = (25.0 + maxScene * 120.0).coerceIn(15.0, 95.0)
        val semanticScore = scoreLiveText(combinedText, clippingMode)
        val emotionScore = (audioScore * 0.65 + (if (recent.any { it.eventLabel != null }) 28.0 else 10.0)).coerceIn(0.0, 100.0)

        val totalScore = weights.computeScore(
            semantic = semanticScore,
            emotion = emotionScore,
            audio = audioScore,
            visual = visualScore,
            standalone = if (combinedText.length > 35) 75.0 else 50.0,
            hook = if (combinedText.contains("?") || combinedText.contains("!")) 80.0 else 55.0,
            scene = 70.0
        ).roundToInt().coerceIn(0, 100)

        _state.value = _state.value.copy(
            aiStatusText = "Monitoring (${snapshot.sumOf { it.durationMs } / 1000}s buffered) • Live score $totalScore/100"
        )

        val threshold = _state.value.minScoreThreshold
        if (totalScore < threshold) return
        if (streamClockMs - lastTriggeredEventMs < 15_000L) return // Duplicate suppression
        lastTriggeredEventMs = streamClockMs

        val category = when {
            clippingMode == ClippingMode.GAMING && visualScore >= 65.0 -> HighlightCategory.GAMING_CLUTCH
            recent.any { it.eventLabel == "Laughter" } -> HighlightCategory.FUNNY_MOMENT
            audioScore >= 70.0 -> HighlightCategory.REACTION
            else -> HighlightCategory.UNEXPECTED_STATEMENT
        }

        val reason = buildString {
            append("${clippingMode.displayName} live spike ($totalScore/100)")
            recent.firstNotNullOfOrNull { it.eventLabel }?.let { append(" • $it") }
            if (audioScore >= 65.0) append(" • High audio energy")
            if (maxScene >= 0.35) append(" • Visual transition")
        }

        when (_state.value.controlMode) {
            LiveClippingControlMode.MANUAL -> Unit
            LiveClippingControlMode.ASSISTED -> {
                val ev = LiveDetectedEvent(
                    id = UUID.randomUUID().toString(),
                    streamTimestampMs = streamClockMs,
                    category = category,
                    score = totalScore,
                    title = "${category.displayName} ($totalScore/100)",
                    reason = reason,
                    transcript = combinedText.ifBlank { "[Live audio/visual event]" },
                    awaitingApproval = true,
                    isSaved = false
                )
                _state.value = _state.value.copy(events = listOf(ev) + _state.value.events)
                StudioBackgroundService.updateProgress(context, "Live Highlight Detected ($totalScore/100)", reason, -1)
            }
            LiveClippingControlMode.AUTOMATIC -> {
                // Capture preceding rolling context + brief wait for reaction tail
                delay(4_000L)
                val fullSnapshot = synchronized(bufferLock) { ringBuffer.toList() }
                val project = persistBufferedClipAsProject(
                    segments = fullSnapshot,
                    clippingMode = clippingMode,
                    title = "${_state.value.streamTitle} • ${category.displayName}",
                    score = totalScore,
                    category = category,
                    reason = reason
                )
                val ev = LiveDetectedEvent(
                    id = UUID.randomUUID().toString(),
                    streamTimestampMs = streamClockMs,
                    category = category,
                    score = totalScore,
                    title = project?.title ?: category.displayName,
                    reason = reason,
                    transcript = fullSnapshot.joinToString(" ") { it.transcript }.trim(),
                    awaitingApproval = false,
                    isSaved = project != null,
                    savedProjectId = project?.id,
                    savedClipPath = project?.sourceUri
                )
                _state.value = _state.value.copy(events = listOf(ev) + _state.value.events)
                StudioBackgroundService.updateProgress(context, "Auto-Saved Live Clip ($totalScore/100)", ev.title, -1)
            }
        }
    }

    private suspend fun persistBufferedClipAsProject(
        segments: List<BufferedSegment>,
        clippingMode: ClippingMode,
        title: String,
        score: Int,
        category: HighlightCategory,
        reason: String
    ): VideoProject? {
        val outDir = File(context.filesDir, "live_clips").apply { mkdirs() }
        val outFile = File(outDir, "live_${System.currentTimeMillis()}.ts")
        FileOutputStream(outFile).use { fos ->
            segments.forEach { seg ->
                if (seg.file.exists()) {
                    seg.file.inputStream().use { it.copyTo(fos) }
                }
            }
        }

        val retriever = MediaMetadataRetriever()
        var durMs = segments.sumOf { it.durationMs }
        var w = 1280
        var h = 720
        var hasAudio = true
        try {
            retriever.setDataSource(outFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                if (it > 0L) durMs = it
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?.let {
                if (it > 0) w = it
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?.let {
                if (it > 0) h = it
            }
            hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                ?.equals("yes", true) ?: true
        } catch (_: Throwable) {
            // Keep metadata derived from segments
        } finally {
            runCatching { retriever.release() }
        }

        val now = System.currentTimeMillis()
        val uri = Uri.fromFile(outFile).toString()
        val project = VideoProject(
            title = title.take(75),
            sourceUri = uri,
            mimeType = "video/mp2t",
            fileSizeBytes = outFile.length(),
            durationMs = durMs,
            width = w,
            height = h,
            rotationDegrees = 0,
            fps = 30f,
            bitrateBps = null,
            hasAudio = hasAudio,
            thumbnailPath = null,
            createdAtEpochMs = now,
            lastOpenedAtEpochMs = now,
            clippingMode = clippingMode,
            processingMode = ProcessingMode.BALANCED,
            status = AnalysisStatus.IMPORTED
        )

        val projectId = projectDao.insert(ProjectEntity.fromDomain(project))
        var cursorMs = 0L
        val transcriptList = segments.mapIndexedNotNull { idx, seg ->
            val segStart = cursorMs
            cursorMs += seg.durationMs
            if (seg.transcript.isBlank()) null
            else TranscriptSegment(
                projectId = projectId,
                segmentIndex = idx,
                startMs = segStart,
                endMs = cursorMs,
                text = seg.transcript
            )
        }
        if (transcriptList.isNotEmpty()) {
            transcriptDao.insertAll(transcriptList.map { TranscriptSegmentEntity.fromDomain(it) })
        }

        val fullText = transcriptList.joinToString(" ") { it.text }.trim()
        val hooks = hookTitleGenerator.generate(fullText, category, clippingMode, useLoadedVlm = false)
        val clip = HighlightClip(
            projectId = projectId,
            startMs = 0L,
            endMs = durMs.coerceAtLeast(1_000L),
            score = score,
            category = category,
            reason = reason,
            transcriptExcerpt = fullText.ifBlank { "[Captured live moment]" },
            breakdown = FactorBreakdown(score.toDouble(), score.toDouble(), score.toDouble(), score.toDouble(), 75.0, 75.0, 75.0),
            hooks = hooks
        )
        highlightDao.insertAll(listOf(HighlightClipEntity.fromDomain(clip)))
        return project.copy(id = projectId)
    }

    private fun appendToRollingBuffer(segment: BufferedSegment) {
        synchronized(bufferLock) {
            ringBuffer.addLast(segment)
            val maxDurMs = _state.value.bufferSeconds * 1000L
            val maxBytes = _state.value.storageLimitMb.toLong() * 1024L * 1024L

            while (ringBuffer.sumOf { it.durationMs } > maxDurMs && ringBuffer.size > 1) {
                val removed = ringBuffer.removeFirst()
                removed.file.delete()
            }
            while (ringBuffer.sumOf { it.file.length() } > maxBytes && ringBuffer.size > 1) {
                val removed = ringBuffer.removeFirst()
                removed.file.delete()
            }

            val totalMb = ringBuffer.sumOf { it.file.length() } / (1024.0 * 1024.0)
            val totalSec = (ringBuffer.sumOf { it.durationMs } / 1000L).toInt()
            _state.value = _state.value.copy(
                currentBufferSizeMb = totalMb,
                currentBufferedSeconds = totalSec
            )
        }
    }

    private suspend fun analyzeLiveSegment(
        segFile: File,
        whisperLoaded: Boolean,
        language: TranscriptLanguage
    ): LiveSegmentTelemetry {
        var rms = 0.05
        var transcript = ""
        var sceneDelta = 0.1

        val audioRes = audioExtractor.extract16kMonoPcm(Uri.fromFile(segFile))
        audioRes.onSuccess { extracted ->
            try {
                rms = extracted.acousticWindows.maxOfOrNull { it.rmsEnergy } ?: 0.05
                if (whisperLoaded && extracted.totalSamples16k > 1600L) {
                    val pcm = audioExtractor.readFloatWindow(
                        extracted.pcmFile,
                        0L,
                        extracted.totalSamples16k.toInt().coerceAtMost(480_000)
                    )
                    val segs = WhisperNativeBridge.transcribe(
                        pcm = pcm,
                        language = language.whisperCode,
                        initialPrompt = language.initialPrompt,
                        threads = 2,
                        listener = null
                    )
                    transcript = segs.joinToString(" ") { it.text.trim() }.trim()
                }
            } finally {
                extracted.pcmFile.delete()
            }
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(segFile.absolutePath)
            val f1 = retriever.getFrameAtTime(200_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            val f2 = retriever.getFrameAtTime(2_500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (f1 != null && f2 != null) {
                sceneDelta = onnxRunner.computeMeanLumaDifference(f1, f2)
            }
            f1?.recycle()
            f2?.recycle()
        } catch (_: Throwable) {
            // Ignore transient segment frame probe failures
        } finally {
            runCatching { retriever.release() }
        }

        val label = when {
            rms > 0.24 -> "Loud Reaction"
            abs(sceneDelta) > 0.35 -> "Scene Burst"
            else -> null
        }

        return LiveSegmentTelemetry(transcript, rms, sceneDelta, label)
    }

    private fun scoreLiveText(text: String, mode: ClippingMode): Double {
        if (text.isBlank()) return if (mode == ClippingMode.GAMING) 55.0 else 40.0
        val lower = text.lowercase()
        val cues = listOf("what", "clutch", "no way", "insane", "win", "funny", "omg", "wait", "actually", "secret", "kya", "bhai", "sach")
        val hits = cues.count { lower.contains(it) }
        return (48.0 + hits * 11.0).coerceIn(0.0, 100.0)
    }

    private fun fetchText(url: String): String? = runCatching {
        httpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }.getOrNull()

    private fun downloadBinary(url: String, target: File): Boolean = runCatching {
        httpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) return false
            val body = resp.body ?: return false
            FileOutputStream(target).use { out ->
                body.byteStream().use { input -> input.copyTo(out) }
            }
            true
        }
    }.getOrDefault(false)

    private fun resolveBestVariantPlaylist(baseUrl: String, masterPlaylist: String): String? {
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        val lines = masterPlaylist.lines().map { it.trim() }
        for (i in lines.indices) {
            if (lines[i].startsWith("#EXT-X-STREAM-INF") && i + 1 < lines.size) {
                val rel = lines[i + 1]
                if (!rel.startsWith("#") && rel.isNotEmpty()) {
                    return base.resolve(rel)?.toString()
                }
            }
        }
        return null
    }

    private fun parseMediaPlaylist(baseUrl: String, playlist: String): Pair<Long, List<Pair<String, Double>>> {
        val base = baseUrl.toHttpUrlOrNull() ?: return 0L to emptyList()
        var mediaSeq = 0L
        var pendingDur = 4.0
        val segments = mutableListOf<Pair<String, Double>>()

        playlist.lines().map { it.trim() }.forEach { line ->
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSeq = line.substringAfter(":").toLongOrNull() ?: 0L
                }
                line.startsWith("#EXTINF:") -> {
                    pendingDur = line.substringAfter(":").substringBefore(",").toDoubleOrNull() ?: 4.0
                }
                line.isNotEmpty() && !line.startsWith("#") -> {
                    base.resolve(line)?.toString()?.let { resolved ->
                        segments.add(resolved to pendingDur)
                    }
                }
            }
        }
        return mediaSeq to segments
    }

    private data class LiveSegmentTelemetry(
        val transcript: String,
        val rmsEnergy: Double,
        val sceneDelta: Double,
        val eventLabel: String?
    )
}
