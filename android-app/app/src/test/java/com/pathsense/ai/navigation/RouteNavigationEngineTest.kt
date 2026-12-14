package com.pathsense.ai.navigation

import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.GpsStatus
import com.pathsense.ai.data.model.HazardRead
import com.pathsense.ai.location.DestinationLookupHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteNavigationEngineTest {

    private fun sampleHazard(
        id: String,
        lat: Double,
        lon: Double,
        severity: String = "HIGH",
        distanceM: Double? = null
    ) = HazardRead(
        id = id,
        category = "pothole",
        description = "Large pothole",
        latitude = lat,
        longitude = lon,
        severity = severity,
        confidence = 0.9,
        direction = "ahead",
        distanceCategory = "near",
        verificationStatus = "verified",
        status = "active",
        reporterId = "user-1",
        createdAt = "2026-12-14T00:00:00Z",
        updatedAt = "2026-12-14T00:00:00Z",
        expiresAt = null,
        distanceM = distanceM
    )

    @Test
    fun bearingAndTurnInstruction_generateAccurateLeftRightAndArrivalGuidance() {
        val bearingNorth = RouteNavigationEngine.bearingDegrees(12.9700, 77.5900, 12.9710, 77.5900)
        assertEquals(0.0, bearingNorth, 1.5)

        val bearingEast = RouteNavigationEngine.bearingDegrees(12.9700, 77.5900, 12.9700, 77.5910)
        assertEquals(90.0, bearingEast, 1.5)

        val turnRight = RouteNavigationEngine.buildTurnInstruction(
            distanceMeters = 85.0,
            targetBearingDeg = 90.0,
            currentHeadingDeg = 0f,
            destinationLabel = "City Library"
        )
        assertTrue(turnRight.contains("Turn right"))
        assertTrue(turnRight.contains("85 meters"))
        assertTrue(turnRight.contains("City Library"))

        val turnLeft = RouteNavigationEngine.buildTurnInstruction(
            distanceMeters = 40.0,
            targetBearingDeg = 270.0,
            currentHeadingDeg = 0f,
            destinationLabel = "Metro"
        )
        assertTrue(turnLeft.contains("Turn left"))

        val arrived = RouteNavigationEngine.buildTurnInstruction(
            distanceMeters = 10.0,
            targetBearingDeg = 0.0,
            currentHeadingDeg = 0f,
            destinationLabel = "Metro"
        )
        assertTrue(arrived.contains("arrived"))
    }

    @Test
    fun evaluateRouteState_warnsWhenGpsDeniedDisabledOrLowAccuracyAndIncludesDisclaimer() {
        val deniedState = RouteNavigationEngine.evaluateRouteState(
            isActive = true,
            destination = DestinationWaypoint("Library", 12.971, 77.594),
            gps = GpsState(status = GpsStatus.PERMISSION_REQUIRED),
            compassHeadingDeg = null,
            nearbyHazards = emptyList()
        )
        assertTrue(deniedState.gpsWarning!!.contains("permission is denied"))
        assertFalse(RouteGuidanceState.SAFETY_DISCLAIMER.contains("completely safe is guaranteed", ignoreCase = true))
        assertTrue(deniedState.safetyDisclaimer.contains("cannot guarantee"))

        val lowAccuracyState = RouteNavigationEngine.evaluateRouteState(
            isActive = true,
            destination = null,
            gps = GpsState(
                status = GpsStatus.LOCKED,
                latitude = 12.9700,
                longitude = 77.5900,
                accuracyMeters = 65f
            ),
            compassHeadingDeg = 0f,
            nearbyHazards = emptyList()
        )
        assertNotNull(lowAccuracyState.gpsWarning)
        assertTrue(lowAccuracyState.gpsWarning!!.contains("Low GPS accuracy"))
    }

    @Test
    fun filterHazardsAlongRoute_selectsForwardCorridorHazards() {
        val gps = GpsState(
            status = GpsStatus.LOCKED,
            latitude = 12.9700,
            longitude = 77.5900,
            accuracyMeters = 6f
        )
        // North (~30m ahead) vs South (~50m behind)
        val aheadHazard = sampleHazard("h1", 12.97027, 77.5900, "HIGH", distanceM = 30.0)
        val behindHazard = sampleHazard("h2", 12.96955, 77.5900, "HIGH", distanceM = 50.0)

        val corridor = RouteNavigationEngine.filterHazardsAlongRoute(
            gps = gps,
            headingDeg = 0f,
            targetBearingDeg = 0.0,
            allNearbyHazards = listOf(aheadHazard, behindHazard)
        )
        assertEquals(1, corridor.size)
        assertEquals("h1", corridor[0].id)
    }

    @Test
    fun destinationLookup_parsesValidCoordinatesAndRejectsInvalidOnes() {
        val parsed = DestinationLookupHelper.parseCoordinates("12.9716, 77.5946")
        assertNotNull(parsed)
        assertEquals(12.9716, parsed!!.first, 1e-6)
        assertEquals(77.5946, parsed.second, 1e-6)

        assertNull(DestinationLookupHelper.parseCoordinates("120.0, 77.59"))
        assertNull(DestinationLookupHelper.parseCoordinates("City Library"))
    }
}
