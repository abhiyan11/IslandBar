package com.islandbar.app.tracking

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
import com.islandbar.app.state.AppUsageState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * LocationManager updates from GPS + network providers.
 * 5 s / 10 m throttling keeps the GPS radio mostly idle.
 */
object LocationTracker {
    private const val MIN_TIME_MS = 5_000L
    private const val MIN_DISTANCE_M = 10f

    private val _lastLocation = MutableStateFlow<Location?>(null)
    val lastLocation: StateFlow<Location?> = _lastLocation.asStateFlow()

    private var manager: LocationManager? = null

    // Every method is implemented so this works on Android 7–10, where they were abstract.
    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val current = _lastLocation.value
            if (current == null || location.time >= current.time) _lastLocation.value = location
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

        override fun onProviderEnabled(provider: String) {}

        override fun onProviderDisabled(provider: String) {}
    }

    @SuppressLint("MissingPermission")
    fun start(context: Context): Boolean {
        if (manager != null) return true
        val ctx = context.applicationContext
        val fine = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return false

        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        val all = lm.allProviders
        val providers = buildList {
            if (fine && LocationManager.GPS_PROVIDER in all) add(LocationManager.GPS_PROVIDER)
            if (LocationManager.NETWORK_PROVIDER in all) add(LocationManager.NETWORK_PROVIDER)
        }

        var started = false
        for (p in providers) {
            try {
                lm.requestLocationUpdates(p, MIN_TIME_MS, MIN_DISTANCE_M, listener, Looper.getMainLooper())
                started = true
                lm.getLastKnownLocation(p)?.let { listener.onLocationChanged(it) }
            } catch (e: Exception) {
                // Provider missing or not permitted with coarse-only access; try the next one.
            }
        }
        if (!started) return false

        manager = lm
        AppUsageState.setLocation(true)
        return true
    }

    fun stop() {
        manager?.removeUpdates(listener)
        manager = null
        _lastLocation.value = null
        AppUsageState.setLocation(false)
    }
}
