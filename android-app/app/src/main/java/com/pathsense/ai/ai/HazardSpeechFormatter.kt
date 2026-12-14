package com.pathsense.ai.ai

import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.HazardDirection
import com.pathsense.ai.data.model.HazardRead
import com.pathsense.ai.data.model.HazardSeverity
import kotlin.math.roundToInt

object HazardSpeechFormatter {

    /**
     * Converts a detected hazard into a short, unambiguous pedestrian audio alert.
     * Includes exact required phrases:
     * - "Obstacle ahead."
     * - "Motorcycle on your right."
     * - "Pothole detected ahead."
     * - "Path blocked on your left."
     * - "Step down ahead."
     */
    fun formatDetectionAlert(hazard: DetectedHazard): String {
        val dirPhrase = hazard.direction.spokenPhrase
        return when (hazard.className) {
            "other_sidewalk_obstacle" -> when (hazard.direction) {
                HazardDirection.CENTER -> "Obstacle ahead."
                HazardDirection.LEFT -> "Obstacle on your left."
                HazardDirection.RIGHT -> "Obstacle on your right."
            }
            "parked_motorcycle" -> when (hazard.direction) {
                HazardDirection.RIGHT -> "Motorcycle on your right."
                HazardDirection.LEFT -> "Motorcycle on your left."
                HazardDirection.CENTER -> "Motorcycle ahead."
            }
            "pothole" -> when (hazard.direction) {
                HazardDirection.CENTER -> "Pothole detected ahead."
                HazardDirection.LEFT -> "Pothole detected on your left."
                HazardDirection.RIGHT -> "Pothole detected on your right."
            }
            "construction_barrier" -> when (hazard.direction) {
                HazardDirection.LEFT -> "Path blocked on your left."
                HazardDirection.RIGHT -> "Path blocked on your right."
                HazardDirection.CENTER -> "Path blocked ahead."
            }
            "stairs" -> when (hazard.direction) {
                HazardDirection.CENTER -> "Step down ahead."
                HazardDirection.LEFT -> "Step down on your left."
                HazardDirection.RIGHT -> "Step down on your right."
            }
            "open_manhole" -> "Open manhole $dirPhrase."
            "broken_pavement" -> "Broken pavement $dirPhrase."
            else -> "Obstacle $dirPhrase."
        }
    }

    /**
     * Voice-first advisory phrasing emphasizing severity & safe caution for blind pedestrians.
     */
    fun formatAdvisoryDetectionAlert(hazard: DetectedHazard): String {
        val base = formatDetectionAlert(hazard)
        return when {
            hazard.severity == HazardSeverity.CRITICAL ->
                "High-severity hazard detected. $base Please stop and check carefully."
            hazard.severity == HazardSeverity.HIGH ->
                "Warning! $base"
            hazard.className == "other_sidewalk_obstacle" && hazard.direction == HazardDirection.CENTER ->
                "Obstacle detected. Please proceed carefully."
            else -> base
        }
    }

    fun formatReadableClass(className: String): String {
        return when (className) {
            "open_manhole" -> "Open Manhole"
            "pothole" -> "Pothole"
            "broken_pavement" -> "Broken Pavement"
            "parked_motorcycle" -> "Parked Motorcycle"
            "construction_barrier" -> "Construction Barrier"
            "stairs" -> "Stairs / Step Down"
            "other_sidewalk_obstacle" -> "Sidewalk Obstacle"
            "blocked_path" -> "Blocked Path"
            "uneven_surface" -> "Uneven Surface"
            else -> className.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
    }

    fun formatNearbyHazardAlert(
        hazard: HazardRead,
        gpsAccuracyMeters: Float? = null
    ): String {
        val name = formatReadableClass(hazard.category).lowercase()
        val reliableGps = gpsAccuracyMeters == null || gpsAccuracyMeters <= 50f
        val dist = when {
            hazard.distanceM == null -> "distance unavailable"
            reliableGps -> "${hazard.distanceM.roundToInt()} meters away"
            else -> "approximate distance ${hazard.distanceM.roundToInt()} meters"
        }
        val dir = if (reliableGps) {
            hazard.direction?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
        } else {
            ""
        }
        val severityLabel = hazard.severity.lowercase()
        val prefix = if (HazardSeverity.fromWire(hazard.severity).rank >= HazardSeverity.HIGH.rank) {
            "High-severity nearby hazard"
        } else {
            "Nearby hazard"
        }
        return "$prefix: $name, severity $severityLabel$dir, $dist."
    }
}
