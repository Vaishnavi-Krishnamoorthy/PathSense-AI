package com.pathsense.ai.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.pathsense.ai.ui.MainViewModel
import com.pathsense.ai.ui.screens.AccessibilitySettingsScreen
import com.pathsense.ai.ui.screens.AuthScreen
import com.pathsense.ai.ui.screens.HomeScreen
import com.pathsense.ai.ui.screens.LiveDetectionScreen
import com.pathsense.ai.ui.screens.NearbyHazardsScreen
import com.pathsense.ai.ui.screens.ReportHazardScreen

object Routes {
    const val AUTH = "auth"
    const val HOME = "home"
    const val LIVE = "live"
    const val NEARBY = "nearby"
    const val REPORT = "report"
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
    val serverUrl by viewModel.serverUrlInput.collectAsStateWithLifecycle()
    val settingsMessage by viewModel.settingsMessage.collectAsStateWithLifecycle()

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
                onOpenNearbyHazards = { navController.navigate(Routes.NEARBY) },
                onOpenReportHazard = { navController.navigate(Routes.REPORT) },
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
                onRefresh = viewModel::refreshNearbyHazards,
                onReadAllAloud = { viewModel.readNearbyHazardsAloud() },
                onSpeakHazard = { hazard ->
                    viewModel.speakUrgent(
                        com.pathsense.ai.ai.HazardSpeechFormatter.formatNearbyHazardAlert(hazard)
                    )
                },
                onVerifyHazard = viewModel::verifyHazard,
                onOpenReportHazard = { navController.navigate(Routes.REPORT) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.REPORT) {
            ReportHazardScreen(
                categories = nearbyState.categories,
                gpsState = gpsState,
                reportState = reportState,
                onSubmit = viewModel::submitCommunityReport,
                onClearMessages = viewModel::clearReportMessages,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.SETTINGS) {
            AccessibilitySettingsScreen(
                config = config,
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
