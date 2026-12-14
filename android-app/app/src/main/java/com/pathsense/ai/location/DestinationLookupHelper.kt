package com.pathsense.ai.location

import android.content.Context
import android.location.Geocoder
import android.os.Build
import com.pathsense.ai.navigation.DestinationWaypoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

class DestinationLookupHelper(context: Context) {

    private val appContext = context.applicationContext

    suspend fun resolveDestination(query: String): Result<DestinationWaypoint> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter or speak a destination name or coordinates."))
        }

        // Support direct "latitude, longitude" input offline without network geocoding.
        parseCoordinates(trimmed)?.let { (lat, lon) ->
            return Result.success(
                DestinationWaypoint(
                    label = String.format(Locale.US, "Waypoint (%.4f, %.4f)", lat, lon),
                    latitude = lat,
                    longitude = lon
                )
            )
        }

        if (!Geocoder.isPresent()) {
            return Result.failure(
                IllegalStateException("Address lookup service is unavailable on this device. Enter latitude, longitude or use Guided Walk mode.")
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(appContext, Locale.getDefault())
                val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocationName(trimmed, 1) { list ->
                            if (cont.isActive) {
                                cont.resume(list.firstOrNull())
                            }
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(trimmed, 1)?.firstOrNull()
                }

                if (address == null) {
                    Result.failure(
                        IllegalStateException("Could not find \"$trimmed\". Check internet connectivity or try another place name.")
                    )
                } else {
                    val label = address.featureName?.takeIf { it.isNotBlank() }
                        ?: address.getAddressLine(0)?.takeIf { it.isNotBlank() }
                        ?: trimmed
                    Result.success(
                        DestinationWaypoint(
                            label = label,
                            latitude = address.latitude,
                            longitude = address.longitude
                        )
                    )
                }
            } catch (_: Exception) {
                Result.failure(
                    IllegalStateException("Destination lookup requires an active network connection. Guided Walk with live hazard alerts still works offline.")
                )
            }
        }
    }

    companion object {
        fun parseCoordinates(input: String): Pair<Double, Double>? {
            val match = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*$""").find(input)
                ?: return null
            val lat = match.groupValues[1].toDoubleOrNull() ?: return null
            val lon = match.groupValues[2].toDoubleOrNull() ?: return null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return lat to lon
        }
    }
}
