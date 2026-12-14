package com.pathsense.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.SettingsAccessibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pathsense.ai.data.local.AccessibilityConfig
import com.pathsense.ai.ui.AuthUiState
import com.pathsense.ai.ui.components.AccessibleActionButton
import com.pathsense.ai.ui.components.AccessibleSecondaryButton
import com.pathsense.ai.ui.components.AccessibleSectionHeading
import com.pathsense.ai.ui.components.AccessibleStatusCard
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    authState: AuthUiState,
    config: AccessibilityConfig,
    serverUrl: String,
    onReadProfileAloud: () -> Unit,
    onOpenSettings: () -> Unit,
    onSignInClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Profile") },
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AccessibleActionButton(
                label = "Read Profile Summary Aloud",
                subtitle = "Speaks your account and accessibility preferences",
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                onClick = onReadProfileAloud
            )

            AccessibleSectionHeading(text = "Account Status")

            AccessibleStatusCard {
                if (authState.isAuthenticated && authState.currentUser != null) {
                    Text(
                        text = authState.currentUser.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = authState.currentUser.email,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Status: Authenticated with PathSense backend ($serverUrl)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                } else {
                    Text(
                        text = "Offline Guest Mode",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "On-device AI camera detection, GPS, and offline voice commands are active. Sign in to submit or verify community hazard reports.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AccessibleSectionHeading(text = "Active Voice & Accessibility Profile")

            AccessibleStatusCard {
                Text(
                    text = "Voice Guidance: ${if (config.voiceGuidanceEnabled) "Enabled" else "Muted"}",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "Speech Speed: %.2fx • Volume: %d%% • Language: %s",
                        config.speechRate,
                        (config.speechVolume * 100).toInt(),
                        config.speechLanguageTag
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Nearby Alert Radius: ${config.nearbyRadiusMeters} m • Min Severity: ${config.minSeverity}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Offline STT Preference: ${if (config.preferOfflineSpeech) "Preferred" else "Standard"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AccessibleSecondaryButton(
                label = "Edit Accessibility & Voice Settings",
                icon = Icons.Default.SettingsAccessibility,
                onClick = onOpenSettings
            )

            if (authState.isAuthenticated) {
                AccessibleSecondaryButton(
                    label = "Sign Out",
                    icon = Icons.AutoMirrored.Filled.Logout,
                    onClick = onLogoutClick
                )
            } else {
                AccessibleActionButton(
                    label = "Sign In or Create Account",
                    icon = Icons.AutoMirrored.Filled.Login,
                    onClick = onSignInClick
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
