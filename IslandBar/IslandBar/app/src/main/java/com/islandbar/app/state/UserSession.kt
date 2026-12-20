package com.islandbar.app.state

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object UserSession {
    private const val PREFS = "islandbar_session"
    private const val KEY_NAME = "user_name"

    private val _userName = MutableStateFlow<String?>(null)
    val userName: StateFlow<String?> = _userName.asStateFlow()

    @Volatile private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        _userName.value = prefs(context).getString(KEY_NAME, null)
    }

    fun logIn(context: Context, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        prefs(context).edit { putString(KEY_NAME, clean) }
        _userName.value = clean
    }

    fun logOut(context: Context) {
        prefs(context).edit { remove(KEY_NAME) }
        _userName.value = null
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
