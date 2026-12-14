package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.ui.ShengXiaViewModel
import com.example.ui.components.SegmentDetailSheet
import com.example.ui.i18n.ChineseStrings
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.screens.RecorderScreen
import com.example.ui.screens.SecretaryScreen
import com.example.ui.screens.TimelineScreen
import com.example.ui.screens.WorkbenchScreen
import com.example.ui.theme.ShengXiaTheme
import com.example.util.OemKeepAliveHelper
import kotlinx.coroutines.launch

private const val ROUTE_CAPTURE = "capture"
private const val ROUTE_STREAM = "stream"
private const val ROUTE_SECRETARY = "secretary"
private const val ROUTE_HUB = "hub"

private data class NavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE Compose UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val viewModel: ShengXiaViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val strings = if (settings.language.resolveIsChinese()) ChineseStrings else EnglishStrings

            CompositionLocalProvider(LocalAppStrings provides strings) {
                ShengXiaTheme(darkTheme = settings.darkTheme) {
                    DaytraceRoot(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun DaytraceRoot(viewModel: ShengXiaViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val s = LocalAppStrings.current

    val navTabs = remember(s.isChinese) {
        listOf(
            NavTab(ROUTE_CAPTURE, s.navCapture, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
            NavTab(ROUTE_STREAM, s.navStream, Icons.Filled.Timeline, Icons.Outlined.Timeline),
            NavTab(ROUTE_SECRETARY, s.navSecretary, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
            NavTab(ROUTE_HUB, s.navHub, Icons.Filled.Hub, Icons.Outlined.Hub)
        )
    }

    val liveState by viewModel.liveRecorder.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val allSegments by viewModel.allSegments.collectAsStateWithLifecycle()
    val allLifeEvents by viewModel.allLifeEvents.collectAsStateWithLifecycle()
    val allLocationTrails by viewModel.allLocationTrails.collectAsStateWithLifecycle()
    val allSpeakerProfiles by viewModel.allSpeakerProfiles.collectAsStateWithLifecycle()
    val allGaps by viewModel.allGaps.collectAsStateWithLifecycle()
    val filteredTimeline by viewModel.filteredTimeline.collectAsStateWithLifecycle()
    val timelineFilter by viewModel.timelineFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val selectedSegment by viewModel.selectedSegment.collectAsStateWithLifecycle()
    val transcribingSegmentId by viewModel.transcribingSegmentId.collectAsStateWithLifecycle()
    val dictationState by viewModel.dictationState.collectAsStateWithLifecycle()
    val currentPlace by viewModel.currentPlace.collectAsStateWithLifecycle()
    val sessionSteps by viewModel.sessionSteps.collectAsStateWithLifecycle()
    val briefingState by viewModel.briefingState.collectAsStateWithLifecycle()
    val pastBriefings by viewModel.pastBriefings.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val aiLookbackDays by viewModel.aiLookbackDays.collectAsStateWithLifecycle()
    val isProcessingVoicePin by viewModel.isProcessingVoicePin.collectAsStateWithLifecycle()
    val lanServerState by viewModel.lanServerState.collectAsStateWithLifecycle()
    val oemGuide by viewModel.oemGuide.collectAsStateWithLifecycle()
    val pendingAnalysisCount by viewModel.pendingAnalysisCount.collectAsStateWithLifecycle()
    val isAnalyzingBatch by viewModel.isAnalyzingBatch.collectAsStateWithLifecycle()
    val isImportingCalls by viewModel.isImportingCalls.collectAsStateWithLifecycle()

    val app = context.applicationContext as ShengXiaApp
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasLocationPermission by remember {
        mutableStateOf(app.locationManager.hasLocationPermission())
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasMicPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        hasLocationPermission = app.locationManager.hasLocationPermission()
        viewModel.refreshDeviceContext()
    }

    val requestContextPermissions: () -> Unit = {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionsLauncher.launch(perms.toTypedArray())
    }

    val singleCallPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importSingleCallFile(it) }
    }

    val callFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        treeUri?.let { viewModel.linkAndScanCallFolder(it) }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                hasLocationPermission = app.locationManager.hasLocationPermission()
                viewModel.refreshDeviceContext()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.shareIntentEvents.collect { intent ->
            runCatching {
                context.startActivity(Intent.createChooser(intent, if (s.isChinese) "导出 Daytrace 记忆" else "Export Daytrace Memory"))
            }
        }
    }

    LaunchedEffect(liveState.errorMessage) {
        liveState.errorMessage?.let { err ->
            snackbarHostState.showSnackbar(err)
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_CAPTURE

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        navTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                modifier = Modifier.testTag("nav_${tab.route}"),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        navTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                modifier = Modifier.testTag("nav_${tab.route}"),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_CAPTURE,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_CAPTURE) {
                        RecorderScreen(
                            liveState = liveState,
                            settings = settings,
                            storageStats = storageStats,
                            currentPlace = currentPlace,
                            gpsTrailCount = allLocationTrails.size,
                            speakerCount = allSpeakerProfiles.size,
                            sessionSteps = sessionSteps,
                            lifeEventCount = allLifeEvents.size,
                            hasMicPermission = hasMicPermission,
                            hasLocationPermission = hasLocationPermission,
                            dictationState = dictationState,
                            isProcessingVoicePin = isProcessingVoicePin,
                            onRequestPermissions = requestContextPermissions,
                            onToggleRecording = { viewModel.startOrStopRecording() },
                            onPinNow = { viewModel.pinMomentNow() },
                            onSubmitVoicePin = { viewModel.submitVoicePinMemo(it) },
                            onStartDictation = { onAppend -> viewModel.startOfflineDictation(onAppend) },
                            onStopDictation = { viewModel.stopDictation() },
                            onSelectMode = { viewModel.setRecordingMode(it) },
                            onQuickRhythm = { type, title, energy -> viewModel.logQuickRhythm(type, title, energy) },
                            onSubmitCheckIn = { title, people, place, energy, detail ->
                                viewModel.logCustomCheckIn(title, people, place, energy, detail)
                            },
                            onOpenSecretary = { navigateToTab(ROUTE_SECRETARY) },
                            onToggleLanguage = { viewModel.cycleLanguage() }
                        )
                    }
                    composable(ROUTE_STREAM) {
                        TimelineScreen(
                            entries = filteredTimeline,
                            allSegments = allSegments,
                            allLocationTrails = allLocationTrails,
                            allGaps = allGaps,
                            selectedFilter = timelineFilter,
                            searchQuery = searchQuery,
                            playbackState = playbackState,
                            transcribingSegmentId = transcribingSegmentId,
                            isImportingCalls = isImportingCalls,
                            hasLinkedCallFolder = settings.callFolderUri.isNotBlank(),
                            onFilterChange = { viewModel.setTimelineFilter(it) },
                            onSearchChange = { viewModel.setSearchQuery(it) },
                            onImportSingleCall = { singleCallPicker.launch(arrayOf("audio/*")) },
                            onScanOrLinkCallFolder = {
                                if (settings.callFolderUri.isBlank()) {
                                    callFolderPicker.launch(null)
                                } else {
                                    viewModel.scanLinkedCallFolder()
                                }
                            },
                            onLogGpsNow = {
                                if (!hasLocationPermission) {
                                    requestContextPermissions()
                                } else {
                                    viewModel.logCurrentGpsWaypoint()
                                }
                            },
                            onTogglePlay = { viewModel.togglePlayback(it) },
                            onSeek = { viewModel.seekPlayback(it) },
                            onOpenDetail = { viewModel.openSegmentDetail(it) },
                            onTranscribeWithAi = { viewModel.transcribeSegmentWithAi(it) },
                            onDeleteLifeEvent = { viewModel.deleteLifeEvent(it) },
                            onDeleteLocationTrail = { viewModel.deleteLocationTrail(it) }
                        )
                    }
                    composable(ROUTE_SECRETARY) {
                        SecretaryScreen(
                            briefingState = briefingState,
                            pastBriefings = pastBriefings,
                            chatMessages = chatMessages,
                            voiceCount = allSegments.size,
                            lifeEventCount = allLifeEvents.size,
                            gpsTrailCount = allLocationTrails.size,
                            speakerCount = allSpeakerProfiles.size,
                            sessionSteps = sessionSteps,
                            aiLookbackDays = aiLookbackDays,
                            onSetLookbackDays = { viewModel.setAiLookbackDays(it) },
                            onGenerateBriefing = { viewModel.generateDailyBriefing() },
                            onAskQuestion = { viewModel.askSecretary(it) }
                        )
                    }
                    composable(ROUTE_HUB) {
                        WorkbenchScreen(
                            settings = settings,
                            storageStats = storageStats,
                            speakerProfiles = allSpeakerProfiles,
                            lanServerState = lanServerState,
                            oemGuide = oemGuide,
                            pendingAnalysisCount = pendingAnalysisCount,
                            isAnalyzingBatch = isAnalyzingBatch,
                            isImportingCalls = isImportingCalls,
                            onSetLanguage = { viewModel.setLanguage(it) },
                            onSetVadPowerSaver = { viewModel.setVadPowerSaverEnabled(it) },
                            onSetGpsTrailEnabled = { viewModel.setGpsTrailEnabled(it) },
                            onSetGpsIntervalSeconds = { viewModel.setGpsIntervalSeconds(it) },
                            onAddSpeakerProfile = { name, role, traits, followUp ->
                                viewModel.upsertSpeakerProfile(name, role, traits, followUp)
                            },
                            onDeleteSpeakerProfile = { viewModel.deleteSpeakerProfile(it) },
                            onToggleLanServer = { viewModel.toggleLanSyncServer() },
                            onLinkCallFolder = { callFolderPicker.launch(null) },
                            onScanCallFolder = { viewModel.scanLinkedCallFolder() },
                            onImportSingleCall = { singleCallPicker.launch(arrayOf("audio/*")) },
                            onRunBatchAnalysis = { viewModel.runBatchVadAnalysis(it) },
                            onSetRollingWindow = { viewModel.setRollingWindowMinutes(it) },
                            onSetSegmentMinutes = { viewModel.setSegmentDurationMinutes(it) },
                            onSetAllDayDays = { viewModel.setAllDayRetentionDays(it) },
                            onSetVadThresholdDb = { viewModel.setVadThresholdDb(it) },
                            onSetWakeLock = { viewModel.setUseWakeLock(it) },
                            onSetAnalyzeOnlyCharging = { viewModel.setAnalyzeOnlyWhenCharging(it) },
                            onSetDarkTheme = { viewModel.setDarkTheme(it) },
                            onPurgeBuffer = { viewModel.purgeUnpinnedBuffer() },
                            onOpenBatterySettings = { OemKeepAliveHelper.openBatteryOptimizationSettings(context) },
                            onOpenAppSettings = { OemKeepAliveHelper.openAppDetailsSettings(context) },
                            onCopyUrlNotice = {
                                uiScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (s.isChinese) "已复制局域网上下文 API 地址" else "Copied Local Context API URL"
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    selectedSegment?.let { seg ->
        SegmentDetailSheet(
            segment = seg,
            speakerProfiles = allSpeakerProfiles,
            playbackState = playbackState,
            isTranscribingAi = transcribingSegmentId == seg.id,
            dictationState = dictationState,
            onDismiss = { viewModel.closeSegmentDetail() },
            onTogglePlay = { viewModel.togglePlayback(seg) },
            onSeek = { viewModel.seekPlayback(it) },
            onPlayAt = { startMs -> viewModel.playSegmentAt(seg, startMs) },
            onPin = { tag -> viewModel.pinSpecificSegment(seg.id, tag) },
            onTranscribeWithAi = { viewModel.transcribeSegmentWithAi(seg.id) },
            onBindSpeaker = { rawId, name, role, traits, followUp ->
                viewModel.bindSpeakerToVoiceprint(seg.id, rawId, name, role, traits, followUp)
            },
            onExport = { viewModel.exportMoment(seg) },
            onDelete = { viewModel.deleteSegment(seg.id) },
            onStartDictation = { onAppend -> viewModel.startOfflineDictation(onAppend) },
            onStopDictation = { viewModel.stopDictation() },
            onSaveDetails = { name, tag, people, place, note, transcript ->
                viewModel.saveSegmentDetails(seg.id, name, tag, people, place, note, transcript)
            }
        )
    }
}
