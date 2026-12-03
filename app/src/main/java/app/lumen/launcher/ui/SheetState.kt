package app.lumen.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Physik einer Platte. progress: 0 = zu, 1 = offen.
 * Folgt dem Finger 1:1, übernimmt beim Loslassen die Wurfgeschwindigkeit in eine Feder –
 * jede Bewegung fühlt sich "geworfen" statt abgespielt an und ist jederzeit unterbrechbar.
 *
 * @param fromTop true = Platte kommt von oben (Steuerung), false = von unten (App-Stapel).
 */
@Stable
class SheetState(private val scope: CoroutineScope, private val fromTop: Boolean = false) {

    private val anim = Animatable(0f)
    private var dragValue = 0f
    private val sign = if (fromTop) 1f else -1f

    val progress: Float get() = anim.value

    var isOpen by mutableStateOf(false)
        private set

    var isDragging = false
        private set

    /** Strecke in px, die einer vollen Öffnung entspricht. */
    var travelPx = 1f

    /** deltaPx > 0 = Finger bewegt sich nach unten. */
    fun dragBy(deltaPx: Float) {
        if (!isDragging) {
            isDragging = true
            dragValue = anim.value.coerceIn(0f, 1f)
        }
        dragTo(dragValue + sign * deltaPx / travelPx)
    }

    fun dragTo(value: Float) {
        isDragging = true
        dragValue = value.coerceIn(0f, 1f)
        val v = dragValue
        scope.launch { anim.snapTo(v) }
    }

    /** velocityPx in px/s, positiv = nach unten. */
    fun settle(velocityPx: Float) {
        val velocity = sign * velocityPx / travelPx
        val open = when {
            velocity > FLING_THRESHOLD -> true
            velocity < -FLING_THRESHOLD -> false
            else -> dragValue > 0.5f
        }
        animateTo(open, velocity)
    }

    fun open() = animateTo(true, 0f)
    fun close() = animateTo(false, 0f)

    /** Kleiner Feder-Schubs als Hinweis "mich kann man bewegen" (Tipp auf die Tür). */
    fun nudge() {
        if (isOpen || isDragging) return
        scope.launch {
            anim.animateTo(0.07f, spring(dampingRatio = 1f, stiffness = 900f))
            anim.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 320f))
        }
    }

    fun snapClosed() {
        isDragging = false
        isOpen = false
        dragValue = 0f
        scope.launch { anim.snapTo(0f) }
    }

    private fun animateTo(open: Boolean, velocity: Float) {
        isDragging = false
        isOpen = open
        dragValue = if (open) 1f else 0f
        scope.launch {
            anim.animateTo(
                targetValue = if (open) 1f else 0f,
                animationSpec = if (open) OpenSpring else CloseSpring,
                initialVelocity = velocity,
            )
        }
    }

    private companion object {
        const val FLING_THRESHOLD = 0.9f // Öffnungen pro Sekunde
        val OpenSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 420f)
        val CloseSpring = spring<Float>(dampingRatio = 1f, stiffness = 520f)
    }
}
