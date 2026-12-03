package app.lumen.launcher.ui

import android.app.ActivityOptions
import android.os.Build
import android.view.View
import android.window.SplashScreen
import androidx.compose.ui.geometry.Rect
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.data.AppRepository
import kotlin.math.roundToInt

/**
 * Startet eine App so, dass das System das Fenster aus dem angetippten Icon heraus aufzieht
 * (ActivityOptions.makeScaleUpAnimation + sourceBounds) und den Icon-Splash zeigt.
 */
fun AppRepository.launchFrom(view: View, app: AppEntry, bounds: Rect?) {
    if (bounds == null || bounds.isEmpty) {
        launch(app, null, ActivityOptions.makeBasic().withIconSplash().toBundle())
        return
    }
    val inWindow = IntArray(2).also(view::getLocationInWindow)
    val onScreen = IntArray(2).also(view::getLocationOnScreen)
    val left = bounds.left.roundToInt()
    val top = bounds.top.roundToInt()
    val width = bounds.width.roundToInt()
    val height = bounds.height.roundToInt()

    val source = android.graphics.Rect(
        left - inWindow[0] + onScreen[0],
        top - inWindow[1] + onScreen[1],
        left - inWindow[0] + onScreen[0] + width,
        top - inWindow[1] + onScreen[1] + height,
    )
    val options = ActivityOptions
        .makeScaleUpAnimation(view, left - inWindow[0], top - inWindow[1], width, height)
        .withIconSplash()
    launch(app, source, options.toBundle())
}

private fun ActivityOptions.withIconSplash(): ActivityOptions = apply {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        setSplashScreenStyle(SplashScreen.SPLASH_SCREEN_STYLE_ICON)
    }
}
