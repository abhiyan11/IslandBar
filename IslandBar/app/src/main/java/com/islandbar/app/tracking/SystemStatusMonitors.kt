package com.islandbar.app.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class NetworkStatus {
    WIFI,
    CELLULAR,
    NONE
}

data class BatteryStatus(
    val percent: Int,
    val isCharging: Boolean
)

@Composable
fun rememberFormattedTime(): String {
    val context = LocalContext.current

    fun formatNow(): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
    }

    var currentTime by remember { mutableStateOf(formatNow()) }

    // Battery-efficient: rely solely on OS ACTION_TIME_TICK (no polling coroutine wake-ups)
    DisposableEffect(context) {
        currentTime = formatNow()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                currentTime = formatNow()
            }
        }
        context.registerReceiver(receiver, filter)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    return currentTime
}

@Composable
fun rememberNetworkStatus(): NetworkStatus {
    val context = LocalContext.current

    fun readStatus(manager: ConnectivityManager, capabilities: NetworkCapabilities?): NetworkStatus {
        val caps = capabilities ?: run {
            val active = manager.activeNetwork ?: return NetworkStatus.NONE
            manager.getNetworkCapabilities(active) ?: return NetworkStatus.NONE
        }
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkStatus.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkStatus.CELLULAR
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkStatus.WIFI
            else -> NetworkStatus.NONE
        }
    }

    val connectivityManager = remember(context) {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }

    var status by remember {
        mutableStateOf(readStatus(connectivityManager, null))
    }

    DisposableEffect(connectivityManager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                status = readStatus(connectivityManager, null)
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                status = readStatus(connectivityManager, networkCapabilities)
            }

            override fun onLost(network: Network) {
                status = readStatus(connectivityManager, null)
            }

            override fun onUnavailable() {
                status = NetworkStatus.NONE
            }
        }

        runCatching {
            connectivityManager.registerDefaultNetworkCallback(callback)
        }.onFailure {
            status = NetworkStatus.NONE
        }

        onDispose {
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
    }

    return status
}

@Composable
fun rememberBatteryStatus(): BatteryStatus {
    val context = LocalContext.current

    fun parseIntent(intent: Intent?): BatteryStatus {
        if (intent == null) return BatteryStatus(percent = 100, isCharging = false)
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).toInt().coerceIn(0, 100)
        } else {
            100
        }
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return BatteryStatus(percent = percent, isCharging = isCharging)
    }

    var battery by remember {
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        mutableStateOf(parseIntent(sticky))
    }

    DisposableEffect(context) {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                battery = parseIntent(intent)
            }
        }
        context.registerReceiver(receiver, filter)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    return battery
}
