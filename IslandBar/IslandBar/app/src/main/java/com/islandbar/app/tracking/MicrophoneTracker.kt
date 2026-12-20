package com.islandbar.app.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.islandbar.app.state.AppUsageState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Records from the mic with AudioRecord and publishes a smoothed 0..1 level.
 * Low sample rate + coarse level steps keep CPU and recompositions to a minimum.
 */
object MicrophoneTracker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
    private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

    @SuppressLint("MissingPermission")
    fun start(context: Context): Boolean {
        if (job?.isActive == true) return true
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false

        val record = openRecorder() ?: return false
        try {
            record.startRecording()
        } catch (e: IllegalStateException) {
            record.release()
            return false
        }
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            record.release()
            return false
        }

        AppUsageState.setMic(true)
        job = scope.launch {
            // ~64 ms per read at 16 kHz → ~15 level updates per second.
            val buffer = ShortArray(1024)
            var smooth = 0f
            try {
                while (isActive) {
                    val n = record.read(buffer, 0, buffer.size)
                    if (n <= 0) continue
                    var sum = 0.0
                    for (i in 0 until n) {
                        val s = buffer[i].toDouble()
                        sum += s * s
                    }
                    val rms = sqrt(sum / n).toFloat()
                    val target = min(1f, rms / 6000f)
                    smooth += (target - smooth) * 0.5f
                    // Quantise so the UI only recomposes on visible changes.
                    _level.value = (smooth * 20f).toInt() / 20f
                }
            } finally {
                runCatching { record.stop() }
                record.release()
                // Only clear state if no newer recording took over in the meantime.
                val self = coroutineContext[Job]
                if (job == null || job === self) {
                    _level.value = 0f
                    AppUsageState.setMic(false)
                }
            }
        }
        return true
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    @SuppressLint("MissingPermission")
    private fun openRecorder(): AudioRecord? {
        for (rate in intArrayOf(16_000, 44_100)) {
            val minBuf = AudioRecord.getMinBufferSize(rate, CHANNEL, ENCODING)
            if (minBuf <= 0) continue
            val record = try {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC, rate, CHANNEL, ENCODING,
                    maxOf(minBuf, 4096)
                )
            } catch (e: Exception) {
                null
            } ?: continue
            if (record.state == AudioRecord.STATE_INITIALIZED) return record
            record.release()
        }
        return null
    }
}
