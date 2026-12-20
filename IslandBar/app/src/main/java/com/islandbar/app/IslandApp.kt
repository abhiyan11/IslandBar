package com.islandbar.app

import android.app.Application
import com.islandbar.app.state.ThemeStore
import com.islandbar.app.state.UserSession

class IslandApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UserSession.init(this)
        ThemeStore.init(this)
    }
}
