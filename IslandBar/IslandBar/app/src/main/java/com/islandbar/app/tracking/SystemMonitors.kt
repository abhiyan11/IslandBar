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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class NetworkKind { Wifi, Cellular, None }

data class BatteryInfo(val percent: Int, val charging: Boolean)

/**
 * Cold flows: they only run while collected. Collected with
 * collectAsStateWithLifecycle, so everything stops when the app is in the background.
 */
object SystemMonitors {

    /** Emits the time, then sleeps until the next minute boundary. No polling. */
    fun clock(context: Context): Flow<String> = flow {
        val app = context.applicationContext
        while (true) {
            val now = System.currentTimeMillis()
            val pattern = if (DateFormat.is24HourFormat(app)) "HH:mm" else "h:mm"
            emit(SimpleDateFormat(pattern, Locale.getDefault()).format(Date(now)))
            delay(60_000L - (now % 60_000L) + 20L)
        }
    }.distinctUntilChanged()

    fun network(context: Context): Flow<NetworkKind> = callbackFlow {
        val cm = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        fun kind(caps: NetworkCapabilities?): NetworkKind = when {
            caps == null -> NetworkKind.None
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.Wifi
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkKind.Wifi
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.Cellular
            else -> NetworkKind.None
        }

        trySend(kind(cm.getNetworkCapabilities(cm.activeNetwork)))

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(kind(caps))
            }

            override fun onLost(network: Network) {
                trySend(NetworkKind.None)
            }
        }
        cm.registerDefaultNetworkCallback(callback)
        awaitClose { cm.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    fun battery(context: Context): Flow<BatteryInfo> = callbackFlow {
        val app = context.applicationContext

        fun parse(intent: Intent?): BatteryInfo? {
            if (intent == null) return null
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level < 0 || scale <= 0) return null
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            return BatteryInfo((level * 100f / scale).roundToInt(), charging)
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                parse(intent)?.let { trySend(it) }
            }
        }
        // ACTION_BATTERY_CHANGED is sticky: registering returns the current value at once.
        val sticky = ContextCompat.registerReceiver(
            app, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        parse(sticky)?.let { trySend(it) }
        awaitClose { app.unregisterReceiver(receiver) }
    }.distinctUntilChanged() // the broadcast fires on every voltage/temp change; ignore repeats
}
