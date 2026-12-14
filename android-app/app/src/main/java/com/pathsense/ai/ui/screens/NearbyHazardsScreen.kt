package com.pathsense.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pathsense.ai.ai.HazardSpeechFormatter
import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.GpsStatus
import com.pathsense.ai.data.model.HazardRead
import com.pathsense.ai.data.model.HazardSeverity
import com.pathsense.ai.ui.NearbyUiState
import com.pathsense.ai.ui.components.AccessibleActionButton
import com.pathsense.ai.ui.components.AccessibleSecondaryButton
import com.pathsense.ai.ui.components.AccessibleStatusCard
import com.pathsense.ai.ui.theme.PathSenseColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyHazardsScreen(
    nearbyState: NearbyUiState,
    gpsState: GpsState,
    radiusMeters: Int,
    onRefresh: (announce: Boolean) -> Unit,
    onReadAllAloud: () -> Unit,
    onNextHazard: () -> Unit,
    onClearCategoryFilter: () -> Unit,
    onSpeakHazard: (HazardRead) -> Unit,
    onVerifyHazard: (hazardId: String, vote: String) -> Unit,
    onOpenReportHazard: () -> Unit,
    onBack: () -> Unit
) {
    LaunchedEffect(gpsState.hasFix) {
        if (gpsState.hasFix) {
            onRefresh(false)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nearby Hazards (${radiusMeters}m)") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = "Back to Home" }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onRefresh(true) },
                        modifier = Modifier.semantics {
                            contentDescription = "Refresh nearby hazards and announce"
                        }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AccessibleActionButton(
                        label = "Read Aloud",
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        minHeight = 60.dp,
                        onClick = onReadAllAloud,
                        modifier = Modifier.weight(1f)
                    )
                    AccessibleSecondaryButton(
                        label = "Next Hazard",
                        icon = Icons.AutoMirrored.Filled.NavigateNext,
                        minHeight = 60.dp,
                        onClick = onNextHazard,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (!nearbyState.selectedCategoryFilter.isNullOrBlank()) {
                item {
                    AssistChip(
                        onClick = onClearCategoryFilter,
                        label = {
                            Text("Filtered by: ${HazardSpeechFormatter.formatReadableClass(nearbyState.selectedCategoryFilter)} (Tap to clear)")
                        },
                        trailingIcon = {
                            Icon(Icons.Default.Clear, contentDescription = "Clear category filter")
                        }
                    )
                }
            }

            item {
                AccessibleSecondaryButton(
                    label = "Report New Hazard Here",
                    icon = Icons.Default.AddLocationAlt,
                    onClick = onOpenReportHazard
                )
            }

            if (gpsState.status != GpsStatus.LOCKED) {
                item {
                    AccessibleStatusCard(borderColor = MaterialTheme.colorScheme.primary) {
                        Text(
                            text = when (gpsState.status) {
                                GpsStatus.PERMISSION_REQUIRED -> "Location permission required to search nearby hazards."
                                GpsStatus.DISABLED -> "Device GPS is off. Enable location services."
                                GpsStatus.SEARCHING -> "Acquiring GPS coordinates..."
                                GpsStatus.LOCKED -> ""
                            },
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }

            if (!nearbyState.errorMessage.isNullOrBlank()) {
                item {
                    AccessibleStatusCard(borderColor = MaterialTheme.colorScheme.error) {
                        Text(
                            text = nearbyState.errorMessage,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
            }

            if (nearbyState.isLoading) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (!nearbyState.isLoading && nearbyState.hazards.isEmpty()) {
                item {
                    AccessibleStatusCard {
                        Text(
                            text = "No active hazards found within $radiusMeters meters.",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }

            itemsIndexed(nearbyState.hazards, key = { _, item -> item.id }) { index, hazard ->
                val isSelected = index == nearbyState.currentIndex
                val sev = HazardSeverity.fromWire(hazard.severity)
                val border = when {
                    isSelected -> PathSenseColors.GreenSafe
                    sev == HazardSeverity.CRITICAL || sev == HazardSeverity.HIGH -> PathSenseColors.DangerRed
                    sev == HazardSeverity.MEDIUM -> PathSenseColors.AmberPrimary
                    else -> PathSenseColors.CyanAccent
                }
                val distanceLabel = hazard.distanceM?.roundToInt()?.let { "${it}m away" } ?: "Distance unavailable"

                AccessibleStatusCard(borderColor = border) {
                    Text(
                        text = "${HazardSpeechFormatter.formatReadableClass(hazard.category)} • $distanceLabel",
                        style = MaterialTheme.typography.titleMedium,
                        color = border,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = hazard.description,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = "Severity: ${hazard.severity} • Verification: ${hazard.verificationStatus}" +
                            (hazard.direction?.let { " • Direction: $it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSpeakHazard(hazard) },
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = "Listen to hazard details" }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                            Text(" Speak", modifier = Modifier.padding(start = 4.dp))
                        }
                        Button(
                            onClick = { onVerifyHazard(hazard.id, "verified") },
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = "Confirm hazard exists" }
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null)
                            Text(" Confirm", modifier = Modifier.padding(start = 4.dp))
                        }
                        OutlinedButton(
                            onClick = { onVerifyHazard(hazard.id, "resolved") },
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = "Mark hazard resolved" }
                        ) {
                            Text("Cleared")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
