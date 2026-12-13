package com.pathsense.ai.ai

import com.pathsense.ai.data.model.BoundingBox
import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.HazardDirection
import com.pathsense.ai.data.model.HazardSeverity
import org.junit.Assert.assertEquals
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
}
