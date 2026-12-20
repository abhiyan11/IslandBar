package com.islandbar.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        hideSystemStatusBar()

        setContent {
            val dark by ThemeStore.isDark.collectAsStateWithLifecycle()
            val user by UserSession.userName.collectAsStateWithLifecycle()

            IslandBarTheme(dark = dark) {
                AnimatedContent(
                    targetState = user,
                    contentKey = { it.isNullOrBlank() },
                    transitionSpec = {
                        (fadeIn(tween(450)) + scaleIn(tween(450), initialScale = 0.94f)) togetherWith
                            fadeOut(tween(220))
                    },
                    label = "root"
                ) { name ->
                    if (name.isNullOrBlank()) {
                        LoginScreen(onSignIn = { UserSession.logIn(applicationContext, it) })
                    } else {
                        MainScreen(
                            userName = name,
                            dark = dark,
                            onToggleTheme = { ThemeStore.setDark(applicationContext, !dark) },
                            onLogOut = { UserSession.logOut(applicationContext) }
                        )
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemStatusBar()
    }

    private fun hideSystemStatusBar() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }
}
