package com.islandbar.app.state

import android.content.Context
import com.islandbar.app.ui.theme.IslandThemeId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ThemeStore {
    private const val PREFS_NAME = "island_bar_prefs"
    private const val KEY_THEME = "selected_theme"

    private val _currentTheme = MutableStateFlow(IslandThemeId.OBSIDIAN)
    val currentTheme: StateFlow<IslandThemeId> = _currentTheme.asStateFlow()

    fun init(context: Context) {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME, IslandThemeId.OBSIDIAN.name)
        _currentTheme.value = runCatching {
            IslandThemeId.valueOf(raw ?: IslandThemeId.OBSIDIAN.name)
        }.getOrDefault(IslandThemeId.OBSIDIAN)
    }

    fun setTheme(context: Context, themeId: IslandThemeId) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, themeId.name)
            .apply()
        _currentTheme.value = themeId
    }
}
