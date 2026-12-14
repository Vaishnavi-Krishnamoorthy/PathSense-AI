package com.pathsense.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SettingsAccessibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pathsense.ai.accessibility.TtsStatus
import com.pathsense.ai.data.local.AccessibilityConfig
import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.GpsStatus
import com.pathsense.ai.data.model.ModelState
import com.pathsense.ai.ui.AuthUiState
import com.pathsense.ai.ui.components.AccessibleActionButton
import com.pathsense.ai.ui.components.AccessibleSecondaryButton
import com.pathsense.ai.ui.components.AccessibleSectionHeading
import com.pathsense.ai.ui.components.AccessibleStatusCard
import java.util.Locale

@Composable
fun HomeScreen(
    authState: AuthUiState,
    modelState: ModelState,
    gpsState: GpsState,
    ttsStatus: TtsStatus,
    nearbyCount: Int,
    lastSpokenText: String?,
    config: AccessibilityConfig,
    onStartDetection: () -> Unit,
    onOpenRouteNavigation: () -> Unit,
    onOpenNearbyHazards: () -> Unit,
    onOpenReportHazard: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onRepeatLastAlert: () -> Unit,
    onTestVoice: () -> Unit,
    onSwitchToLogin: () -> Unit
) {
    val modelSummary = when (modelState) {
        is ModelState.Loaded -> "AI Ready: ${modelState.sourceLabel} (${modelState.classNames.size} classes)"
        is ModelState.Missing -> "AI Model Missing: import Member 1's best.onnx in Settings"
        is ModelState.Error -> "AI Model Error: ${modelState.message}"
        ModelState.Uninitialized -> "AI Model Initializing"
    }

    val gpsSummary = when (gpsState.status) {
        GpsStatus.LOCKED -> String.format(
            Locale.US,
            "GPS Locked (%.5f, %.5f) • %d m accuracy",
            gpsState.latitude ?: 0.0,
            gpsState.longitude ?: 0.0,
            gpsState.accuracyMeters?.toInt() ?: 0
        )
        GpsStatus.SEARCHING -> "GPS Searching for satellite fix"
        GpsStatus.DISABLED -> "GPS Disabled: turn on device location"
        GpsStatus.PERMISSION_REQUIRED -> "GPS Permission needed for nearby alerts"
    }

    val accountSummary = when {
        authState.isAuthenticated && authState.currentUser != null ->
            "Signed in as ${authState.currentUser.displayName}"
        authState.isGuestMode -> "Offline Guest Mode (backend sync paused)"
        else -> "Not signed in"
    }

    val ttsSummary = when (ttsStatus) {
        TtsStatus.READY -> if (config.voiceGuidanceEnabled) {
            "Voice Alerts Active (${String.format(Locale.US, "%.2fx", config.speechRate)})"
        } else {
            "Voice Alerts Muted in Settings"
        }
        TtsStatus.INITIALIZING -> "Speech Engine Initializing"
        TtsStatus.UNAVAILABLE -> "Text-to-Speech Unavailable on this device"
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "PathSense AI",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = accountSummary,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AccessibleActionButton(
                label = "Start Hazard Detection",
                subtitle = "Opens live camera AI scanner with voice & haptic warnings",
                icon = Icons.Default.CameraAlt,
                minHeight = 94.dp,
                onClick = onStartDetection
            )

            AccessibleSectionHeading(text = "System Readiness")

            AccessibleStatusCard(
                borderColor = if (modelState is ModelState.Loaded) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.primary
                }
            ) {
                Text(
                    text = modelSummary,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                Text(
                    text = gpsSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = ttsSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!lastSpokenText.isNullOrBlank()) {
                    Text(
                        text = "Last alert: $lastSpokenText",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            AccessibleSectionHeading(text = "Navigation & Safety Tools")

            AccessibleSecondaryButton(
                label = "Start Route Navigation",
                subtitle = "Spoken turn-by-turn guidance and route hazard warnings",
                icon = Icons.Default.Navigation,
                onClick = onOpenRouteNavigation
            )

            AccessibleSecondaryButton(
                label = "Nearby Hazards ($nearbyCount)",
                subtitle = "Listen to and verify hazards near your GPS position",
                icon = Icons.Default.LocationOn,
                onClick = onOpenNearbyHazards
            )

            AccessibleSecondaryButton(
                label = "Report Community Hazard",
                subtitle = "Log pothole, blocked path, or construction at current GPS",
                icon = Icons.Default.AddLocationAlt,
                onClick = onOpenReportHazard
            )

            AccessibleSecondaryButton(
                label = "My Profile",
                subtitle = "Hear your account details and active accessibility settings",
                icon = Icons.Default.Person,
                onClick = onOpenProfile
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AccessibleSecondaryButton(
                    label = "Repeat Alert",
                    icon = Icons.Default.Replay,
                    minHeight = 64.dp,
                    onClick = onRepeatLastAlert,
                    modifier = Modifier.weight(1f)
                )
                AccessibleSecondaryButton(
                    label = "Test Voice",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    minHeight = 64.dp,
                    onClick = onTestVoice,
                    modifier = Modifier.weight(1f)
                )
            }

            AccessibleSecondaryButton(
                label = "Accessibility, ONNX Model & Server",
                subtitle = "Speech speed, contrast, confidence threshold, import .onnx",
                icon = Icons.Default.SettingsAccessibility,
                onClick = onOpenSettings
            )

            if (!authState.isAuthenticated) {
                AccessibleSecondaryButton(
                    label = "Sign In or Create Account",
                    subtitle = "Connect to FastAPI backend for community reports",
                    icon = Icons.Default.Warning,
                    onClick = onSwitchToLogin
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
