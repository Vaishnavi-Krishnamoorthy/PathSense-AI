package com.pathsense.ai.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.GpsStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AndroidGpsProvider(private val context: Context) {

    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _gpsState = MutableStateFlow(GpsState(status = GpsStatus.SEARCHING))
    val gpsState: StateFlow<GpsState> = _gpsState.asStateFlow()

    private var isListening = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            publishLocation(location)
        }

        override fun onProviderEnabled(provider: String) {
            refreshProviderState()
        }

        override fun onProviderDisabled(provider: String) {
            refreshProviderState()
        }

        @Deprecated("Deprecated in Android API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            // No-op for legacy callback compatibility.
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (!hasLocationPermission()) {
            _gpsState.value = GpsState(status = GpsStatus.PERMISSION_REQUIRED)
            return
        }
        if (isListening) return

        val gpsEnabled = isProviderEnabledSafe(LocationManager.GPS_PROVIDER)
        val netEnabled = isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)
        if (!gpsEnabled && !netEnabled) {
            _gpsState.value = GpsState(status = GpsStatus.DISABLED)
        } else if (!_gpsState.value.hasFix) {
            _gpsState.value = _gpsState.value.copy(status = GpsStatus.SEARCHING)
        }

        seedLastKnownLocation()

        try {
            if (gpsEnabled) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    2000L,
                    3f,
                    listener,
                    Looper.getMainLooper()
                )
            }
            if (netEnabled) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    4000L,
                    10f,
                    listener,
                    Looper.getMainLooper()
                )
            }
            isListening = true
        } catch (_: SecurityException) {
            _gpsState.value = GpsState(status = GpsStatus.PERMISSION_REQUIRED)
        } catch (_: Exception) {
            refreshProviderState()
        }
    }

    fun stop() {
        if (!isListening) return
        try {
            locationManager.removeUpdates(listener)
        } catch (_: Exception) {
            // Ignore cleanup failure.
        } finally {
            isListening = false
        }
    }

    fun refreshProviderState() {
        if (!hasLocationPermission()) {
            _gpsState.value = GpsState(status = GpsStatus.PERMISSION_REQUIRED)
            return
        }
        val gpsEnabled = isProviderEnabledSafe(LocationManager.GPS_PROVIDER)
        val netEnabled = isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)
        if (!gpsEnabled && !netEnabled) {
            _gpsState.value = _gpsState.value.copy(status = GpsStatus.DISABLED)
        } else if (!_gpsState.value.hasFix) {
            _gpsState.value = _gpsState.value.copy(status = GpsStatus.SEARCHING)
        }
    }

    @SuppressLint("MissingPermission")
    private fun seedLastKnownLocation() {
        val candidates = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { provider ->
            try {
                locationManager.getLastKnownLocation(provider)
            } catch (_: Exception) {
                null
            }
        }
        val best = candidates.maxByOrNull { it.time }
        if (best != null) {
            publishLocation(best)
        }
    }

    private fun publishLocation(location: Location) {
        val current = _gpsState.value
        val existingTime = current.updatedAtMillis ?: 0L
        val isMuchNewer = location.time - existingTime > 5_000L
        val isBetterAccuracy = current.accuracyMeters == null ||
            (location.hasAccuracy() && location.accuracy <= current.accuracyMeters + 10f)
        if (current.hasFix && !isMuchNewer && !isBetterAccuracy) {
            return
        }
        _gpsState.value = GpsState(
            status = GpsStatus.LOCKED,
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
            bearingDegrees = if (location.hasBearing()) location.bearing else null,
            speedMps = if (location.hasSpeed()) location.speed else null,
            provider = location.provider,
            updatedAtMillis = location.time.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
    }

    private fun isProviderEnabledSafe(provider: String): Boolean {
        return try {
            locationManager.isProviderEnabled(provider)
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        fun distanceMeters(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double
        ): Float {
            val out = FloatArray(1)
            Location.distanceBetween(lat1, lon1, lat2, lon2, out)
            return out[0]
        }
    }
}
