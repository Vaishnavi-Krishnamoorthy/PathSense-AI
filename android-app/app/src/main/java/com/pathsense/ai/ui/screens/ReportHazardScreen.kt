package com.pathsense.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.GpsStatus
import com.pathsense.ai.data.model.HazardCategoryRead
import com.pathsense.ai.ui.ReportUiState
import com.pathsense.ai.ui.components.AccessibleActionButton
import com.pathsense.ai.ui.components.AccessibleSectionHeading
import com.pathsense.ai.ui.components.AccessibleStatusCard
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReportHazardScreen(
    categories: List<HazardCategoryRead>,
    gpsState: GpsState,
    reportState: ReportUiState,
    onSubmit: (
        categorySlug: String,
        description: String,
        severity: String,
        direction: String,
        distanceCategory: String
    ) -> Unit,
    onClearMessages: () -> Unit,
    onBack: () -> Unit
) {
    var selectedCategory by rememberSaveable { mutableStateOf(reportState.prefilledCategory.ifBlank { categories.firstOrNull()?.slug ?: "pothole" }) }
    var selectedSeverity by rememberSaveable { mutableStateOf("HIGH") }
    var selectedDirection by rememberSaveable { mutableStateOf("center") }
    var selectedDistance by rememberSaveable { mutableStateOf("near") }
    var description by rememberSaveable { mutableStateOf(reportState.prefilledDescription) }

    LaunchedEffect(reportState.prefilledCategory, reportState.prefilledDescription) {
        if (reportState.prefilledCategory.isNotBlank()) {
            selectedCategory = reportState.prefilledCategory
        }
        if (reportState.prefilledDescription.isNotBlank()) {
            description = reportState.prefilledDescription
        }
    }

    DisposableEffect(Unit) {
        onDispose { onClearMessages() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Report Hazard") },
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
            AccessibleStatusCard(
                borderColor = if (gpsState.status == GpsStatus.LOCKED) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.error
                }
            ) {
                Text(
                    text = if (gpsState.hasFix) {
                        String.format(
                            Locale.US,
                            "GPS Coordinates: %.5f, %.5f",
                            gpsState.latitude ?: 0.0,
                            gpsState.longitude ?: 0.0
                        )
                    } else {
                        "Waiting for GPS lock before submitting report."
                    },
                    style = MaterialTheme.typography.bodyLarge
                )
            }

            AccessibleSectionHeading(text = "Hazard Category")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat.slug,
                        onClick = { selectedCategory = cat.slug },
                        label = { Text(cat.name) }
                    )
                }
            }

            AccessibleSectionHeading(text = "Severity")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("LOW", "MEDIUM", "HIGH", "CRITICAL").forEach { sev ->
                    FilterChip(
                        selected = selectedSeverity == sev,
                        onClick = { selectedSeverity = sev },
                        label = { Text(sev) }
                    )
                }
            }

            AccessibleSectionHeading(text = "Direction")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("left" to "Left", "center" to "Ahead", "right" to "Right").forEach { (wire, label) ->
                    FilterChip(
                        selected = selectedDirection == wire,
                        onClick = { selectedDirection = wire },
                        label = { Text(label) }
                    )
                }
            }

            AccessibleSectionHeading(text = "Distance Estimate")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("near" to "Near", "medium" to "Medium", "far" to "Far").forEach { (wire, label) ->
                    FilterChip(
                        selected = selectedDistance == wire,
                        onClick = { selectedDistance = wire },
                        label = { Text(label) }
                    )
                }
            }

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Hazard Description (min 5 characters)") },
                placeholder = { Text("e.g. Deep pothole blocking pedestrian curb") },
                minLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Hazard description input" }
            )

            if (!reportState.errorMessage.isNullOrBlank()) {
                AccessibleStatusCard(borderColor = MaterialTheme.colorScheme.error) {
                    Text(
                        text = reportState.errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                    )
                }
            }

            if (!reportState.successMessage.isNullOrBlank()) {
                AccessibleStatusCard(borderColor = MaterialTheme.colorScheme.tertiary) {
                    Text(
                        text = reportState.successMessage,
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }

            AccessibleActionButton(
                label = if (reportState.isSubmitting) "Submitting Report..." else "Submit Community Report",
                icon = Icons.AutoMirrored.Filled.Send,
                enabled = !reportState.isSubmitting,
                onClick = {
                    onSubmit(
                        selectedCategory,
                        description,
                        selectedSeverity,
                        selectedDirection,
                        selectedDistance
                    )
                }
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
