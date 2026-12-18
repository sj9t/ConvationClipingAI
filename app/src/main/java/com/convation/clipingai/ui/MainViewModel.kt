package com.convation.clipingai.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.convation.clipingai.data.ai.AnalysisProgressState
import com.convation.clipingai.data.ai.AudioExtractor
import com.convation.clipingai.data.ai.ExportOutcome
import com.convation.clipingai.data.ai.FastStreamCopier
import com.convation.clipingai.data.ai.FrameVisualTelemetry
import com.convation.clipingai.data.ai.HighlightDetectionEngine
import com.convation.clipingai.data.ai.HookTitleGenerator
import com.convation.clipingai.data.ai.MediaPipeGenAiEngine
import com.convation.clipingai.data.ai.ModelCompatibilityResult
import com.convation.clipingai.data.ai.ModelDownloadProgress
import com.convation.clipingai.data.ai.ModelManagerRepository
import com.convation.clipingai.data.ai.OnnxModelRunner
import com.convation.clipingai.data.ai.PythonMediaBridge
import com.convation.clipingai.data.ai.SequentialAnalysisOrchestrator
import com.convation.clipingai.data.ai.SherpaOnnxEngine
import com.convation.clipingai.data.ai.VlmNativeBridge
import com.convation.clipingai.data.ai.VideoExportEngine
import com.convation.clipingai.data.local.AppDatabase
import com.convation.clipingai.data.local.InstalledModelEntity
import com.convation.clipingai.data.local.SettingsRepository
import com.convation.clipingai.data.local.StudioSettings
import com.convation.clipingai.data.media.DeviceCapabilityInspector
import com.convation.clipingai.data.media.VideoImportService
import com.convation.clipingai.data.repository.ProjectRepository
import com.convation.clipingai.data.youtube.LiveDashboardState
import com.convation.clipingai.data.youtube.YouTubeLiveEngine
import com.convation.clipingai.data.youtube.YouTubeMetadataService
import com.convation.clipingai.data.youtube.YouTubeUploadService
import com.convation.clipingai.domain.model.AiModelSpec
import com.convation.clipingai.domain.model.CaptionStyleConfig
import com.convation.clipingai.domain.model.CaptionTemplate
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.DeviceCapabilities
import com.convation.clipingai.domain.model.DurationPreset
import com.convation.clipingai.domain.model.EditorClipItem
import com.convation.clipingai.domain.model.ExportConfig
import com.convation.clipingai.domain.model.ExportResolution
import com.convation.clipingai.domain.model.HighlightClip
import com.convation.clipingai.domain.model.HighlightWeights
import com.convation.clipingai.domain.model.LiveClippingControlMode
import com.convation.clipingai.domain.model.LiveDetectedEvent
import com.convation.clipingai.domain.model.ModelRole
import com.convation.clipingai.domain.model.ProcessingMode
import com.convation.clipingai.domain.model.StageBenchmarkMetrics
import com.convation.clipingai.domain.model.TextOverlayConfig
import com.convation.clipingai.domain.model.TranscriptLanguage
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.model.VideoProject
import com.convation.clipingai.domain.model.YouTubeLiveStatus
import com.convation.clipingai.domain.model.YouTubeShortsPreset
import com.convation.clipingai.domain.model.YouTubeVideoMetadata
import com.convation.clipingai.domain.model.YouTubeVideoSummary
import com.convation.clipingai.domain.util.ModelSelectionAdvisor
import com.convation.clipingai.domain.util.RecommendedModelPlan
import com.convation.clipingai.domain.util.SubtitleFormatter
import com.convation.clipingai.domain.util.YouTubeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

