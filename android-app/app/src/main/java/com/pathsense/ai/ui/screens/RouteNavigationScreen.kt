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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pathsense.ai.ai.HazardSpeechFormatter
import com.pathsense.ai.data.model.GpsStatus
import com.pathsense.ai.navigation.RouteGuidanceState
import com.pathsense.ai.navigation.RouteNavigationEngine
import com.pathsense.ai.ui.components.AccessibleActionButton
import com.pathsense.ai.ui.components.AccessibleSecondaryButton
import com.pathsense.ai.ui.components.AccessibleSectionHeading
import com.pathsense.ai.ui.components.AccessibleStatusCard
import com.pathsense.ai.ui.theme.PathSenseColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteNavigationScreen(
    routeState: RouteGuidanceState,
    onStartGuidedWalk: () -> Unit,
    onStartDestinationGuidance: (String) -> Unit,
    onStopNavigation: () -> Unit,
    onRepeatInstruction: () -> Unit,
    onAnnounceRouteHazards: () -> Unit,
    onOpenLiveDetection: () -> Unit,
    onEnsureGpsStarted: () -> Unit,
    onBack: () -> Unit
) {
    var destinationInput by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        onEnsureGpsStarted()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Accessible Route Guidance") },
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
            AccessibleStatusCard(
                borderColor = if (routeState.isActive) PathSenseColors.GreenSafe else MaterialTheme.colorScheme.outline
            ) {
                Text(
                    text = routeState.currentInstruction,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (routeState.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                )

                if (routeState.distanceToNextMeters != null) {
                    Text(
                        text = "Distance remaining: ${routeState.distanceToNextMeters.roundToInt()} meters",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }

                val headingLabel = routeState.currentHeadingDegrees?.let {
                    "${RouteNavigationEngine.cardinalDirection(it.toDouble())} (${it.roundToInt()}°)"
                } ?: "Compass unavailable"

                val gpsLabel = when (routeState.gpsStatus) {
                    GpsStatus.LOCKED -> "GPS Locked (${routeState.gpsAccuracyMeters?.roundToInt() ?: 0}m accuracy)"
                    GpsStatus.SEARCHING -> "Searching for GPS"
                    GpsStatus.DISABLED -> "GPS Disabled"
                    GpsStatus.PERMISSION_REQUIRED -> "Location Permission Required"
                }

                Text(
                    text = "$gpsLabel • Heading: $headingLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!routeState.gpsWarning.isNullOrBlank()) {
                    Text(
                        text = routeState.gpsWarning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            AccessibleStatusCard(borderColor = PathSenseColors.WarningOrange) {
                Text(
                    text = routeState.safetyDisclaimer,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PathSenseColors.WarningOrange
                )
            }

            AccessibleSectionHeading(text = "Destination or Guided Walk")

            OutlinedTextField(
                value = destinationInput,
                onValueChange = { destinationInput = it },
                label = { Text("Destination (address or 'lat, lon')") },
                placeholder = { Text("e.g. City Library or 12.9716, 77.5946") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Destination address or coordinates input" }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AccessibleActionButton(
                    label = "Navigate Here",
                    icon = Icons.Default.Navigation,
                    minHeight = 62.dp,
                    onClick = { onStartDestinationGuidance(destinationInput) },
                    modifier = Modifier.weight(1f)
                )
                AccessibleSecondaryButton(
                    label = "Guided Walk",
                    icon = Icons.Default.DirectionsWalk,
                    minHeight = 62.dp,
                    onClick = onStartGuidedWalk,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AccessibleSecondaryButton(
                    label = "Repeat Step",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    minHeight = 58.dp,
                    onClick = onRepeatInstruction,
                    modifier = Modifier.weight(1f)
                )
                AccessibleSecondaryButton(
                    label = "Route Hazards (${routeState.routeHazards.size})",
                    icon = Icons.Default.Warning,
                    minHeight = 58.dp,
                    onClick = onAnnounceRouteHazards,
                    modifier = Modifier.weight(1f)
                )
            }

            AccessibleActionButton(
                label = "Open Camera Hazard Scanner",
                subtitle = "Run live AI detection while walking",
                icon = Icons.Default.CameraAlt,
                onClick = onOpenLiveDetection
            )

            if (routeState.isActive) {
                AccessibleActionButton(
                    label = "Stop Navigation",
                    icon = Icons.Default.Stop,
                    containerColor = PathSenseColors.DangerRed,
                    contentColor = Color.Black,
                    onClick = onStopNavigation
                )
            }

            if (routeState.routeHazards.isNotEmpty()) {
                AccessibleSectionHeading(text = "Hazards Along Route")
                routeState.routeHazards.take(5).forEach { hazard ->
                    AccessibleStatusCard(borderColor = PathSenseColors.DangerRed) {
                        Text(
                            text = HazardSpeechFormatter.formatNearbyHazardAlert(
                                hazard,
                                routeState.gpsAccuracyMeters
                            ),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = hazard.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
