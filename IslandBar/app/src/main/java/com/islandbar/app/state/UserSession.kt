package com.islandbar.app.state

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object UserSession {
    private const val PREFS_NAME = "island_bar_session"
    private const val KEY_USER_NAME = "user_name"

    private val _userName = MutableStateFlow<String?>(null)
    val userName: StateFlow<String?> = _userName.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun init(context: Context) {
        val saved = prefs(context).getString(KEY_USER_NAME, null)?.trim()
        _userName.value = saved?.takeIf { it.isNotEmpty() }
    }

    fun logIn(context: Context, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        prefs(context).edit().putString(KEY_USER_NAME, trimmed).apply()
        _userName.value = trimmed
    }

    fun logOut(context: Context) {
        prefs(context).edit().remove(KEY_USER_NAME).apply()
        _userName.value = null
    }
}
