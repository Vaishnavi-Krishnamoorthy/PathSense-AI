package com.pathsense.ai.navigation

import com.pathsense.ai.ai.HazardSpeechFormatter
import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.GpsStatus
import com.pathsense.ai.data.model.HazardRead
import com.pathsense.ai.data.model.HazardSeverity
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class DestinationWaypoint(
    val label: String,
    val latitude: Double,
    val longitude: Double
)

data class RouteGuidanceState(
    val isActive: Boolean = false,
    val destination: DestinationWaypoint? = null,
    val currentInstruction: String = "Navigation inactive. Say Start navigation or choose Guided Walk.",
    val distanceToNextMeters: Double? = null,
    val targetBearingDegrees: Double? = null,
    val currentHeadingDegrees: Float? = null,
    val gpsStatus: GpsStatus = GpsStatus.SEARCHING,
    val gpsAccuracyMeters: Float? = null,
    val gpsWarning: String? = null,
    val routeHazards: List<HazardRead> = emptyList(),
    val arrived: Boolean = false,
    val safetyDisclaimer: String = SAFETY_DISCLAIMER
) {
    companion object {
        const val SAFETY_DISCLAIMER =
            "PathSense provides spoken guidance and detected hazard alerts, and cannot guarantee that any route is completely safe."
    }
}

object RouteNavigationEngine {

