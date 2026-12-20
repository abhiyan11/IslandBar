package com.islandbar.app.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Single source of truth for which sensors this app is actually using right now. */
object AppUsageState {
    private val _cameraActive = MutableStateFlow(false)
    private val _micActive = MutableStateFlow(false)
    private val _locationActive = MutableStateFlow(false)

    val cameraActive: StateFlow<Boolean> = _cameraActive.asStateFlow()
    val micActive: StateFlow<Boolean> = _micActive.asStateFlow()
    val locationActive: StateFlow<Boolean> = _locationActive.asStateFlow()

    fun setCamera(active: Boolean) { _cameraActive.value = active }
    fun setMic(active: Boolean) { _micActive.value = active }
    fun setLocation(active: Boolean) { _locationActive.value = active }
}
