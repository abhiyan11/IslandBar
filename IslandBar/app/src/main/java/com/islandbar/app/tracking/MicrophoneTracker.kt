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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

class MicrophoneTracker(context: Context) {

    private val appContext = context.applicationContext
    private var audioRecord: AudioRecord? = null
    private var job: Job? = null

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope): Boolean {
        if (job?.isActive == true) return true
        if (!hasMicPermission()) return false

        val sampleRate = 16_000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(1024)

        return try {
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return false
            }

            audioRecord = recorder
            recorder.startRecording()
            AppUsageState.setMicActive(true)

            job = scope.launch(Dispatchers.Default) {
                val buffer = ShortArray(minBuf / 2)
                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var sum = 0.0
                        for (i in 0 until read) {
                            val sample = buffer[i].toDouble() / Short.MAX_VALUE
                            sum += sample * sample
                        }
                        val rms = sqrt(sum / read).toFloat()
                        AppUsageState.setMicAmplitude((rms * 4.5f).coerceIn(0f, 1f))
                    }
                    // Throttle reads to keep CPU wake-ups and battery drain minimal
                    kotlinx.coroutines.delay(if (AppUsageState.ecoBatteryMode.value) 140L else 70L)
                }
            }
            true
        } catch (_: SecurityException) {
            AppUsageState.setMicActive(false)
            false
        } catch (_: IllegalStateException) {
            AppUsageState.setMicActive(false)
            false
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        AppUsageState.setMicActive(false)
    }
}
