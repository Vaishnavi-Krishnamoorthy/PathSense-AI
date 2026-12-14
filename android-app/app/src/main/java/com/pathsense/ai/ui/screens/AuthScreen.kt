package com.pathsense.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pathsense.ai.ui.AuthUiState
import com.pathsense.ai.ui.components.AccessibleActionButton
import com.pathsense.ai.ui.components.AccessibleSecondaryButton
import com.pathsense.ai.ui.components.AccessibleStatusCard

@Composable
fun AuthScreen(
    authState: AuthUiState,
    serverUrl: String,
    onServerUrlChange: (String) -> Unit,
    onTestConnection: () -> Unit,
    onLogin: (email: String, password: String) -> Unit,
    onRegister: (email: String, displayName: String, password: String) -> Unit,
    onContinueOffline: () -> Unit
) {
    var isRegisterMode by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var showServerPanel by rememberSaveable { mutableStateOf(false) }
    var urlDraft by rememberSaveable(serverUrl) { mutableStateOf(serverUrl) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "PathSense AI",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = "Accessible sidewalk hazard assistant. Sign in to sync community hazards and preferences, or continue offline for on-device camera alerts.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilterChip(
                    selected = !isRegisterMode,
                    onClick = { isRegisterMode = false },
                    label = {
                        Text(
                            text = "Sign In",
                            style = MaterialTheme.typography.labelLarge
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .semantics { contentDescription = "Switch to Sign In tab" }
                )
                FilterChip(
                    selected = isRegisterMode,
                    onClick = { isRegisterMode = true },
                    label = {
                        Text(
                            text = "Create Account",
                            style = MaterialTheme.typography.labelLarge
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .semantics { contentDescription = "Switch to Create Account tab" }
                )
            }

            if (isRegisterMode) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name") },
                    placeholder = { Text("e.g. Alex Rivera") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Display Name input field" }
                )
            }

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email Address") },
                placeholder = { Text("name@example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Email Address input field" }
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = {
                    Text(
                        if (isRegisterMode) "Password (minimum 10 characters)" else "Password"
                    )
                },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (isRegisterMode) {
                            onRegister(email, displayName, password)
                        } else {
                            onLogin(email, password)
                        }
                    }
                ),
                trailingIcon = {
                    IconButton(
                        onClick = { showPassword = !showPassword },
                        modifier = Modifier.semantics {
                            contentDescription = if (showPassword) "Hide password" else "Show password"
                        }
                    ) {
                        Icon(
                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = null
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Password input field" }
            )

            if (!authState.errorMessage.isNullOrBlank()) {
                AccessibleStatusCard(borderColor = MaterialTheme.colorScheme.error) {
                    Text(
                        text = authState.errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                    )
                }
            } else if (!authState.statusMessage.isNullOrBlank()) {
                AccessibleStatusCard(borderColor = MaterialTheme.colorScheme.tertiary) {
                    Text(
                        text = authState.statusMessage,
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }

            if (authState.isLoading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.semantics { contentDescription = "Connecting to server" }
                    )
                }
            }

            if (isRegisterMode) {
                AccessibleActionButton(
                    label = "Create Account & Sign In",
                    subtitle = "Registers via FastAPI backend and logs in",
                    icon = Icons.Default.PersonAdd,
                    enabled = !authState.isLoading,
                    onClick = { onRegister(email, displayName, password) }
                )
            } else {
                AccessibleActionButton(
                    label = "Sign In",
                    subtitle = "Authenticate with your PathSense account",
                    icon = Icons.AutoMirrored.Filled.Login,
                    enabled = !authState.isLoading,
                    onClick = { onLogin(email, password) }
                )
            }

            AccessibleSecondaryButton(
                label = "Continue Offline (Local AI & GPS)",
                subtitle = "Use camera detection, TTS, and GPS without backend login",
                icon = Icons.Default.WifiOff,
                onClick = onContinueOffline
            )

            TextButton(
                onClick = { showServerPanel = !showServerPanel },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (showServerPanel) "Hide Backend Server Settings" else "Configure Backend Server URL",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (showServerPanel) {
                AccessibleStatusCard {
                    Text(
                        text = "FastAPI Server Address",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() }
                    )
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text("Server Base URL") },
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
                            label = { Text("USB adb (127.0.0.1)") }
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
                        label = "Save & Test Backend Health",
                        icon = Icons.Default.CloudDone,
                        onClick = {
                            onServerUrlChange(urlDraft)
                            onTestConnection()
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