data class StudioUiState(
    val projects: List<VideoProject> = emptyList(),
    val selectedProjectId: Long? = null,
    val settings: StudioSettings = StudioSettings(),
    val deviceCapabilities: DeviceCapabilities? = null,
    val transcriptSegments: List<TranscriptSegment> = emptyList(),
    val highlights: List<HighlightClip> = emptyList(),
    val installedModels: Map<String, InstalledModelEntity> = emptyMap(),
    val downloadProgress: ModelDownloadProgress? = null,
    val compatibilityResults: Map<String, ModelCompatibilityResult> = emptyMap(),
    val analysisProgress: AnalysisProgressState = AnalysisProgressState(),
    val transcriptLanguage: TranscriptLanguage = TranscriptLanguage.HINGLISH,
    val durationPreset: DurationPreset = DurationPreset.AI_RECOMMENDED,
    val customDurationSec: Int = 35,
    val editorClips: List<EditorClipItem> = emptyList(),
    val captionStyle: CaptionStyleConfig = CaptionStyleConfig(),
    val textOverlays: List<TextOverlayConfig> = emptyList(),
    val exportConfig: ExportConfig = ExportConfig(),
    val isExporting: Boolean = false,
    val exportProgressPercent: Int = 0,
    val lastExportOutcome: ExportOutcome? = null,
    val youtubeMetadata: YouTubeVideoMetadata? = null,
    val isFetchingYoutube: Boolean = false,
    val youtubeSummary: YouTubeVideoSummary? = null,
    val liveDashboard: LiveDashboardState = LiveDashboardState(),
    val isUploadingYoutube: Boolean = false,
    val stageBenchmarks: StageBenchmarkMetrics? = null,
    val recommendedModelPlan: RecommendedModelPlan? = null,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val selectedProject: VideoProject?
        get() = projects.firstOrNull { it.id == selectedProjectId } ?: projects.firstOrNull()
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val videoImportService = VideoImportService(application)
    private val projectRepository = ProjectRepository(database.projectDao(), videoImportService)
    private val settingsRepository = SettingsRepository(application)
    private val capabilityInspector = DeviceCapabilityInspector(application)
    private val modelManager = ModelManagerRepository(application, database.modelInstallDao())
    private val audioExtractor = AudioExtractor(application)
    private val onnxRunner = OnnxModelRunner()
    private val hookGenerator = HookTitleGenerator()
    private val highlightEngine = HighlightDetectionEngine(hookGenerator)
    private val fastStreamCopier = FastStreamCopier(application)
    private val sherpaOnnxEngine = SherpaOnnxEngine()
    private val mediaPipeGenAiEngine = MediaPipeGenAiEngine(application)
    private val pythonMediaBridge = PythonMediaBridge()
    private val orchestrator = SequentialAnalysisOrchestrator(
        context = application,
        audioExtractor = audioExtractor,
        onnxRunner = onnxRunner,
        highlightEngine = highlightEngine,
        hookTitleGenerator = hookGenerator,
        fastStreamCopier = fastStreamCopier,
        sherpaOnnxEngine = sherpaOnnxEngine,
        mediaPipeGenAiEngine = mediaPipeGenAiEngine,
        modelManager = modelManager,
        transcriptDao = database.transcriptDao(),
        highlightDao = database.highlightDao()
    )
    private val exportEngine = VideoExportEngine(application)
    private val youtubeMetadataService = YouTubeMetadataService()
    private val youtubeUploadService = YouTubeUploadService(application)
    private val youtubeLiveEngine = YouTubeLiveEngine(
        context = application,
        audioExtractor = audioExtractor,
        onnxRunner = onnxRunner,
        hookTitleGenerator = hookGenerator,
        modelManager = modelManager,
        projectDao = database.projectDao(),
        transcriptDao = database.transcriptDao(),
        highlightDao = database.highlightDao()
    )
    private val json = Json { ignoreUnknownKeys = true }

    private val selectedProjectId = MutableStateFlow<Long?>(null)
    private val deviceCapabilities = MutableStateFlow<DeviceCapabilities?>(null)
    private val isImporting = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val analysisProgress = MutableStateFlow(AnalysisProgressState())
    private val compatibilityResults = MutableStateFlow<Map<String, ModelCompatibilityResult>>(emptyMap())
    private val transcriptLanguage = MutableStateFlow(TranscriptLanguage.HINGLISH)
    private val durationPreset = MutableStateFlow(DurationPreset.AI_RECOMMENDED)
    private val customDurationSec = MutableStateFlow(35)
    private val editorClips = MutableStateFlow<List<EditorClipItem>>(emptyList())
    private val captionStyle = MutableStateFlow(CaptionStyleConfig())
    private val textOverlays = MutableStateFlow<List<TextOverlayConfig>>(emptyList())
    private val exportConfig = MutableStateFlow(ExportConfig())
    private val isExporting = MutableStateFlow(false)
    private val exportProgressPercent = MutableStateFlow(0)
    private val lastExportOutcome = MutableStateFlow<ExportOutcome?>(null)
    private val youtubeMetadata = MutableStateFlow<YouTubeVideoMetadata?>(null)
    private val isFetchingYoutube = MutableStateFlow(false)
    private val isUploadingYoutube = MutableStateFlow(false)
    private val visualTelemetryCache = mutableMapOf<Long, List<FrameVisualTelemetry>>()

    private var analysisJob: Job? = null
    private var exportJob: Job? = null

    private val activeProjectFlow = combine(
        projectRepository.observeAllProjects(),
        selectedProjectId
    ) { projects, selId ->
        projects.firstOrNull { it.id == selId } ?: projects.firstOrNull()
    }

    private val activeTranscriptsFlow = activeProjectFlow.flatMapLatest { proj ->
        if (proj == null) flowOf(emptyList())
        else database.transcriptDao().observeForProject(proj.id).map { list -> list.map { it.toDomain() } }
    }

    private val activeHighlightsFlow = activeProjectFlow.flatMapLatest { proj ->
        if (proj == null) flowOf(emptyList())
        else database.highlightDao().observeForProject(proj.id).map { list -> list.map { it.toDomain() } }
    }

    private val installedModelsFlow = modelManager.observeInstalledModels().map { list ->
        list.associateBy { it.modelId }
    }

    private val coreDataFlow = combine(
        projectRepository.observeAllProjects(),
        selectedProjectId,
        settingsRepository.settingsFlow,
        activeTranscriptsFlow,
        activeHighlightsFlow
    ) { projects, selId, settings, transcripts, highlights ->
        CoreData(projects, selId, settings, transcripts, highlights)
    }

    private val modelFlow = combine(
        installedModelsFlow,
        modelManager.downloadProgress,
        compatibilityResults,
        deviceCapabilities
    ) { installed, dlProgress, compat, caps ->
        ModelStateBundle(installed, dlProgress, compat, caps)
    }

    private val editorStateFlow = combine(
        editorClips,
        captionStyle,
        textOverlays,
        exportConfig,
        combine(isExporting, exportProgressPercent, lastExportOutcome) { exp, pct, out ->
            Triple(exp, pct, out)
        }
    ) { clips, capStyle, overlays, expCfg, expTriple ->
        EditorBundle(clips, capStyle, overlays, expCfg, expTriple.first, expTriple.second, expTriple.third)
    }

    private val youtubeFlow = combine(
        youtubeMetadata,
        isFetchingYoutube,
        youtubeLiveEngine.state,
        isUploadingYoutube
    ) { meta, fetching, live, uploading ->
        YouTubeBundle(meta, fetching, live, uploading)
    }

    private val controlsFlow = combine(
        analysisProgress,
        transcriptLanguage,
        durationPreset,
        customDurationSec,
        combine(isImporting, statusMessage, errorMessage) { imp, st, err -> Triple(imp, st, err) }
    ) { aProg, lang, dPreset, cSec, msgTriple ->
        ControlBundle(aProg, lang, dPreset, cSec, msgTriple.first, msgTriple.second, msgTriple.third)
    }

    val uiState: StateFlow<StudioUiState> = combine(
        coreDataFlow,
        modelFlow,
        editorStateFlow,
        youtubeFlow,
        controlsFlow
    ) { core, models, editor, yt, controls ->
        val ytSummary = YouTubeUtils.buildVideoAnalysisSummary(
            segments = core.transcripts,
            highlights = core.highlights,
            chapters = yt.metadata?.chapters.orEmpty()
        )
        StudioUiState(
            projects = core.projects,
            selectedProjectId = core.selectedProjectId,
            settings = core.settings,
            deviceCapabilities = models.capabilities,
            transcriptSegments = core.transcripts,
            highlights = core.highlights,
            installedModels = models.installed,
            downloadProgress = models.downloadProgress,
            compatibilityResults = models.compatibility,
            analysisProgress = controls.analysisProgress,
            transcriptLanguage = controls.transcriptLanguage,
            durationPreset = controls.durationPreset,
            customDurationSec = controls.customDurationSec,
            editorClips = editor.clips,
            captionStyle = editor.captionStyle,
            textOverlays = editor.textOverlays,
            exportConfig = editor.exportConfig,
            isExporting = editor.isExporting,
            exportProgressPercent = editor.exportProgressPercent,
            lastExportOutcome = editor.lastExportOutcome,
            youtubeMetadata = yt.metadata,
            isFetchingYoutube = yt.isFetching,
            youtubeSummary = ytSummary,
            liveDashboard = yt.liveDashboard,
            isUploadingYoutube = yt.isUploading,
            stageBenchmarks = controls.analysisProgress.benchmarks,
            recommendedModelPlan = ModelSelectionAdvisor.selectOptimalPlan(
                capabilities = models.capabilities,
                condition = capabilityInspector.inspectRuntimeCondition(),
                requestedMode = core.settings.defaultProcessingMode
            ),
            isImporting = controls.isImporting,
            statusMessage = controls.statusMessage,
            errorMessage = controls.errorMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StudioUiState()
    )

    init {
        refreshDeviceCapabilities()
    }

    fun refreshDeviceCapabilities() {
        viewModelScope.launch {
            deviceCapabilities.value = capabilityInspector.inspect()
        }
    }

    fun importVideo(uri: Uri, onImported: (VideoProject) -> Unit = {}) {
        viewModelScope.launch {
            isImporting.value = true
            errorMessage.value = null
            statusMessage.value = null

            val currentSettings = uiState.value.settings
            val result = projectRepository.importOrOpenVideo(
                uri = uri,
                defaultClippingMode = currentSettings.defaultClippingMode,
                defaultProcessingMode = currentSettings.defaultProcessingMode
            )

            isImporting.value = false
            result.onSuccess { project ->
                selectedProjectId.value = project.id
                statusMessage.value = "Loaded \"${project.title}\""
                onImported(project)
            }.onFailure { throwable ->
                errorMessage.value = throwable.message ?: "Unable to import selected video."
            }
        }
    }

    fun fetchYouTubeMetadata(url: String) {
        viewModelScope.launch {
            isFetchingYoutube.value = true
            val res = youtubeMetadataService.fetchMetadata(url, uiState.value.settings.youtubeApiKey)
            isFetchingYoutube.value = false
            res.onSuccess { meta ->
                youtubeMetadata.value = meta
                statusMessage.value = "Loaded YouTube info: ${meta.title}"
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Unable to read YouTube metadata."
            }
        }
    }

    fun attachAuthorizedYouTubeStream(streamUrl: String) {
        val trimmed = streamUrl.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            errorMessage.value = "Enter a valid direct http(s) authorized .mp4 or .m3u8 stream URL."
            return
        }
        importVideo(Uri.parse(trimmed)) {
            youtubeMetadata.value = youtubeMetadata.value?.copy(isAuthorizedStreamAvailable = true)
        }
    }

    fun inspectPermittedMediaWithYtDlp(url: String) {
        viewModelScope.launch {
            isFetchingYoutube.value = true
            val res = pythonMediaBridge.inspectMediaMetadata(url.trim())
            isFetchingYoutube.value = false
            res.onSuccess { info ->
                youtubeMetadata.value = YouTubeVideoMetadata(
                    videoId = info.id.ifBlank { url.hashCode().toString() },
                    sourceUrl = url.trim(),
                    title = info.title.ifBlank { "Permitted Media" },
                    channelName = info.channel.ifBlank { "Unknown" },
                    thumbnailUrl = info.thumbnail.ifBlank { null },
                    durationMs = info.durationMs,
                    description = info.description,
                    chapters = pythonMediaBridge.toDomainChapters(info.chapters),
                    liveStatus = if (info.isLive) YouTubeLiveStatus.LIVE else YouTubeLiveStatus.NONE,
                    accessNote = info.restrictedReason.ifBlank {
                        if (info.directUrl.isNotBlank()) {
                            "Permitted non-DRM stream metadata extracted via yt-dlp."
                        } else {
                            "Metadata loaded. Attach an authorized video file or permitted stream URL."
                        }
                    },
                    isAuthorizedStreamAvailable = info.directUrl.isNotBlank() && info.restrictedReason.isBlank(),
                    directStreamUrl = info.directUrl.takeIf { it.isNotBlank() && info.restrictedReason.isBlank() }
                )
                statusMessage.value = "Inspected via yt-dlp: ${info.title}"
            }.onFailure { err ->
                errorMessage.value = err.message ?: "yt-dlp inspection failed."
            }
        }
    }

    fun importPermittedMediaWithYtDlp(url: String) {
        viewModelScope.launch {
            isImporting.value = true
            val outDir = File(getApplication<Application>().filesDir, "permitted_imports")
            val res = pythonMediaBridge.downloadPermittedMedia(url.trim(), outDir)
            isImporting.value = false
            res.onSuccess { dl ->
                val file = File(dl.filePath)
                if (file.exists()) {
                    importVideo(Uri.fromFile(file))
                } else {
                    errorMessage.value = "Downloaded file not found."
                }
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Permitted media import blocked or failed."
            }
        }
    }

    fun applyYouTubeShortsPreset(preset: YouTubeShortsPreset) {
        durationPreset.value = when (preset) {
            YouTubeShortsPreset.S15 -> DurationPreset.S15
            YouTubeShortsPreset.S30 -> DurationPreset.S30
            YouTubeShortsPreset.S60 -> DurationPreset.S60
            YouTubeShortsPreset.S180 -> DurationPreset.CUSTOM
        }
        if (preset == YouTubeShortsPreset.S180) {
            customDurationSec.value = 180
        }
        statusMessage.value = "Applied ${preset.label} preset."
    }

    fun startLiveMonitoring(authorizedStreamUrl: String, clippingMode: ClippingMode) {
        val title = youtubeMetadata.value?.title ?: "YouTube Live Stream"
        youtubeLiveEngine.startMonitoring(
            scope = viewModelScope,
            authorizedStreamUrl = authorizedStreamUrl,
            streamTitle = title,
            clippingMode = clippingMode,
            language = transcriptLanguage.value,
            weights = uiState.value.settings.highlightWeights
        )
    }

    fun stopLiveMonitoring() {
        youtubeLiveEngine.stopMonitoring()
    }

    fun updateLiveSettings(
        bufferSeconds: Int = uiState.value.liveDashboard.bufferSeconds,
        controlMode: LiveClippingControlMode = uiState.value.liveDashboard.controlMode,
        minScoreThreshold: Int = uiState.value.liveDashboard.minScoreThreshold,
        storageLimitMb: Int = uiState.value.liveDashboard.storageLimitMb
    ) {
        youtubeLiveEngine.updateSettings(bufferSeconds, controlMode, minScoreThreshold, storageLimitMb)
    }

    fun captureLiveBufferManual(clippingMode: ClippingMode) {
        youtubeLiveEngine.captureCurrentBufferNow(viewModelScope, clippingMode)
        statusMessage.value = "Captured current rolling buffer to My Projects."
    }

    fun approveLiveEvent(event: LiveDetectedEvent, clippingMode: ClippingMode) {
        youtubeLiveEngine.captureCurrentBufferNow(
            scope = viewModelScope,
            clippingMode = clippingMode,
            existingEventId = event.id,
            titleOverride = event.title
        )
        statusMessage.value = "Saved live highlight \"${event.title}\"."
    }

    fun dismissLiveEvent(eventId: String) {
        youtubeLiveEngine.dismissEvent(eventId)
    }

    fun openProjectById(projectId: Long) {
        val found = uiState.value.projects.firstOrNull { it.id == projectId } ?: return
        openProject(found)
    }

    fun openProject(project: VideoProject) {
        selectedProjectId.value = project.id
        viewModelScope.launch {
            projectRepository.markOpened(project.id)
            projectRepository.verifySourceAccess(project)
        }
    }

    fun updateProjectClippingMode(projectId: Long, mode: ClippingMode) {
        viewModelScope.launch { projectRepository.updateClippingMode(projectId, mode) }
    }

    fun updateProjectProcessingMode(projectId: Long, mode: ProcessingMode) {
        viewModelScope.launch { projectRepository.updateProcessingMode(projectId, mode) }
    }

    fun setTranscriptLanguage(lang: TranscriptLanguage) {
        transcriptLanguage.value = lang
    }

    fun setDurationPreset(preset: DurationPreset) {
        durationPreset.value = preset
    }

    fun setCustomDurationSec(sec: Int) {
        customDurationSec.value = sec.coerceIn(10, 180)
    }

    fun startAiAnalysis(onComplete: () -> Unit = {}) {
        val project = uiState.value.selectedProject ?: run {
            errorMessage.value = "Import or select a video first."
            return
        }
        if (analysisJob?.isActive == true) return

        analysisJob = viewModelScope.launch {
            val result = orchestrator.analyzeProject(
                project = project,
                language = transcriptLanguage.value,
                durationPreset = durationPreset.value,
                customDurationSec = customDurationSec.value,
                weights = uiState.value.settings.highlightWeights,
                onProgress = { analysisProgress.value = it }
            )
            result.onSuccess { summary ->
                visualTelemetryCache[project.id] = summary.visualTelemetry
                val note = buildString {
                    append("Found ${summary.highlightsCount} highlights")
                    if (!summary.usedWhisper) {
                        append(" (Whisper model not installed — install in AI Models for speech transcription)")
                    }
                }
                statusMessage.value = note
                onComplete()
            }.onFailure { err ->
                errorMessage.value = err.message ?: "AI analysis failed."
            }
        }
    }

    fun cancelAiAnalysis() {
        orchestrator.requestCancel()
        analysisJob?.cancel()
        analysisProgress.value = AnalysisProgressState(isRunning = false)
        statusMessage.value = "Analysis cancelled."
    }

    fun updateTranscriptSegmentText(segmentId: Long, newText: String) {
        viewModelScope.launch {
            database.transcriptDao().updateText(segmentId, newText)
        }
    }

    fun exportSrtFile(project: VideoProject) {
        viewModelScope.launch(Dispatchers.IO) {
            val segments = uiState.value.transcriptSegments
            if (segments.isEmpty()) {
                errorMessage.value = "No transcript segments available to export."
                return@launch
            }
            val srt = SubtitleFormatter.toSrt(segments)
            val dir = File(getApplication<Application>().filesDir, "subtitles").apply { mkdirs() }
            val out = File(dir, "${project.title.replace(Regex("[^A-Za-z0-9_-]"), "_")}.srt")
            out.writeText(srt)
            statusMessage.value = "Saved SRT subtitles: ${out.name}"
        }
    }

    fun toggleHighlightSelected(clip: HighlightClip) {
        viewModelScope.launch {
            database.highlightDao().setSelected(clip.id, !clip.isSelected)
        }
    }

    fun rejectHighlight(clip: HighlightClip) {
        viewModelScope.launch {
            database.highlightDao().setRejected(clip.id, true)
        }
    }

    fun adjustHighlightBounds(clip: HighlightClip, deltaStartMs: Long, deltaEndMs: Long) {
        val projectDuration = uiState.value.selectedProject?.durationMs ?: Long.MAX_VALUE
        val newStart = (clip.startMs + deltaStartMs).coerceIn(0L, (clip.endMs - 3_000L).coerceAtLeast(0L))
        val newEnd = (clip.endMs + deltaEndMs).coerceIn(newStart + 3_000L, projectDuration)
        viewModelScope.launch {
            database.highlightDao().updateBounds(clip.id, newStart, newEnd)
        }
    }

    fun regenerateSingleClip(clip: HighlightClip) {
        val project = uiState.value.selectedProject ?: return
        viewModelScope.launch {
            statusMessage.value = "Refining clip…"
            val res = orchestrator.regenerateSingleClip(
                project = project,
                clip = clip,
                language = transcriptLanguage.value,
                durationPreset = durationPreset.value,
                customDurationSec = customDurationSec.value
            )
            res.onSuccess { updated ->
                statusMessage.value = "Regenerated clip (${updated.qualityNotes})."
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Unable to regenerate clip."
            }
        }
    }

    fun extractClipFastStreamCopy(clip: HighlightClip) {
        val project = uiState.value.selectedProject ?: return
        viewModelScope.launch {
            statusMessage.value = "Fast stream-copying clip…"
            val res = fastStreamCopier.extractStreamCopy(
                sourceUri = Uri.parse(project.sourceUri),
                startMs = clip.startMs,
                endMs = clip.endMs,
                outputBaseName = project.title
            )
            res.onSuccess { out ->
                database.highlightDao().updateExportedPath(clip.id, out.outputFile.absolutePath)
                statusMessage.value = "Fast-cut MP4 ready (${out.outputFile.name}, sync drift ${out.audioSyncDriftMs}ms)."
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Stream copy failed (use Editor for re-encoding)."
            }
        }
    }

    fun regenerateHooksForClip(clip: HighlightClip) {
        val project = uiState.value.selectedProject ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val vlmModel = modelManager.findActiveModelPath(ModelRole.VISION_LANGUAGE)
            var loaded = false
            if (vlmModel != null) {
                VlmNativeBridge.init(getApplication<Application>().applicationInfo.nativeLibraryDir)
                loaded = VlmNativeBridge.loadModel(vlmModel.primaryPath, vlmModel.auxiliaryPath, 1536, 4)
            }
            val hooks = try {
                hookGenerator.generate(
                    transcript = clip.transcriptExcerpt,
                    category = clip.category,
                    clippingMode = project.clippingMode,
                    useLoadedVlm = loaded
                )
            } finally {
                if (loaded) VlmNativeBridge.unload()
            }
            database.highlightDao().updateHooks(clip.id, json.encodeToString(hooks))
            statusMessage.value = "Updated hooks & titles."
        }
    }

    fun sendSelectedHighlightsToEditor(onNavigateToEditor: () -> Unit) {
        val project = uiState.value.selectedProject ?: return
        val selected = uiState.value.highlights.filter { it.isSelected && !it.isRejected }
        val clipsToLoad = if (selected.isNotEmpty()) {
            selected.map { h ->
                EditorClipItem(
                    id = UUID.randomUUID().toString(),
                    sourceUri = project.sourceUri,
                    title = h.hooks.videoTitles.firstOrNull() ?: h.category.displayName,
                    startMs = h.startMs,
                    endMs = h.endMs
                )
            }
        } else {
            listOf(
                EditorClipItem(
                    id = UUID.randomUUID().toString(),
                    sourceUri = project.sourceUri,
                    title = project.title,
                    startMs = 0L,
                    endMs = project.durationMs.coerceAtMost(60_000L).coerceAtLeast(1_000L)
                )
            )
        }
        editorClips.value = clipsToLoad
        onNavigateToEditor()
    }

    fun loadSingleClipIntoEditor(clip: HighlightClip, onNavigateToEditor: () -> Unit) {
        val project = uiState.value.selectedProject ?: return
        editorClips.value = listOf(
            EditorClipItem(
                id = UUID.randomUUID().toString(),
                sourceUri = project.sourceUri,
                title = clip.hooks.videoTitles.firstOrNull() ?: clip.category.displayName,
                startMs = clip.startMs,
                endMs = clip.endMs
            )
        )
        onNavigateToEditor()
    }

    fun splitEditorClip(clipId: String) {
        val current = editorClips.value.toMutableList()
        val idx = current.indexOfFirst { it.id == clipId }
        if (idx < 0) return
        val item = current[idx]
        if (item.durationMs < 2_000L) return
        val mid = (item.startMs + item.endMs) / 2L
        current[idx] = item.copy(endMs = mid)
        current.add(idx + 1, item.copy(id = UUID.randomUUID().toString(), title = "${item.title} (Part 2)", startMs = mid))
        editorClips.value = current
    }

    fun trimEditorClip(clipId: String, startDeltaMs: Long, endDeltaMs: Long) {
        val maxDur = uiState.value.selectedProject?.durationMs ?: Long.MAX_VALUE
        editorClips.value = editorClips.value.map { item ->
            if (item.id != clipId) item
            else {
                val s = (item.startMs + startDeltaMs).coerceIn(0L, (item.endMs - 1_000L).coerceAtLeast(0L))
                val e = (item.endMs + endDeltaMs).coerceIn(s + 1_000L, maxDur)
                item.copy(startMs = s, endMs = e)
            }
        }
    }

    fun setEditorClipSpeed(clipId: String, speed: Float) {
        editorClips.value = editorClips.value.map {
            if (it.id == clipId) it.copy(speed = speed.coerceIn(0.5f, 2.0f)) else it
        }
    }

    fun moveEditorClip(clipId: String, direction: Int) {
        val list = editorClips.value.toMutableList()
        val idx = list.indexOfFirst { it.id == clipId }
        val target = idx + direction
        if (idx < 0 || target !in list.indices) return
        val item = list.removeAt(idx)
        list.add(target, item)
        editorClips.value = list
    }

    fun removeEditorClip(clipId: String) {
        editorClips.value = editorClips.value.filterNot { it.id == clipId }
    }

    fun updateCaptionTemplate(template: CaptionTemplate) {
        captionStyle.value = captionStyle.value.copy(
            template = template,
            textColorArgb = template.defaultTextColor,
            highlightColorArgb = template.defaultHighlightColor,
            outlineColorArgb = template.defaultOutlineColor
        )
    }

    fun updateCaptionStyle(transform: (CaptionStyleConfig) -> CaptionStyleConfig) {
        captionStyle.value = transform(captionStyle.value)
    }

    fun addTextOverlay(text: String) {
        if (text.isBlank()) return
        val totalMs = editorClips.value.sumOf { it.durationMs }.coerceAtLeast(5_000L)
        textOverlays.value = textOverlays.value + TextOverlayConfig(
            id = UUID.randomUUID().toString(),
            text = text.trim(),
            startMs = 0L,
            endMs = totalMs
        )
    }

    fun removeTextOverlay(id: String) {
        textOverlays.value = textOverlays.value.filterNot { it.id == id }
    }

    fun updateExportConfig(transform: (ExportConfig) -> ExportConfig) {
        exportConfig.value = transform(exportConfig.value)
    }

    fun startExport() {
        val project = uiState.value.selectedProject ?: return
        val clips = editorClips.value
        if (clips.isEmpty()) {
            errorMessage.value = "Add at least one clip to the editor timeline first."
            return
        }
        if (exportJob?.isActive == true) return

        exportJob = viewModelScope.launch {
            isExporting.value = true
            exportProgressPercent.value = 0
            lastExportOutcome.value = null

            val result = exportEngine.exportTimeline(
                clips = clips,
                sourceWidth = project.displayWidth,
                sourceHeight = project.displayHeight,
                transcriptSegments = uiState.value.transcriptSegments,
                captionStyle = captionStyle.value,
                textOverlays = textOverlays.value,
                exportConfig = exportConfig.value,
                visualTelemetry = visualTelemetryCache[project.id].orEmpty(),
                outputBaseName = project.title,
                onProgress = { pct -> exportProgressPercent.value = pct }
            )

            isExporting.value = false
            result.onSuccess { outcome ->
                lastExportOutcome.value = outcome
                statusMessage.value = "Exported MP4 saved${if (outcome.galleryUri != null) " to Gallery" else ""}."
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Video export failed."
            }
        }
    }

    fun generateClipThumbnail(project: VideoProject, timestampMs: Long) {
        viewModelScope.launch {
            val res = youtubeUploadService.generateThumbnail(
                sourceUri = Uri.parse(project.sourceUri),
                frameTimeMs = timestampMs,
                baseName = project.title
            )
            res.onSuccess { (file, _) ->
                statusMessage.value = "Saved thumbnail ${file.name} to Gallery."
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Thumbnail generation failed."
            }
        }
    }

    fun createShareIntent(outcome: ExportOutcome) =
        exportEngine.buildShareIntent(outcome.shareUri, uiState.value.selectedProject?.title ?: "Clip")

    fun createYouTubeShareIntent(outcome: ExportOutcome): Intent =
        youtubeUploadService.buildOpenYouTubeShareIntent(
            outcome.shareUri,
            uiState.value.highlights.firstOrNull { !it.isRejected }?.hooks?.youtubeShortsTitle
                ?: uiState.value.selectedProject?.title
                ?: "YouTube Short"
        )

    fun uploadExportToYouTube(
        outcome: ExportOutcome,
        oauthAccessToken: String,
        title: String,
        description: String,
        tags: List<String>,
        privacyStatus: String
    ) {
        viewModelScope.launch {
            isUploadingYoutube.value = true
            val res = youtubeUploadService.uploadWithOAuthToken(
                videoFile = outcome.internalFile,
                oauthAccessToken = oauthAccessToken,
                title = title,
                description = description,
                tags = tags,
                privacyStatus = privacyStatus
            )
            isUploadingYoutube.value = false
            res.onSuccess {
                statusMessage.value = "Uploaded to YouTube ($privacyStatus)."
            }.onFailure { err ->
                errorMessage.value = err.message ?: "YouTube upload failed."
            }
        }
    }

    fun downloadModel(spec: AiModelSpec) {
        viewModelScope.launch {
            val result = modelManager.downloadModel(spec)
            result.onSuccess { statusMessage.value = "Downloaded ${spec.name}" }
                .onFailure { err -> errorMessage.value = err.message ?: "Model download failed." }
        }
    }

    fun importLocalModel(spec: AiModelSpec, uri: Uri) {
        viewModelScope.launch {
            val result = modelManager.importLocalModel(spec, uri)
            result.onSuccess { statusMessage.value = "Imported ${spec.name}" }
                .onFailure { err -> errorMessage.value = err.message ?: "Model import failed." }
        }
    }

    fun cancelModelDownload() {
        modelManager.cancelActiveDownload()
        statusMessage.value = "Download cancelled."
    }

    fun activateModel(spec: AiModelSpec) {
        viewModelScope.launch {
            modelManager.activateModelForRole(spec)
            statusMessage.value = "Activated ${spec.name}"
        }
    }

    fun deleteModel(spec: AiModelSpec) {
        viewModelScope.launch {
            modelManager.deleteModel(spec)
            compatibilityResults.value = compatibilityResults.value - spec.id
            statusMessage.value = "Removed ${spec.name}"
        }
    }

    fun testModelCompatibility(spec: AiModelSpec) {
        viewModelScope.launch {
            val result = modelManager.testModelCompatibility(spec)
            compatibilityResults.value = compatibilityResults.value + (spec.id to result)
            statusMessage.value = "${spec.name}: ${result.summary}"
        }
    }

    fun verifyProjectAccess(project: VideoProject) {
        viewModelScope.launch {
            val readable = projectRepository.verifySourceAccess(project)
            statusMessage.value = if (readable) {
                "Source file verified for \"${project.title}\"."
            } else {
                "Source URI permission expired or file moved for \"${project.title}\"."
            }
        }
    }

    fun deleteProject(project: VideoProject) {
        viewModelScope.launch {
            projectRepository.deleteProject(project)
            if (selectedProjectId.value == project.id) {
                selectedProjectId.value = null
            }
            statusMessage.value = "Removed \"${project.title}\" from projects."
        }
    }

    fun setDefaultClippingMode(mode: ClippingMode) {
        viewModelScope.launch { settingsRepository.setDefaultClippingMode(mode) }
    }

    fun setDefaultProcessingMode(mode: ProcessingMode) {
        viewModelScope.launch { settingsRepository.setDefaultProcessingMode(mode) }
    }

    fun setDefaultExportResolution(resolution: ExportResolution) {
        viewModelScope.launch { settingsRepository.setDefaultExportResolution(resolution) }
    }

    fun setDefaultDurationPreset(preset: DurationPreset) {
        viewModelScope.launch { settingsRepository.setDefaultDurationPreset(preset) }
    }

    fun setDefaultCaptionTemplate(template: CaptionTemplate) {
        viewModelScope.launch { settingsRepository.setDefaultCaptionTemplate(template) }
    }

    fun setDefaultTranscriptLanguage(language: TranscriptLanguage) {
        viewModelScope.launch { settingsRepository.setDefaultTranscriptLanguage(language) }
    }

    fun setPreferHardwareAcceleration(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setPreferHardwareAcceleration(enabled) }
    }

    fun setYoutubeApiKey(apiKey: String) {
        viewModelScope.launch {
            settingsRepository.setYoutubeApiKey(apiKey)
            statusMessage.value = "Saved optional YouTube Data API v3 key."
        }
    }

    fun saveHighlightWeights(weights: HighlightWeights) {
        viewModelScope.launch {
            val saved = settingsRepository.setHighlightWeights(weights)
            if (saved) statusMessage.value = "Highlight weights updated."
            else errorMessage.value = "Highlight weights must sum to 100%."
        }
    }

    fun clearMessages() {
        statusMessage.value = null
        errorMessage.value = null
    }

    private data class CoreData(
        val projects: List<VideoProject>,
        val selectedProjectId: Long?,
        val settings: StudioSettings,
        val transcripts: List<TranscriptSegment>,
        val highlights: List<HighlightClip>
    )

    private data class ModelStateBundle(
        val installed: Map<String, InstalledModelEntity>,
        val downloadProgress: ModelDownloadProgress?,
        val compatibility: Map<String, ModelCompatibilityResult>,
        val capabilities: DeviceCapabilities?
    )

    private data class EditorBundle(
        val clips: List<EditorClipItem>,
        val captionStyle: CaptionStyleConfig,
        val textOverlays: List<TextOverlayConfig>,
        val exportConfig: ExportConfig,
        val isExporting: Boolean,
        val exportProgressPercent: Int,
        val lastExportOutcome: ExportOutcome?
    )

    private data class YouTubeBundle(
        val metadata: YouTubeVideoMetadata?,
        val isFetching: Boolean,
        val liveDashboard: LiveDashboardState,
        val isUploading: Boolean
    )

    private data class ControlBundle(
        val analysisProgress: AnalysisProgressState,
        val transcriptLanguage: TranscriptLanguage,
        val durationPreset: DurationPreset,
        val customDurationSec: Int,
        val isImporting: Boolean,
        val statusMessage: String?,
        val errorMessage: String?
    )
}
