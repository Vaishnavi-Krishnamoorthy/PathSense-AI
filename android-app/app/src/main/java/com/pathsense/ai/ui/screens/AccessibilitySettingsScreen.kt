package com.pathsense.ai.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pathsense.ai.data.local.AccessibilityConfig
import com.pathsense.ai.data.model.ModelState
import com.pathsense.ai.ui.AuthUiState
import com.pathsense.ai.ui.components.AccessibleActionButton
import com.pathsense.ai.ui.components.AccessibleSecondaryButton
import com.pathsense.ai.ui.components.AccessibleSectionHeading
import com.pathsense.ai.ui.components.AccessibleStatusCard
import com.pathsense.ai.ui.components.AccessibleToggleRow
import com.pathsense.ai.voice.OfflineSpeechCapability
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccessibilitySettingsScreen(
    config: AccessibilityConfig,
    availableLanguageTags: List<String>,
    offlineSpeechCapability: OfflineSpeechCapability,
    modelState: ModelState,
    authState: AuthUiState,
    serverUrl: String,
    settingsMessage: String?,
    onUpdateConfig: (syncBackend: Boolean, (AccessibilityConfig) -> AccessibilityConfig) -> Unit,
    onImportOnnx: (Uri) -> Unit,
    onClearImportedModel: () -> Unit,
    onTestVoice: () -> Unit,
    onServerUrlChange: (String) -> Unit,
    onTestServer: () -> Unit,
    onSignInClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onBack: () -> Unit
) {
    var urlDraft by rememberSaveable(serverUrl) { mutableStateOf(serverUrl) }

    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportOnnx(uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Accessibility & Settings") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = "Back to Home" }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!settingsMessage.isNullOrBlank()) {
                AccessibleStatusCard(borderColor = MaterialTheme.colorScheme.secondary) {
                    Text(
                        text = settingsMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }

            AccessibleSectionHeading(text = "Voice & Screen-Reader Controls")

            AccessibleToggleRow(
                title = "Voice Guidance Alerts",
                subtitle = "Speak prioritized obstacle and nearby GPS alerts aloud",
                checked = config.voiceGuidanceEnabled,
                onCheckedChange = { enabled ->
                    onUpdateConfig(true) { it.copy(voiceGuidanceEnabled = enabled) }
                }
            )

            AccessibleToggleRow(
                title = "Haptic Vibration Alerts",
                subtitle = "Double pulse for urgent hazards ahead",
                checked = config.vibrationEnabled,
                onCheckedChange = { enabled ->
                    onUpdateConfig(false) { it.copy(vibrationEnabled = enabled) }
                }
            )

            AccessibleToggleRow(
                title = "Coordinate with TalkBack",
                subtitle = "Avoid speaking duplicate UI hints when TalkBack is exploring",
                checked = config.coordinateWithTalkBack,
                onCheckedChange = { enabled ->
                    onUpdateConfig(false) { it.copy(coordinateWithTalkBack = enabled) }
                }
            )

            AccessibleToggleRow(
                title = "Voice Screen & Navigation Hints",
                subtitle = "Announces welcome prompt and arrival guidance when switching screens",
                checked = config.voiceNavigationHintsEnabled,
                onCheckedChange = { enabled ->
                    onUpdateConfig(false) { it.copy(voiceNavigationHintsEnabled = enabled) }
                }
            )

            AccessibleToggleRow(
                title = "Prefer Offline Speech Recognition",
                subtitle = when (offlineSpeechCapability) {
                    OfflineSpeechCapability.ON_DEVICE_AVAILABLE ->
                        "On-device offline recognizer is available for privacy & offline commands"
                    OfflineSpeechCapability.SYSTEM_RECOGNIZER_WITH_OFFLINE_HINT ->
                        "Requests offline speech pack from system recognizer when installed"
                    OfflineSpeechCapability.UNAVAILABLE ->
                        "No speech recognition service detected on this device"
                },
                checked = config.preferOfflineSpeech,
                onCheckedChange = { enabled ->
                    onUpdateConfig(false) { it.copy(preferOfflineSpeech = enabled) }
                }
            )

            AccessibleStatusCard {
                Text(
                    text = String.format(Locale.US, "Speech Speed: %.2fx", config.speechRate),
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(
                    value = config.speechRate,
                    onValueChange = { rate ->
                        onUpdateConfig(false) { it.copy(speechRate = rate) }
                    },
                    valueRange = 0.8f..1.6f,
                    modifier = Modifier.semantics { contentDescription = "Speech Speed slider" }
                )
                Text(
                    text = "Speech Volume: ${(config.speechVolume * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(
                    value = config.speechVolume,
                    onValueChange = { vol ->
                        onUpdateConfig(false) { it.copy(speechVolume = vol) }
                    },
                    valueRange = 0.2f..1.0f,
                    modifier = Modifier.semantics { contentDescription = "Speech Volume slider" }
                )
                Text(
                    text = String.format(Locale.US, "Speech Pitch: %.2f", config.speechPitch),
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(
                    value = config.speechPitch,
                    onValueChange = { pitch ->
                        onUpdateConfig(false) { it.copy(speechPitch = pitch) }
                    },
                    valueRange = 0.8f..1.4f,
                    modifier = Modifier.semantics { contentDescription = "Speech Pitch slider" }
                )
                Text(
                    text = "Speech Language: ${config.speechLanguageTag}",
                    style = MaterialTheme.typography.titleMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableLanguageTags.forEach { tag ->
                        FilterChip(
                            selected = config.speechLanguageTag == tag,
                            onClick = {
                                onUpdateConfig(false) { it.copy(speechLanguageTag = tag) }
                            },
                            label = { Text(tag) }
                        )
                    }
                }
                AccessibleSecondaryButton(
                    label = "Test Voice & Vibration",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    minHeight = 54.dp,
                    onClick = onTestVoice
                )
            }

            AccessibleSectionHeading(text = "Visual Accessibility")

            AccessibleToggleRow(
                title = "Ultra High-Contrast Theme",
                subtitle = "Pure black background with yellow & white accents",
                checked = config.ultraHighContrast,
                onCheckedChange = { enabled ->
                    onUpdateConfig(false) { it.copy(ultraHighContrast = enabled) }
                }
            )

            AccessibleToggleRow(
                title = "Large Text Scale Boost",
                subtitle = "Increases text size across all buttons and alerts",
                checked = config.largeTextBoost,
                onCheckedChange = { enabled ->
                    onUpdateConfig(false) { it.copy(largeTextBoost = enabled) }
                }
            )

            AccessibleSectionHeading(text = "ONNX Model (Member 1 Integration)")

            AccessibleStatusCard(
                borderColor = if (modelState is ModelState.Loaded) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.primary
                }
            ) {
                Text(
                    text = when (modelState) {
                        is ModelState.Loaded ->
                            "Loaded: ${modelState.sourceLabel}\nInput: [1, 3, ${modelState.inputSize}, ${modelState.inputSize}] • EP: ${if (modelState.usingNnapi) "NNAPI" else "CPU"}\nClasses: ${modelState.classNames.joinToString(", ")}"
                        is ModelState.Missing -> modelState.reason
                        is ModelState.Error -> modelState.message
                        ModelState.Uninitialized -> "Initializing ONNX Runtime..."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                AccessibleActionButton(
                    label = "Import Member 1 ONNX Model (.onnx)",
                    subtitle = "Select exported best.onnx from phone storage",
                    icon = Icons.Default.FolderOpen,
                    minHeight = 60.dp,
                    onClick = { modelPicker.launch(arrayOf("*/*")) }
                )
                if (modelState is ModelState.Loaded && modelState.sourceLabel.startsWith("Imported:")) {
                    AccessibleSecondaryButton(
                        label = "Remove Imported Model",
                        icon = Icons.Default.Delete,
                        minHeight = 54.dp,
                        onClick = onClearImportedModel
                    )
                }
            }

            AccessibleToggleRow(
                title = "NNAPI Hardware Acceleration",
                subtitle = "Enable only after verifying parity on your device (CPU is default)",
                checked = config.useNnapi,
                onCheckedChange = { enabled ->
                    onUpdateConfig(false) { it.copy(useNnapi = enabled) }
                }
            )

            AccessibleStatusCard {
                Text(
                    text = "AI Confidence Threshold: ${(config.confidenceThreshold * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(
                    value = config.confidenceThreshold,
                    onValueChange = { c ->
                        onUpdateConfig(false) { it.copy(confidenceThreshold = c) }
                    },
                    valueRange = 0.25f..0.70f,
                    modifier = Modifier.semantics { contentDescription = "AI Confidence Threshold slider" }
                )
                Text(
                    text = "Alert Repeat Cooldown: ${config.alertCooldownSeconds} seconds",
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(
                    value = config.alertCooldownSeconds.toFloat(),
                    onValueChange = { sec ->
                        onUpdateConfig(false) { it.copy(alertCooldownSeconds = sec.toInt()) }
                    },
                    valueRange = 2f..10f,
                    steps = 7,
                    modifier = Modifier.semantics { contentDescription = "Alert cooldown slider" }
                )
            }

            AccessibleSectionHeading(text = "Nearby GPS & Backend Preferences")

            AccessibleStatusCard {
                Text(
                    text = "Nearby Hazard Radius: ${config.nearbyRadiusMeters} m",
                    style = MaterialTheme.typography.titleMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100, 300, 500, 1000, 2000).forEach { r ->
                        FilterChip(
                            selected = config.nearbyRadiusMeters == r,
                            onClick = {
                                onUpdateConfig(true) { it.copy(nearbyRadiusMeters = r) }
                            },
                            label = { Text("${r}m") }
                        )
                    }
                }
                Text(
                    text = "Minimum Nearby Severity: ${config.minSeverity}",
                    style = MaterialTheme.typography.titleMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("LOW", "MEDIUM", "HIGH", "CRITICAL").forEach { sev ->
                        FilterChip(
                            selected = config.minSeverity == sev,
                            onClick = {
                                onUpdateConfig(true) { it.copy(minSeverity = sev) }
                            },
                            label = { Text(sev) }
                        )
                    }
                }
            }

            AccessibleToggleRow(
                title = "Send AI Detections to Backend",
                subtitle = "Logs real ONNX detections with GPS to /api/ai/detections when signed in",
                checked = config.shareAiTelemetry,
                onCheckedChange = { enabled ->
                    onUpdateConfig(false) { it.copy(shareAiTelemetry = enabled) }
                }
            )

            AccessibleSectionHeading(text = "FastAPI Server & Account")

            AccessibleStatusCard {
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    label = { Text("Backend Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = urlDraft.contains("127.0.0.1"),
                        onClick = {
                            urlDraft = "http://127.0.0.1:8000/"
                            onServerUrlChange(urlDraft)
                        },
                        label = { Text("USB (127.0.0.1)") }
                    )
                    FilterChip(
                        selected = urlDraft.contains("10.0.2.2"),
                        onClick = {
                            urlDraft = "http://10.0.2.2:8000/"
                            onServerUrlChange(urlDraft)
                        },
                        label = { Text("Emulator (10.0.2.2)") }
                    )
                }
                AccessibleSecondaryButton(
                    label = "Save URL & Test Health",
                    icon = Icons.Default.CloudDone,
                    minHeight = 54.dp,
                    onClick = {
                        onServerUrlChange(urlDraft)
                        onTestServer()
                    }
                )
            }

            if (authState.isAuthenticated) {
                AccessibleSecondaryButton(
                    label = "Sign Out (${authState.currentUser?.displayName ?: "Account"})",
                    icon = Icons.AutoMirrored.Filled.Logout,
                    onClick = onLogoutClick
                )
            } else {
                AccessibleActionButton(
                    label = "Sign In or Create Account",
                    onClick = onSignInClick
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
