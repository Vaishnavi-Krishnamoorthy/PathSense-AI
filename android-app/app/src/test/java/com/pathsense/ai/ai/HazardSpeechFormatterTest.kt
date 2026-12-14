package com.pathsense.ai.ai

import com.pathsense.ai.data.model.BoundingBox
import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.HazardDirection
import com.pathsense.ai.data.model.HazardRead
import com.pathsense.ai.data.model.HazardSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HazardSpeechFormatterTest {

    private fun sampleHazard(className: String, direction: HazardDirection) = DetectedHazard(
        className = className,
        confidence = 0.85f,
        bbox = BoundingBox(10f, 10f, 100f, 100f),
        direction = direction,
        severity = HazardSeverity.HIGH,
        heightFraction = 0.35f
    )

    @Test
    fun requiredFiveAudioAlerts_matchSpecificationVerbatim() {
        assertEquals(
            "Obstacle ahead.",
            HazardSpeechFormatter.formatDetectionAlert(
                sampleHazard("other_sidewalk_obstacle", HazardDirection.CENTER)
            )
        )
        assertEquals(
            "Motorcycle on your right.",
            HazardSpeechFormatter.formatDetectionAlert(
                sampleHazard("parked_motorcycle", HazardDirection.RIGHT)
            )
        )
        assertEquals(
            "Pothole detected ahead.",
            HazardSpeechFormatter.formatDetectionAlert(
                sampleHazard("pothole", HazardDirection.CENTER)
            )
        )
        assertEquals(
            "Path blocked on your left.",
            HazardSpeechFormatter.formatDetectionAlert(
                sampleHazard("construction_barrier", HazardDirection.LEFT)
            )
        )
        assertEquals(
            "Step down ahead.",
            HazardSpeechFormatter.formatDetectionAlert(
                sampleHazard("stairs", HazardDirection.CENTER)
            )
        )
    }

    @Test
    fun openManholeAndBrokenPavement_includeDirectionPhrases() {
        assertEquals(
            "Open manhole ahead.",
            HazardSpeechFormatter.formatDetectionAlert(
                sampleHazard("open_manhole", HazardDirection.CENTER)
            )
        )
        assertEquals(
            "Broken pavement on your right.",
            HazardSpeechFormatter.formatDetectionAlert(
                sampleHazard("broken_pavement", HazardDirection.RIGHT)
            )
        )
    }

    @Test
    fun advisoryDetectionAlerts_emitSeverityWarningsAndProceedCarefullyPrompts() {
        assertEquals(
            "Warning! Pothole detected ahead.",
            HazardSpeechFormatter.formatAdvisoryDetectionAlert(
                sampleHazard("pothole", HazardDirection.CENTER)
            )
        )

        val criticalManhole = sampleHazard("open_manhole", HazardDirection.CENTER)
            .copy(severity = HazardSeverity.CRITICAL)
        assertTrue(
            HazardSpeechFormatter.formatAdvisoryDetectionAlert(criticalManhole)
                .startsWith("High-severity hazard detected.")
        )

        val mediumObstacle = sampleHazard("other_sidewalk_obstacle", HazardDirection.CENTER)
            .copy(severity = HazardSeverity.MEDIUM)
        assertEquals(
            "Obstacle detected. Please proceed carefully.",
            HazardSpeechFormatter.formatAdvisoryDetectionAlert(mediumObstacle)
        )
    }

    @Test
    fun nearbyHazardFormatting_guardsUnreliableGpsAccuracyAndIncludesSeverity() {
        val hazard = HazardRead(
            id = "1",
            category = "pothole",
            description = "Deep pothole",
            latitude = 12.97,
            longitude = 77.59,
            severity = "HIGH",
            confidence = 0.9,
            direction = "ahead",
            distanceCategory = "near",
            verificationStatus = "verified",
            status = "active",
            reporterId = "u1",
            createdAt = "",
            updatedAt = "",
            expiresAt = null,
            distanceM = 22.4
        )
        val reliable = HazardSpeechFormatter.formatNearbyHazardAlert(hazard, gpsAccuracyMeters = 8f)
        assertTrue(reliable.contains("22 meters away"))
        assertTrue(reliable.contains("ahead"))
        assertTrue(reliable.contains("severity high"))

        val unreliable = HazardSpeechFormatter.formatNearbyHazardAlert(hazard, gpsAccuracyMeters = 85f)
        assertTrue(unreliable.contains("approximate distance"))
        assertFalse(unreliable.contains("ahead"))
    }
}
