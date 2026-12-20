package com.islandbar.app.tracking

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.islandbar.app.state.AppUsageState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LocationTracker(context: Context) {

    private val appContext = context.applicationContext
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _latestLocation = MutableStateFlow<Location?>(null)
    val latestLocation: StateFlow<Location?> = _latestLocation.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            _latestLocation.value = location
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun start(ecoMode: Boolean = AppUsageState.ecoBatteryMode.value): Boolean {
        if (_isRunning.value) return true
        if (!hasLocationPermission()) return false

        val minTimeMs = if (ecoMode) ECO_MIN_TIME_MS else NORMAL_MIN_TIME_MS
        val minDistanceM = if (ecoMode) ECO_MIN_DISTANCE_M else NORMAL_MIN_DISTANCE_M

        // Eco mode skips the high-power GPS radio and relies on network/passive providers
        val providers = if (ecoMode) {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        } else {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        }

        var registeredAny = false

        for (provider in providers) {
            try {
                if (locationManager.isProviderEnabled(provider)) {
                    locationManager.requestLocationUpdates(
                        provider,
                        minTimeMs,
                        minDistanceM,
                        listener,
                        Looper.getMainLooper()
                    )
                    registeredAny = true
                    if (_latestLocation.value == null) {
                        _latestLocation.value = locationManager.getLastKnownLocation(provider)
                    }
                }
            } catch (_: SecurityException) {
            } catch (_: IllegalArgumentException) {
            }
        }

        _isRunning.value = registeredAny
        AppUsageState.setLocationActive(registeredAny)
        return registeredAny
    }

    fun stop() {
        try {
            locationManager.removeUpdates(listener)
        } catch (_: SecurityException) {
        } finally {
            _isRunning.value = false
            AppUsageState.setLocationActive(false)
        }
    }

    companion object {
        private const val NORMAL_MIN_TIME_MS = 10_000L
        private const val NORMAL_MIN_DISTANCE_M = 15f
        private const val ECO_MIN_TIME_MS = 30_000L
        private const val ECO_MIN_DISTANCE_M = 50f
    }
}
