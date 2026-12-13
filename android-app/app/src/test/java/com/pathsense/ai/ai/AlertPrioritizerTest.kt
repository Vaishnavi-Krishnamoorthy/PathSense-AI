package com.pathsense.ai.ai

import com.pathsense.ai.data.model.BoundingBox
import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.HazardDirection
import com.pathsense.ai.data.model.HazardSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertPrioritizerTest {

    private fun hazard(
        className: String,
        direction: HazardDirection,
        severity: HazardSeverity,
        heightFraction: Float = 0.25f,
        confidence: Float = 0.8f
    ) = DetectedHazard(
        className = className,
        confidence = confidence,
        bbox = BoundingBox(0f, 0f, 100f, 100f),
        direction = direction,
        severity = severity,
        heightFraction = heightFraction
    )

    @Test
    fun selectNextAlert_prioritizesHighRiskAheadOverPeripheralLowRisk() {
        val prioritizer = AlertPrioritizer(minGlobalGapMs = 1000L)
        val peripheralMoto = hazard("parked_motorcycle", HazardDirection.RIGHT, HazardSeverity.LOW)
        val manholeAhead = hazard("open_manhole", HazardDirection.CENTER, HazardSeverity.HIGH, heightFraction = 0.40f)

        val alert = prioritizer.selectNextAlert(
            hazards = listOf(peripheralMoto, manholeAhead),
            nowMs = 5_000L
        )
        assertNotNull(alert)
        assertEquals("open_manhole", alert!!.hazard.className)
        assertTrue(alert.interruptCurrent)
        assertTrue(alert.triggerUrgentVibration)
    }

    @Test
    fun selectNextAlert_respectsCooldownUnlessSeverityEscalates() {
        val prioritizer = AlertPrioritizer(minGlobalGapMs = 500L)
        val mediumPothole = hazard("pothole", HazardDirection.CENTER, HazardSeverity.MEDIUM, heightFraction = 0.2f)

        val first = prioritizer.selectNextAlert(listOf(mediumPothole), nowMs = 1_000L, baseCooldownMs = 4_000L)
        assertNotNull(first)
        assertEquals("Pothole detected ahead.", first!!.message)

        // Same severity inside cooldown -> suppressed
        val second = prioritizer.selectNextAlert(listOf(mediumPothole), nowMs = 2_500L, baseCooldownMs = 4_000L)
        assertNull(second)

        // Escalated to HIGH inside cooldown -> allowed and preempts
        val highPothole = hazard("pothole", HazardDirection.CENTER, HazardSeverity.HIGH, heightFraction = 0.45f)
        val escalated = prioritizer.selectNextAlert(listOf(highPothole), nowMs = 2_800L, baseCooldownMs = 4_000L)
        assertNotNull(escalated)
        assertTrue(escalated!!.interruptCurrent)
    }
}
