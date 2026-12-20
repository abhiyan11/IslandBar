package com.islandbar.app.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PillSpringStyle {
    BOUNCY,
    SNAPPY,
    GENTLE
}

enum class PillVisualEffect {
    STANDARD,
    CRYSTAL,
    FREEZE,
    LIQUID,
    SHIMMER,
    AURORA,
    RIPPLE
}

object AppUsageState {
    private val _cameraActive = MutableStateFlow(false)
    val cameraActive: StateFlow<Boolean> = _cameraActive.asStateFlow()

    private val _locationActive = MutableStateFlow(false)
    val locationActive: StateFlow<Boolean> = _locationActive.asStateFlow()

    private val _micActive = MutableStateFlow(false)
    val micActive: StateFlow<Boolean> = _micActive.asStateFlow()

    private val _micAmplitude = MutableStateFlow(0f)
    val micAmplitude: StateFlow<Float> = _micAmplitude.asStateFlow()

    private val _timerRemainingSeconds = MutableStateFlow<Int?>(null)
    val timerRemainingSeconds: StateFlow<Int?> = _timerRemainingSeconds.asStateFlow()

    private val _musicPlaying = MutableStateFlow(false)
    val musicPlaying: StateFlow<Boolean> = _musicPlaying.asStateFlow()

    private val _autoHideEnabled = MutableStateFlow(true)
    val autoHideEnabled: StateFlow<Boolean> = _autoHideEnabled.asStateFlow()

    private val _springStyle = MutableStateFlow(PillSpringStyle.BOUNCY)
    val springStyle: StateFlow<PillSpringStyle> = _springStyle.asStateFlow()

    private val _visualEffect = MutableStateFlow(PillVisualEffect.STANDARD)
    val visualEffect: StateFlow<PillVisualEffect> = _visualEffect.asStateFlow()

    private val _blurRadiusDp = MutableStateFlow(24f)
    val blurRadiusDp: StateFlow<Float> = _blurRadiusDp.asStateFlow()

    // Minimum-battery mode: disables continuous shader/blur loops and switches GPS to low-power intervals
    private val _ecoBatteryMode = MutableStateFlow(false)
    val ecoBatteryMode: StateFlow<Boolean> = _ecoBatteryMode.asStateFlow()

    fun setCameraActive(active: Boolean) {
        _cameraActive.value = active
    }

    fun setLocationActive(active: Boolean) {
        _locationActive.value = active
    }

    fun setMicActive(active: Boolean) {
        _micActive.value = active
        if (!active) _micAmplitude.value = 0f
    }

    fun setMicAmplitude(level: Float) {
        _micAmplitude.value = level.coerceIn(0f, 1f)
    }

    fun setTimerRemaining(seconds: Int?) {
        _timerRemainingSeconds.value = seconds?.coerceAtLeast(0)
    }

    fun setMusicPlaying(playing: Boolean) {
        _musicPlaying.value = playing
    }

    fun setAutoHideEnabled(enabled: Boolean) {
        _autoHideEnabled.value = enabled
    }

    fun setSpringStyle(style: PillSpringStyle) {
        _springStyle.value = style
    }

    fun setVisualEffect(effect: PillVisualEffect) {
        _visualEffect.value = effect
    }

    fun setBlurRadiusDp(radius: Float) {
        _blurRadiusDp.value = radius.coerceIn(0f, 32f)
    }

    fun setEcoBatteryMode(enabled: Boolean) {
        _ecoBatteryMode.value = enabled
    }
}
