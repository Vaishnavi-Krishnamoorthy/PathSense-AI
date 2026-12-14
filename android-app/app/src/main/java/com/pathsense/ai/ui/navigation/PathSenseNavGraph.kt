package com.pathsense.ai.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.pathsense.ai.ai.HazardSpeechFormatter
import com.pathsense.ai.ui.MainViewModel
import com.pathsense.ai.ui.VoiceNavigationEvent
import com.pathsense.ai.ui.components.VoiceCommandDock
import com.pathsense.ai.ui.screens.AccessibilitySettingsScreen
import com.pathsense.ai.ui.screens.AuthScreen
import com.pathsense.ai.ui.screens.HomeScreen
import com.pathsense.ai.ui.screens.LiveDetectionScreen
import com.pathsense.ai.ui.screens.NearbyHazardsScreen
import com.pathsense.ai.ui.screens.ProfileScreen
import com.pathsense.ai.ui.screens.ReportHazardScreen
import com.pathsense.ai.ui.screens.RouteNavigationScreen
import com.pathsense.ai.voice.VoiceListeningState

object Routes {
    const val AUTH = "auth"
    const val HOME = "home"
    const val LIVE = "live"
    const val NEARBY = "nearby"
    const val ROUTE = "route"
    const val REPORT = "report"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
}

