package com.islandbar.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islandbar.app.state.ThemeStore
import com.islandbar.app.state.UserSession
import com.islandbar.app.ui.screens.LoginScreen
import com.islandbar.app.ui.screens.MainScreen
import com.islandbar.app.ui.theme.IslandBarTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        UserSession.init(applicationContext)
        ThemeStore.init(applicationContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        hideSystemStatusBar()

        setContent {
            val themeId by ThemeStore.currentTheme.collectAsStateWithLifecycle()

            IslandBarTheme(themeId = themeId) {
                val userName by UserSession.userName.collectAsStateWithLifecycle()

                if (userName.isNullOrBlank()) {
                    LoginScreen(
                        onSignIn = { name ->
                            UserSession.logIn(applicationContext, name)
                        }
                    )
                } else {
                    MainScreen(
                        userName = userName!!,
                        currentTheme = themeId,
                        onSelectTheme = { next ->
                            ThemeStore.setTheme(applicationContext, next)
                        },
                        onLogOut = {
                            UserSession.logOut(applicationContext)
                        }
                    )
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemStatusBar()
        }
    }

    private fun hideSystemStatusBar() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }
}
