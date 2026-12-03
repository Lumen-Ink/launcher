package app.lumen.launcher.ui.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import app.lumen.launcher.ui.ChargeOverlay
import app.lumen.launcher.ui.GlowBorder
import app.lumen.launcher.ui.effects.SeasonEffectLayer
import app.lumen.launcher.ui.theme.SeasonEffect
import app.lumen.launcher.ui.theme.SlabColors
import kotlinx.coroutines.delay

private const val SNOW_MS = 5_000L

/** Zählt, wie oft ein Effekt gestartet wurde. */
@Stable
internal class EffectPlays {
    var charge by mutableIntStateOf(0)
    var glow by mutableIntStateOf(0)
    var lock by mutableIntStateOf(0)
    var snow by mutableIntStateOf(0)

    fun play(effect: Effect) {
        when (effect) {
            Effect.CHARGE -> charge++
            Effect.GLOW -> glow++
            Effect.LOCK -> lock++
            Effect.SNOW -> snow++
        }
    }
}

/** Liegt über der ganzen Einführung. Laden, Leuchtrand und Schnee sind die echten Effekte. */
@Composable
internal fun EffectStage(plays: EffectPlays, battery: Float) {
    Snowfall(plays.snow)
    GlowBorder(plays.glow)
    LockDemo(plays.lock)
    ChargeOverlay(plays.charge, battery)
}

@Composable
private fun Snowfall(trigger: Int) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        alpha.animateTo(1f, tween(400))
        delay(SNOW_MS)
        alpha.animateTo(0f, tween(900))
    }
    if (trigger > 0 && (alpha.value > 0f || alpha.isRunning)) {
        SeasonEffectLayer(SeasonEffect.SNOW, Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }, 1.6f)
    }
}

/** Zeigt nur die Bewegung, gesperrt wird nichts. */
@Composable
private fun LockDemo(trigger: Int) {
    val close = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        close.snapTo(0f)
        close.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        delay(500)
        close.animateTo(0f, spring(dampingRatio = 1f, stiffness = 200f))
    }
    // Die Zeichenfläche nimmt keine Berührungen an, also darf sie immer da sein.
    Canvas(Modifier.fillMaxSize()) {
        val p = close.value
        if (p <= 0f) return@Canvas
        val half = (size.height / 2f + 1f) * p
        drawRect(SlabColors.Black, size = Size(size.width, half))
        drawRect(SlabColors.Black, topLeft = Offset(0f, size.height - half), size = Size(size.width, half))
    }
}