@Composable
fun PathSenseNavGraph(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val modelState by viewModel.modelState.collectAsStateWithLifecycle()
    val gpsState by viewModel.gpsState.collectAsStateWithLifecycle()
    val ttsStatus by viewModel.ttsStatus.collectAsStateWithLifecycle()
    val lastSpoken by viewModel.lastSpokenText.collectAsStateWithLifecycle()
    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val nearbyState by viewModel.nearbyState.collectAsStateWithLifecycle()
    val reportState by viewModel.reportState.collectAsStateWithLifecycle()
    val routeState by viewModel.routeState.collectAsStateWithLifecycle()
    val serverUrl by viewModel.serverUrlInput.collectAsStateWithLifecycle()
    val settingsMessage by viewModel.settingsMessage.collectAsStateWithLifecycle()
    val listeningState by viewModel.voiceListeningState.collectAsStateWithLifecycle()
    val offlineSpeechCap by viewModel.offlineSpeechCapability.collectAsStateWithLifecycle()
    val voiceBanner by viewModel.voicePromptBanner.collectAsStateWithLifecycle()
    val dialogueState by viewModel.dialogueState.collectAsStateWithLifecycle()
    val availableLanguages by viewModel.availableLanguageTags.collectAsStateWithLifecycle()

    val startDestination = if (authState.isAuthenticated || authState.isGuestMode) {
        Routes.HOME
    } else {
        Routes.AUTH
    }

    LaunchedEffect(authState.isAuthenticated, authState.isGuestMode) {
        val currentRoute = navController.currentBackStackEntry?.destination?.route
        if ((authState.isAuthenticated || authState.isGuestMode) && currentRoute == Routes.AUTH) {
            navController.navigate(Routes.HOME) {
                popUpTo(Routes.AUTH) { inclusive = true }
            }
        } else if (!authState.isAuthenticated && !authState.isGuestMode && currentRoute != Routes.AUTH) {
            navController.navigate(Routes.AUTH) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    LaunchedEffect(navController) {
        navController.currentBackStackEntryFlow.collect { entry ->
            entry.destination.route?.let { route ->
                viewModel.onRouteChanged(route)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navigationEvents.collect { event ->
            when (event) {
                is VoiceNavigationEvent.NavigateTo -> {
                    val current = navController.currentBackStackEntry?.destination?.route
                    if (current != event.route) {
                        navController.navigate(event.route) {
                            launchSingleTop = true
                        }
                    }
                }
                VoiceNavigationEvent.GoHome -> {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.HOME) { inclusive = true }
                        launchSingleTop = true
                    }
                }
                VoiceNavigationEvent.PopBack -> {
                    navController.popBackStack()
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown &&
                    (keyEvent.key == Key.F1 ||
                        keyEvent.key == Key.MediaRecord ||
                        (keyEvent.isAltPressed && keyEvent.key == Key.V))
                ) {
                    if (listeningState is VoiceListeningState.Listening) {
                        viewModel.stopVoiceCommand()
                    } else {
                        viewModel.startVoiceCommand()
                    }
                    true
                } else {
                    false
                }
            }
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            NavHost(
                navController = navController,
                startDestination = startDestination
            ) {
                composable(Routes.AUTH) {
                    AuthScreen(
                        authState = authState,
                        serverUrl = serverUrl,
                        onServerUrlChange = viewModel::updateServerUrl,
                        onTestConnection = viewModel::testServerConnection,
                        onLogin = viewModel::login,
                        onRegister = viewModel::register,
                        onContinueOffline = viewModel::continueOfflineGuest
                    )
                }

                composable(Routes.HOME) {
                    LaunchedEffect(Unit) {
                        viewModel.startGpsIfPermitted()
                    }
                    HomeScreen(
                        authState = authState,
                        modelState = modelState,
                        gpsState = gpsState,
                        ttsStatus = ttsStatus,
                        nearbyCount = nearbyState.hazards.size,
                        lastSpokenText = lastSpoken,
                        config = config,
                        onStartDetection = { navController.navigate(Routes.LIVE) },
                        onOpenRouteNavigation = { navController.navigate(Routes.ROUTE) },
                        onOpenNearbyHazards = { navController.navigate(Routes.NEARBY) },
                        onOpenReportHazard = { navController.navigate(Routes.REPORT) },
                        onOpenProfile = { navController.navigate(Routes.PROFILE) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onRepeatLastAlert = viewModel::repeatLastAlert,
                        onTestVoice = viewModel::testVoiceAndVibration,
                        onSwitchToLogin = viewModel::exitGuestToSignIn
                    )
                }

                composable(Routes.LIVE) {
                    LiveDetectionScreen(
                        liveState = liveState,
                        modelState = modelState,
                        gpsState = gpsState,
                        nearbyHazards = nearbyState.hazards,
                        config = config,
                        detector = viewModel.detector,
                        onStartSession = viewModel::startDetectionSession,
                        onStopSession = viewModel::stopDetectionSession,
                        onFrameResult = viewModel::onDetectionFrame,
                        onPermissionsGranted = viewModel::startGpsIfPermitted,
                        onRepeatAlert = viewModel::repeatLastAlert,
                        onOpenModelSettings = { navController.navigate(Routes.SETTINGS) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.NEARBY) {
                    NearbyHazardsScreen(
                        nearbyState = nearbyState,
                        gpsState = gpsState,
                        radiusMeters = config.nearbyRadiusMeters,
                        onRefresh = { announce -> viewModel.refreshNearbyHazards(announceSummary = announce) },
                        onReadAllAloud = { viewModel.readNearbyHazardsAloud() },
                        onNextHazard = viewModel::announceNextNearbyHazard,
                        onClearCategoryFilter = viewModel::clearNearbyCategoryFilter,
                        onSpeakHazard = { hazard ->
                            viewModel.speakUrgent(
                                HazardSpeechFormatter.formatNearbyHazardAlert(
                                    hazard,
                                    gpsState.accuracyMeters
                                )
                            )
                        },
                        onVerifyHazard = viewModel::verifyHazard,
                        onOpenReportHazard = { navController.navigate(Routes.REPORT) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.ROUTE) {
                    RouteNavigationScreen(
                        routeState = routeState,
                        onStartGuidedWalk = { viewModel.startRouteNavigation(null) },
                        onStartDestinationGuidance = { query -> viewModel.startRouteNavigation(query) },
                        onStopNavigation = viewModel::stopRouteNavigation,
                        onRepeatInstruction = viewModel::repeatCurrentRouteInstruction,
                        onAnnounceRouteHazards = viewModel::announceRouteHazards,
                        onOpenLiveDetection = { navController.navigate(Routes.LIVE) },
                        onEnsureGpsStarted = viewModel::startGpsIfPermitted,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.REPORT) {
                    ReportHazardScreen(
                        categories = nearbyState.categories,
                        gpsState = gpsState,
                        reportState = reportState,
                        onSubmit = { cat, desc, sev, dir, dist ->
                            viewModel.submitCommunityReport(cat, desc, sev, dir, dist)
                        },
                        onClearMessages = viewModel::clearReportMessages,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.PROFILE) {
                    ProfileScreen(
                        authState = authState,
                        config = config,
                        serverUrl = serverUrl,
                        onReadProfileAloud = viewModel::announceUserProfile,
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onSignInClick = viewModel::exitGuestToSignIn,
                        onLogoutClick = viewModel::logout,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.SETTINGS) {
                    AccessibilitySettingsScreen(
                        config = config,
                        availableLanguageTags = availableLanguages,
                        offlineSpeechCapability = offlineSpeechCap,
                        modelState = modelState,
                        authState = authState,
                        serverUrl = serverUrl,
                        settingsMessage = settingsMessage,
                        onUpdateConfig = viewModel::updateAccessibilityConfig,
                        onImportOnnx = viewModel::importOnnxModel,
                        onClearImportedModel = viewModel::clearImportedModel,
                        onTestVoice = viewModel::testVoiceAndVibration,
                        onServerUrlChange = viewModel::updateServerUrl,
                        onTestServer = viewModel::testServerConnection,
                        onSignInClick = viewModel::exitGuestToSignIn,
                        onLogoutClick = viewModel::logout,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }

        VoiceCommandDock(
            listeningState = listeningState,
            dialogueState = dialogueState,
            offlineCapability = offlineSpeechCap,
            voiceBanner = voiceBanner,
            onStartListening = viewModel::startVoiceCommand,
            onStopListening = viewModel::stopVoiceCommand,
            onMicPermissionResult = viewModel::onMicrophonePermissionResult,
            onHelpClick = { viewModel.handleVoiceTranscript("help me") }
        )
    }
}
