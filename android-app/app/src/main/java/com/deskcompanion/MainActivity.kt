package com.deskcompanion

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.deskcompanion.app.AppRoot
import com.deskcompanion.core.theme.DeskTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcompanion.robot.RobotSettings
import com.deskcompanion.robot.RobotStore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var robotStore: RobotStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keepSplashUntilAnimationEnds()
        enableEdgeToEdge()
        // Desk device: the screen stays on while the app is in front.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            // The theme colour is read before the first frame is useful; blue is the fallback while it loads.
            val look by robotStore.settings.collectAsStateWithLifecycle(RobotSettings())
            DeskTheme(accent = look.theme.accent) { AppRoot() }
        }
    }

    /**
     * The system dismisses the splash as soon as the app can draw, often before the eyes finish their wink.
     * Hold it until the icon animation has played to its end, plus a short pause on the open eyes.
     */
    private fun keepSplashUntilAnimationEnds() {
        splashScreen.setOnExitAnimationListener { splash ->
            val start = splash.iconAnimationStart?.toEpochMilli()
            val length = splash.iconAnimationDuration?.toMillis()
            val wait = if (start != null && length != null) {
                start + length + HOLD_AFTER_ANIMATION_MS - System.currentTimeMillis()
            } else 0L
            splash.postDelayed({ splash.remove() }, wait.coerceAtLeast(0))
        }
    }

    private companion object {
        const val HOLD_AFTER_ANIMATION_MS = 250L
    }
}
