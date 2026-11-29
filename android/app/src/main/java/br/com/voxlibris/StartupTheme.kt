package br.com.voxlibris

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat

internal object StartupTheme {
    const val PAPER_BACKGROUND = 0xFFF6F1E5.toInt()
    const val NIGHT_BACKGROUND = 0xFF12100D.toInt()

    fun themeResId(night: Boolean): Int =
        if (night) R.style.AppTheme_Night else R.style.AppTheme_Paper

    fun windowBackgroundColor(night: Boolean): Int =
        if (night) NIGHT_BACKGROUND else PAPER_BACKGROUND

    fun prepareBeforeSuper(activity: Activity, night: Boolean) {
        activity.setTheme(themeResId(night))
        syncSplashTheme(activity, night)
    }

    fun applyEdgeToEdge(activity: ComponentActivity, night: Boolean) {
        val style = if (night) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        applyWindowAppearance(activity, night)
    }

    @Composable
    fun SyncWindowTheme(activity: Activity?, night: Boolean) {
        if (activity == null) return
        LaunchedEffect(activity, night) {
            applyWindowAppearance(activity, night)
        }
    }

    fun applyWindowAppearance(activity: Activity, night: Boolean) {
        activity.window.setBackgroundDrawable(ColorDrawable(windowBackgroundColor(night)))
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
        syncSplashTheme(activity, night)
    }

    private fun syncSplashTheme(activity: Activity, night: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            activity.splashScreen.setSplashScreenTheme(themeResId(night))
        }
    }
}
