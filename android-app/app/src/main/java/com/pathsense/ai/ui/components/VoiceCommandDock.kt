package com.pathsense.ai.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.pathsense.ai.ui.theme.PathSenseColors
import com.pathsense.ai.voice.DialogueState
import com.pathsense.ai.voice.OfflineSpeechCapability
import com.pathsense.ai.voice.VoiceListeningState

@Composable
fun VoiceCommandDock(
    listeningState: VoiceListeningState,
    dialogueState: DialogueState,
    offlineCapability: OfflineSpeechCapability,
    voiceBanner: String?,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onMicPermissionResult: (Boolean) -> Unit,
    onHelpClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onMicPermissionResult(granted)
    }

    val isListening = listeningState is VoiceListeningState.Listening
    val isProcessing = listeningState is VoiceListeningState.Processing

    val statusText = when (listeningState) {
        is VoiceListeningState.Listening -> if (listeningState.highBackgroundNoise) {
            "Listening (High noise detected) — speak clearly"
        } else {
            "Listening... speak your command"
        }
        VoiceListeningState.Processing -> "Processing speech..."
        VoiceListeningState.PermissionRequired -> "Microphone permission needed"
        is VoiceListeningState.Error -> listeningState.spokenMessage
        VoiceListeningState.Idle -> when (dialogueState) {
            DialogueState.AwaitingReportCategory -> "Say hazard category (e.g. pothole)"
            is DialogueState.AwaitingReportDescription -> "Describe the ${dialogueState.categorySlug}"
            is DialogueState.AwaitingReportConfirmation -> "Say Yes to submit or No to cancel"
            DialogueState.AwaitingEmergencyConfirmation -> "Say Confirm emergency or Cancel"
            DialogueState.AwaitingDestinationQuery -> "Say destination name or Cancel"
            DialogueState.Idle -> voiceBanner ?: when (offlineCapability) {
                OfflineSpeechCapability.ON_DEVICE_AVAILABLE -> "Voice ready (Offline STT supported) — tap Speak Command"
                OfflineSpeechCapability.SYSTEM_RECOGNIZER_WITH_OFFLINE_HINT -> "Voice ready — say 'Help me' or tap Speak Command"
                OfflineSpeechCapability.UNAVAILABLE -> "Speech service unavailable — TalkBack & buttons active"
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.5.dp,
            color = if (isListening) PathSenseColors.GreenSafe else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (listeningState is VoiceListeningState.Error) {
                    MaterialTheme.colorScheme.error
                } else if (isListening) {
                    PathSenseColors.GreenSafe
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (isListening) {
                            onStopListening()
                        } else {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                onStartListening()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    enabled = !isProcessing,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListening) PathSenseColors.DangerRed else MaterialTheme.colorScheme.primary,
                        contentColor = if (isListening) Color.Black else MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 60.dp)
                        .semantics {
                            role = Role.Button
                            contentDescription = if (isListening) {
                                "Stop voice listening"
                            } else {
                                "Speak Command. Activates microphone for a voice command"
                            }
                        }
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isListening -> "Stop Listening"
                            isProcessing -> "Processing..."
                            else -> "Speak Command"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onHelpClick,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .heightIn(min = 60.dp)
                        .semantics {
                            role = Role.Button
                            contentDescription = "Help me. Speaks supported voice commands aloud"
                        }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Help",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
