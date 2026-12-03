package app.lumen.launcher.ui

import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lumens eigenes Animationstempo. Ohne Androids Wisch-Animation ist Lumen sofort da, aber die
 * Einstellung dafür ("Animator-Dauer" aus) würde sonst auch jede Animation in Lumen abschalten.
 */
object LumenMotion : MotionDurationScale {
    override var scaleFactor by mutableFloatStateOf(1f)
        private set

    /** @param own true = immer normales Tempo, false = wie in Android eingestellt. */
    fun update(context: Context, own: Boolean) {
        scaleFactor = if (own) 1f else runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
    }
}

/** Wie setContent, aber alle Animationen darin folgen [LumenMotion]. */
@OptIn(ExperimentalComposeUiApi::class)
fun ComponentActivity.setLumenContent(content: @Composable () -> Unit) {
    setContent(window.decorView.createLifecycleAwareWindowRecomposer(LumenMotion, lifecycle), content)
}

/**
 * Rückkehr zum Startscreen: Das mittlere Band gleitet von rechts heran, die Tür steigt auf und
 * die Ziffern federn hoch. Kurz, weil man das oft sieht. Im Ruhezustand steht alles auf 1.
 *
 * Die Ausgangslage wird schon beim Verlassen gesetzt, während Lumen unsichtbar ist. So beginnt
 * gleich der erste Frame richtig, statt kurz die fertige Uhr zu zeigen und dann zurückzuspringen.
 */
@Stable
class HomeArrival {
    val band = Animatable(1f)
    val door = Animatable(1f)
    val digits = Animatable(1f)

    suspend fun prepare() = all(0f)
    suspend fun finish() = all(1f)

    suspend fun play() = coroutineScope {
        launch { band.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 420f)) }
        launch { door.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 380f)) }
        delay(40)
        launch { digits.animateTo(1f, spring(dampingRatio = 0.66f, stiffness = 340f)) }
    }

    private suspend fun all(value: Float) {
        band.snapTo(value)
        door.snapTo(value)
        digits.snapTo(value)
    }
}