    private const val EARTH_RADIUS_M = 6_371_008.8
    const val ARRIVAL_THRESHOLD_M = 15.0
    const val LOW_ACCURACY_THRESHOLD_M = 30.0f

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dPhi = Math.toRadians(lat2 - lat1)
        val dLambda = Math.toRadians(lon2 - lon1)
        val a = sin(dPhi / 2.0) * sin(dPhi / 2.0) +
            cos(phi1) * cos(phi2) * sin(dLambda / 2.0) * sin(dLambda / 2.0)
        return 2.0 * EARTH_RADIUS_M * asin(min(1.0, sqrt(a)))
    }

    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun relativeTurnAngle(currentHeadingDeg: Double, targetBearingDeg: Double): Double {
        var diff = (targetBearingDeg - currentHeadingDeg + 540.0) % 360.0 - 180.0
        if (diff == -180.0) diff = 180.0
        return diff
    }

    fun cardinalDirection(degrees: Double): String {
        val normalized = (degrees + 360.0) % 360.0
        return when {
            normalized < 22.5 || normalized >= 337.5 -> "north"
            normalized < 67.5 -> "northeast"
            normalized < 112.5 -> "east"
            normalized < 157.5 -> "southeast"
            normalized < 202.5 -> "south"
            normalized < 247.5 -> "southwest"
            normalized < 292.5 -> "west"
            else -> "northwest"
        }
    }

    fun buildTurnInstruction(
        distanceMeters: Double,
        targetBearingDeg: Double,
        currentHeadingDeg: Float?,
        destinationLabel: String
    ): String {
        if (distanceMeters <= ARRIVAL_THRESHOLD_M) {
            return "You have arrived near $destinationLabel. Check surroundings carefully."
        }
        val roundedDistance = distanceMeters.roundToInt()
        val cardinal = cardinalDirection(targetBearingDeg)

        if (currentHeadingDeg == null) {
            return "Head $cardinal for $roundedDistance meters toward $destinationLabel."
        }

        val delta = relativeTurnAngle(currentHeadingDeg.toDouble(), targetBearingDeg)
        val maneuver = when {
            abs(delta) <= 20.0 -> "Continue straight"
            delta in 20.0..65.0 -> "Bear right"
            delta in 65.0..125.0 -> "Turn right"
            delta in -65.0..-20.0 -> "Bear left"
            delta in -125.0..-65.0 -> "Turn left"
            else -> "Turn around"
        }

        return if (maneuver == "Continue straight") {
            "Continue straight $cardinal for $roundedDistance meters toward $destinationLabel."
        } else {
            "$maneuver and walk $cardinal for $roundedDistance meters toward $destinationLabel."
        }
    }

    fun filterHazardsAlongRoute(
        gps: GpsState,
        headingDeg: Float?,
        targetBearingDeg: Double?,
        allNearbyHazards: List<HazardRead>,
        corridorRadiusMeters: Double = 60.0
    ): List<HazardRead> {
        if (!gps.hasFix || allNearbyHazards.isEmpty()) return emptyList()
        val lat = gps.latitude!!
        val lon = gps.longitude!!
        val referenceBearing = targetBearingDeg ?: headingDeg?.toDouble()

        return allNearbyHazards.filter { hazard ->
            val dist = hazard.distanceM ?: haversineMeters(lat, lon, hazard.latitude, hazard.longitude)
            if (dist > corridorRadiusMeters) return@filter false
            if (referenceBearing == null || dist <= 15.0) {
                true
            } else {
                val hazBearing = bearingDegrees(lat, lon, hazard.latitude, hazard.longitude)
                abs(relativeTurnAngle(referenceBearing, hazBearing)) <= 65.0
            }
        }.sortedWith(
            compareByDescending<HazardRead> { HazardSeverity.fromWire(it.severity).rank }
                .thenBy { it.distanceM ?: Double.MAX_VALUE }
        )
    }

    fun evaluateRouteState(
        isActive: Boolean,
        destination: DestinationWaypoint?,
        gps: GpsState,
        compassHeadingDeg: Float?,
        nearbyHazards: List<HazardRead>
    ): RouteGuidanceState {
        if (!isActive) {
            return RouteGuidanceState(
                isActive = false,
                destination = destination,
                gpsStatus = gps.status,
                gpsAccuracyMeters = gps.accuracyMeters
            )
        }

        val effectiveHeading = compassHeadingDeg ?: gps.bearingDegrees
        val accuracy = gps.accuracyMeters

        val gpsWarning = when {
            gps.status == GpsStatus.PERMISSION_REQUIRED ->
                "Location permission is denied. Enable GPS permission to use route guidance."
            gps.status == GpsStatus.DISABLED ->
                "GPS is turned off. Enable device location services."
            gps.status == GpsStatus.SEARCHING || !gps.hasFix ->
                "Location currently unavailable. Searching for GPS fix."
            accuracy != null && accuracy > LOW_ACCURACY_THRESHOLD_M ->
                "Low GPS accuracy (${accuracy.roundToInt()} meters). Distances and turns are approximate."
            else -> null
        }

        if (!gps.hasFix) {
            return RouteGuidanceState(
                isActive = true,
                destination = destination,
                currentInstruction = gpsWarning ?: "Waiting for GPS lock.",
                currentHeadingDegrees = effectiveHeading,
                gpsStatus = gps.status,
                gpsAccuracyMeters = accuracy,
                gpsWarning = gpsWarning,
                routeHazards = emptyList()
            )
        }

        val lat = gps.latitude!!
        val lon = gps.longitude!!

        if (destination == null) {
            val corridorHazards = filterHazardsAlongRoute(
                gps = gps,
                headingDeg = effectiveHeading,
                targetBearingDeg = null,
                allNearbyHazards = nearbyHazards
            )
            val headingText = effectiveHeading?.let { "heading ${cardinalDirection(it.toDouble())}" }
                ?: "GPS active"
            val hazardSuffix = corridorHazards.firstOrNull()?.let {
                " ${HazardSpeechFormatter.formatNearbyHazardAlert(it, accuracy)}"
            } ?: " ${corridorHazards.size} hazards reported along immediate path."

            return RouteGuidanceState(
                isActive = true,
                destination = null,
                currentInstruction = "Guided walk active, $headingText.$hazardSuffix",
                currentHeadingDegrees = effectiveHeading,
                gpsStatus = gps.status,
                gpsAccuracyMeters = accuracy,
                gpsWarning = gpsWarning,
                routeHazards = corridorHazards
            )
        }

        val distance = haversineMeters(lat, lon, destination.latitude, destination.longitude)
        val bearing = bearingDegrees(lat, lon, destination.latitude, destination.longitude)
        val arrived = distance <= ARRIVAL_THRESHOLD_M
        val instruction = buildTurnInstruction(distance, bearing, effectiveHeading, destination.label)
        val corridorHazards = filterHazardsAlongRoute(
            gps = gps,
            headingDeg = effectiveHeading,
            targetBearingDeg = bearing,
            allNearbyHazards = nearbyHazards
        )

        return RouteGuidanceState(
            isActive = true,
            destination = destination,
            currentInstruction = instruction,
            distanceToNextMeters = distance,
            targetBearingDegrees = bearing,
            currentHeadingDegrees = effectiveHeading,
            gpsStatus = gps.status,
            gpsAccuracyMeters = accuracy,
            gpsWarning = gpsWarning,
            routeHazards = corridorHazards,
            arrived = arrived
        )
    }
}
