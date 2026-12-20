package com.islandbar.app.state

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Light/dark choice. Defaults to dark: looks best and uses less power on OLED screens. */
object ThemeStore {
    private const val PREFS = "islandbar_theme"
    private const val KEY_DARK = "dark"

    private val _isDark = MutableStateFlow(true)
    val isDark: StateFlow<Boolean> = _isDark.asStateFlow()

    @Volatile private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        _isDark.value = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DARK, true)
    }

    fun setDark(context: Context, dark: Boolean) {
        _isDark.value = dark
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit { putBoolean(KEY_DARK, dark) }
    }
}
