package com.convation.clipingai.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.convation.clipingai.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.convation.clipingai.domain.model.AiModelSpec
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.convation.clipingai.ui.navigation.AppDestination
import com.convation.clipingai.ui.screens.ClipperScreen
import com.convation.clipingai.ui.screens.EditorScreen
import com.convation.clipingai.ui.screens.HomeScreen
import com.convation.clipingai.ui.screens.ModelsScreen
import com.convation.clipingai.ui.screens.MomentFinderScreen
import com.convation.clipingai.ui.screens.ProjectsScreen
import com.convation.clipingai.ui.screens.SettingsScreen
import com.convation.clipingai.ui.screens.YouTubeClipperScreen
import com.convation.clipingai.ui.screens.YouTubeLiveScreen
import com.convation.clipingai.ui.theme.StudioColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AppDestination.HOME.route

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val navigateTo: (AppDestination) -> Unit = { dest ->
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importVideo(uri) {
                navigateTo(AppDestination.CLIPPER)
            }
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.updateExportConfig { it.copy(musicUri = uri.toString()) }
        }
    }

    var pendingLocalModelSpec by remember { mutableStateOf<AiModelSpec?>(null) }
    val modelFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val spec = pendingLocalModelSpec
        pendingLocalModelSpec = null
        if (uri != null && spec != null) {
            viewModel.importLocalModel(spec, uri)
        }
    }

    val launchVideoPicker = { videoPickerLauncher.launch(arrayOf("video/*")) }
    val launchAudioPicker = { audioPickerLauncher.launch(arrayOf("audio/*")) }

    LaunchedEffect(uiState.statusMessage, uiState.errorMessage) {
        val message = uiState.errorMessage ?: uiState.statusMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessages()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = StudioColors.Surface,
                drawerContentColor = StudioColors.TextPrimary
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 20.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "Convation Cliping AI Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Convation Cliping AI",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Open-Source Video Studio",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                HorizontalDivider(
                    color = StudioColors.SurfaceBorder,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
                AppDestination.entries.forEach { destination ->
                    NavigationDrawerItem(
                        icon = { Icon(destination.icon, contentDescription = null) },
                        label = { Text(destination.label) },
                        selected = currentRoute == destination.route,
                        onClick = {
                            scope.launch { drawerState.close() }
                            navigateTo(destination)
                        },
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = StudioColors.PrimaryContainer,
                            selectedIconColor = StudioColors.TextPrimary,
                            selectedTextColor = StudioColors.TextPrimary,
                            unselectedContainerColor = StudioColors.Surface,
                            unselectedIconColor = StudioColors.TextSecondary,
                            unselectedTextColor = StudioColors.TextSecondary
                        ),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                    )
                }
            }
        }
    ) {
        val currentDestination = AppDestination.entries.firstOrNull { it.route == currentRoute }
            ?: AppDestination.HOME

        Scaffold(
            containerColor = StudioColors.Background,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = StudioColors.SurfaceElevated,
                        contentColor = StudioColors.TextPrimary,
                        actionColor = StudioColors.AccentCyan
                    )
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = currentDestination.label,
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(
                                imageVector = Icons.Outlined.Menu,
                                contentDescription = "Open navigation menu"
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { navigateTo(AppDestination.MODELS) }) {
                            Icon(
                                imageVector = Icons.Outlined.Memory,
                                contentDescription = "AI Models",
                                tint = if (currentRoute == AppDestination.MODELS.route) {
                                    StudioColors.AccentCyan
                                } else {
                                    StudioColors.TextSecondary
                                }
                            )
                        }
                        IconButton(onClick = { navigateTo(AppDestination.SETTINGS) }) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Settings",
                                tint = if (currentRoute == AppDestination.SETTINGS.route) {
                                    StudioColors.AccentCyan
                                } else {
                                    StudioColors.TextSecondary
                                }
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = StudioColors.Background,
                        titleContentColor = StudioColors.TextPrimary,
                        navigationIconContentColor = StudioColors.TextPrimary
                    )
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = StudioColors.Surface,
                    tonalElevation = 0.dp
                ) {
                    AppDestination.bottomBarItems.forEach { destination ->
                        NavigationBarItem(
                            selected = currentRoute == destination.route,
                            onClick = { navigateTo(destination) },
                            icon = { Icon(destination.icon, contentDescription = destination.label) },
                            label = { Text(destination.shortLabel) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = StudioColors.Primary,
                                selectedTextColor = StudioColors.TextPrimary,
                                indicatorColor = StudioColors.PrimaryContainer,
                                unselectedIconColor = StudioColors.TextSecondary,
                                unselectedTextColor = StudioColors.TextSecondary
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(StudioColors.Background)
                    .padding(innerPadding)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = AppDestination.HOME.route
                ) {
                    composable(AppDestination.HOME.route) {
                        HomeScreen(
                            uiState = uiState,
                            onImportVideo = launchVideoPicker,
                            onStartAnalysis = {
                                viewModel.startAiAnalysis { navigateTo(AppDestination.MOMENT_FINDER) }
                                navigateTo(AppDestination.CLIPPER)
                            },
                            onOpenProject = { project ->
                                viewModel.openProject(project)
                                navigateTo(AppDestination.CLIPPER)
                            },
                            onNavigateToProjects = { navigateTo(AppDestination.PROJECTS) },
                            onNavigateToFinder = { navigateTo(AppDestination.MOMENT_FINDER) },
                            onNavigateToModels = { navigateTo(AppDestination.MODELS) },
                            onNavigateToYouTube = { navigateTo(AppDestination.YOUTUBE_CLIPPER) },
                            onNavigateToYouTubeLive = { navigateTo(AppDestination.YOUTUBE_LIVE) }
                        )
                    }
                    composable(AppDestination.YOUTUBE_CLIPPER.route) {
                        YouTubeClipperScreen(
                            metadata = uiState.youtubeMetadata,
                            isFetching = uiState.isFetchingYoutube,
                            activeProject = uiState.selectedProject,
                            transcriptSegments = uiState.transcriptSegments,
                            highlights = uiState.highlights,
                            videoSummary = uiState.youtubeSummary,
                            analysisProgress = uiState.analysisProgress,
                            onFetchMetadata = viewModel::fetchYouTubeMetadata,
                            onInspectPermittedYtDlp = viewModel::inspectPermittedMediaWithYtDlp,
                            onImportPermittedYtDlp = viewModel::importPermittedMediaWithYtDlp,
                            onAttachLocalVideo = launchVideoPicker,
                            onAttachAuthorizedStreamUrl = viewModel::attachAuthorizedYouTubeStream,
                            onApplyShortsPreset = viewModel::applyYouTubeShortsPreset,
                            onStartAnalysis = {
                                viewModel.startAiAnalysis()
                                navigateTo(AppDestination.MOMENT_FINDER)
                            },
                            onOpenMomentFinder = { navigateTo(AppDestination.MOMENT_FINDER) },
                            onOpenClipInEditor = { clip ->
                                viewModel.loadSingleClipIntoEditor(clip) {
                                    navigateTo(AppDestination.EDITOR)
                                }
                            }
                        )
                    }
                    composable(AppDestination.YOUTUBE_LIVE.route) {
                        YouTubeLiveScreen(
                            liveState = uiState.liveDashboard,
                            youtubeMetadata = uiState.youtubeMetadata,
                            defaultClippingMode = uiState.settings.defaultClippingMode,
                            onCheckYouTubeLiveUrl = viewModel::fetchYouTubeMetadata,
                            onUpdateLiveSettings = viewModel::updateLiveSettings,
                            onStartMonitoring = viewModel::startLiveMonitoring,
                            onStopMonitoring = viewModel::stopLiveMonitoring,
                            onManualCapture = viewModel::captureLiveBufferManual,
                            onApproveEvent = viewModel::approveLiveEvent,
                            onDismissEvent = viewModel::dismissLiveEvent,
                            onOpenSavedClip = { projId ->
                                viewModel.openProjectById(projId)
                                navigateTo(AppDestination.MOMENT_FINDER)
                            }
                        )
                    }
                    composable(AppDestination.CLIPPER.route) {
                        ClipperScreen(
                            project = uiState.selectedProject,
                            transcriptSegments = uiState.transcriptSegments,
                            analysisProgress = uiState.analysisProgress,
                            transcriptLanguage = uiState.transcriptLanguage,
                            durationPreset = uiState.durationPreset,
                            customDurationSec = uiState.customDurationSec,
                            onImportVideo = launchVideoPicker,
                            onChangeClippingMode = viewModel::updateProjectClippingMode,
                            onChangeProcessingMode = viewModel::updateProjectProcessingMode,
                            onSetTranscriptLanguage = viewModel::setTranscriptLanguage,
                            onSetDurationPreset = viewModel::setDurationPreset,
                            onSetCustomDurationSec = viewModel::setCustomDurationSec,
                            onStartAnalysis = {
                                viewModel.startAiAnalysis()
                                navigateTo(AppDestination.MOMENT_FINDER)
                            },
                            onCancelAnalysis = viewModel::cancelAiAnalysis,
                            onUpdateTranscriptSegment = viewModel::updateTranscriptSegmentText,
                            onExportSrt = viewModel::exportSrtFile,
                            onVerifyAccess = viewModel::verifyProjectAccess
                        )
                    }
                    composable(AppDestination.MOMENT_FINDER.route) {
                        MomentFinderScreen(
                            project = uiState.selectedProject,
                            highlights = uiState.highlights,
                            analysisProgress = uiState.analysisProgress,
                            benchmarks = uiState.stageBenchmarks,
                            onRegenerateHighlights = {
                                viewModel.startAiAnalysis()
                            },
                            onToggleSelect = viewModel::toggleHighlightSelected,
                            onReject = viewModel::rejectHighlight,
                            onAdjustBounds = viewModel::adjustHighlightBounds,
                            onRegenerateSingleClip = viewModel::regenerateSingleClip,
                            onFastExtractClip = viewModel::extractClipFastStreamCopy,
                            onRegenerateHooks = viewModel::regenerateHooksForClip,
                            onOpenInEditor = { clip ->
                                viewModel.loadSingleClipIntoEditor(clip) {
                                    navigateTo(AppDestination.EDITOR)
                                }
                            },
                            onSendSelectedToEditor = {
                                viewModel.sendSelectedHighlightsToEditor {
                                    navigateTo(AppDestination.EDITOR)
                                }
                            }
                        )
                    }
                    composable(AppDestination.EDITOR.route) {
                        EditorScreen(
                            project = uiState.selectedProject,
                            clips = uiState.editorClips,
                            captionStyle = uiState.captionStyle,
                            textOverlays = uiState.textOverlays,
                            exportConfig = uiState.exportConfig,
                            isExporting = uiState.isExporting,
                            exportProgressPercent = uiState.exportProgressPercent,
                            lastExportOutcome = uiState.lastExportOutcome,
                            isUploadingYoutube = uiState.isUploadingYoutube,
                            onLoadProjectDefaultIntoEditor = {
                                viewModel.sendSelectedHighlightsToEditor {}
                            },
                            onSplitClip = viewModel::splitEditorClip,
                            onTrimClip = viewModel::trimEditorClip,
                            onSetClipSpeed = viewModel::setEditorClipSpeed,
                            onMoveClip = viewModel::moveEditorClip,
                            onRemoveClip = viewModel::removeEditorClip,
                            onSelectCaptionTemplate = viewModel::updateCaptionTemplate,
                            onUpdateCaptionStyle = viewModel::updateCaptionStyle,
                            onAddTextOverlay = viewModel::addTextOverlay,
                            onRemoveTextOverlay = viewModel::removeTextOverlay,
                            onPickMusicTrack = launchAudioPicker,
                            onUpdateExportConfig = viewModel::updateExportConfig,
                            onStartExport = viewModel::startExport,
                            onSaveThumbnail = viewModel::generateClipThumbnail,
                            onShareExported = { outcome ->
                                val intent = viewModel.createShareIntent(outcome)
                                context.startActivity(Intent.createChooser(intent, "Share Exported Clip"))
                            },
                            onShareToYouTube = { outcome ->
                                val intent = viewModel.createYouTubeShareIntent(outcome)
                                context.startActivity(intent)
                            },
                            onUploadToYouTubeWithOAuth = viewModel::uploadExportToYouTube
                        )
                    }
                    composable(AppDestination.PROJECTS.route) {
                        ProjectsScreen(
                            projects = uiState.projects,
                            selectedProjectId = uiState.selectedProject?.id,
                            onImportVideo = launchVideoPicker,
                            onOpenProject = { project ->
                                viewModel.openProject(project)
                                navigateTo(AppDestination.CLIPPER)
                            },
                            onDeleteProject = viewModel::deleteProject
                        )
                    }
                    composable(AppDestination.MODELS.route) {
                        ModelsScreen(
                            capabilities = uiState.deviceCapabilities,
                            recommendedPlan = uiState.recommendedModelPlan,
                            installedModels = uiState.installedModels,
                            downloadProgress = uiState.downloadProgress,
                            compatibilityResults = uiState.compatibilityResults,
                            onRefreshCapabilities = viewModel::refreshDeviceCapabilities,
                            onDownloadModel = viewModel::downloadModel,
                            onImportLocalModel = { spec ->
                                pendingLocalModelSpec = spec
                                modelFilePickerLauncher.launch(arrayOf("*/*"))
                            },
                            onCancelDownload = viewModel::cancelModelDownload,
                            onActivateModel = viewModel::activateModel,
                            onDeleteModel = viewModel::deleteModel,
                            onTestCompatibility = viewModel::testModelCompatibility
                        )
                    }
                    composable(AppDestination.SETTINGS.route) {
                        SettingsScreen(
                            settings = uiState.settings,
                            onSetDefaultClippingMode = viewModel::setDefaultClippingMode,
                            onSetDefaultProcessingMode = viewModel::setDefaultProcessingMode,
                            onSetDefaultExportResolution = viewModel::setDefaultExportResolution,
                            onSetDefaultDurationPreset = viewModel::setDefaultDurationPreset,
                            onSetDefaultCaptionTemplate = viewModel::setDefaultCaptionTemplate,
                            onSetDefaultTranscriptLanguage = viewModel::setDefaultTranscriptLanguage,
                            onSetPreferHardwareAcceleration = viewModel::setPreferHardwareAcceleration,
                            onSetYoutubeApiKey = viewModel::setYoutubeApiKey,
                            onSaveHighlightWeights = viewModel::saveHighlightWeights
                        )
                    }
                }
            }
        }
    }
}
