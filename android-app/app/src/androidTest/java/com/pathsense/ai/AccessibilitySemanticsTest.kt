package com.pathsense.ai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.pathsense.ai.accessibility.TtsStatus
import com.pathsense.ai.data.local.AccessibilityConfig
import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.ModelState
import com.pathsense.ai.ui.AuthUiState
import com.pathsense.ai.ui.components.VoiceCommandDock
import com.pathsense.ai.ui.screens.HomeScreen
import com.pathsense.ai.ui.theme.PathSenseTheme
import com.pathsense.ai.voice.DialogueState
import com.pathsense.ai.voice.OfflineSpeechCapability
import com.pathsense.ai.voice.VoiceListeningState
import org.junit.Rule
import org.junit.Test

class AccessibilitySemanticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homeScreenAndVoiceDock_exposeTalkBackLabelsAndControls() {
        composeRule.setContent {
            PathSenseTheme(ultraHighContrast = false, largeTextBoost = false) {
                HomeScreen(
                    authState = AuthUiState(isGuestMode = true),
                    modelState = ModelState.Missing("No model"),
                    gpsState = GpsState(),
                    ttsStatus = TtsStatus.READY,
                    nearbyCount = 0,
                    lastSpokenText = null,
                    config = AccessibilityConfig(),
                    onStartDetection = {},
                    onOpenRouteNavigation = {},
                    onOpenNearbyHazards = {},
                    onOpenReportHazard = {},
                    onOpenProfile = {},
                    onOpenSettings = {},
                    onRepeatLastAlert = {},
                    onTestVoice = {},
                    onSwitchToLogin = {}
                )
            }
        }

        composeRule.onNodeWithText("Start Hazard Detection").assertIsDisplayed()
        composeRule.onNodeWithText("Start Route Navigation").assertIsDisplayed()
    }

    @Test
    fun voiceCommandDock_exposesSpeakAndHelpAccessibilityDescriptions() {
        composeRule.setContent {
            PathSenseTheme(ultraHighContrast = true, largeTextBoost = true) {
                VoiceCommandDock(
                    listeningState = VoiceListeningState.Idle,
                    dialogueState = DialogueState.Idle,
                    offlineCapability = OfflineSpeechCapability.ON_DEVICE_AVAILABLE,
                    voiceBanner = null,
                    onStartListening = {},
                    onStopListening = {},
                    onMicPermissionResult = {},
                    onHelpClick = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            "Speak Command. Activates microphone for a voice command"
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "Help me. Speaks supported voice commands aloud"
        ).assertIsDisplayed()
    }
}
