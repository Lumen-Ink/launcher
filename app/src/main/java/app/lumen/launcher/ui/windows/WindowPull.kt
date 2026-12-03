package app.lumen.launcher.ui.windows

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import app.lumen.launcher.ui.control.CloseRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Von welcher Seite ein Fenster ohne Kachel kommt. Dorthin lässt es sich auch wieder wegwischen. */
enum class WindowEdge { BOTTOM, TOP, LEFT, RIGHT }

/**
 * Wischt ein Fenster dorthin zurück, wo es hergekommen ist: seitlich geöffnete zur Seite,
 * die Mitteilungen nach oben. Geöffnet wird dagegen vom Startscreen aus (siehe LauncherRoot).
 *
 * Für die Mitteilungen gelten dieselben Regeln wie bei der Steuerung: Ein Wisch, der gerade noch
 * gescrollt hat, schiebt sie nie zu. Am Ende der Liste muss man neu ansetzen.
 *
 * @param dp Pixel je dp
 */
internal class WindowPull(
    private val motion: WindowMotion,
    private val scope: CoroutineScope,
    private val dp: Float,
    private val onClose: () -> Unit,
) {
    private var active = false
    private var value = 1f
    private var scrolled = false
    private var travel = 0f

    /** +1 = Bewegung nach unten oder rechts öffnet das Fenster weiter. */
    private val sign: Float get() = if (motion.edge == WindowEdge.RIGHT) -1f else 1f

    fun drag(delta: Float) {
        if (!active) {
            if (motion.pulling) return // wird gerade erst aufgezogen
            active = true
            value = motion.fraction
            motion.pulling = true
        }
        value = (value + sign * delta / motion.travel).coerceIn(0f, 1f)
        val next = value
        scope.launch { if (active) motion.progress.snapTo(next) }
    }

    fun stop(velocity: Float) {
        if (!active) return
        active = false
        val speed = sign * velocity / dp // negativ = in Richtung zu
        if (closes(speed, value)) onClose()
        motion.pulling = false
    }

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            travel = (travel + available.y).coerceAtMost(0f)
            if (!active) return Offset.Zero
            drag(available.y)
            return Offset(0f, available.y)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            if (consumed.y != 0f) scrolled = true
            if (available.y >= 0f || scrolled) return Offset.Zero
            drag(available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            val strong = CloseRules.strong(available.y / dp, travel / dp)
            scrolled = false
            travel = 0f
            if (active) {
                stop(available.y)
                return available
            }
            if (!strong) return Velocity.Zero
            onClose()
            return available
        }
    }

    internal companion object {
        /** @param speed dp/s, negativ = in Richtung zu. [value]: 1 = ganz offen. */
        fun closes(speed: Float, value: Float) = (speed < -700f && value < 0.98f) || (speed < 300f && value < 0.7f)

        /** Beim Aufziehen: positives Tempo = in Richtung offen. */
        fun opens(speed: Float, value: Float) = speed > 500f || (speed > -300f && value > 0.22f)
    }
}
