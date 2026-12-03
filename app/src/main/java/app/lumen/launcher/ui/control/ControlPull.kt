package app.lumen.launcher.ui.control

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import app.lumen.launcher.ui.SheetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Wann sich die Steuerung schließt. Strecken in dp, Tempo in dp/s, nach oben = negativ. */
internal object CloseRules {
    private const val STRONG_SPEED = 4_800f
    private const val STRONG_DISTANCE = 260f

    /**
     * Der kräftige Wisch, der von jeder Stelle aus schließt: sehr schnell und lang.
     * Nur das Tempo reicht nicht, denn kurze Scroll-Wische sind oft genauso schnell.
     */
    fun strong(speed: Float, distance: Float) = speed <= -STRONG_SPEED && distance <= -STRONG_DISTANCE

    /** Aufgeklappt, am Ende des Inhalts neu angesetzt und nach oben geschoben. [progress]: 1 = ganz offen. */
    fun pushed(speed: Float, progress: Float) = progress < 0.72f || (speed < -2_400f && progress < 0.88f)
}

/**
 * Zwei Stufen der Steuerung. Was der Inhalt nicht selbst zum Scrollen braucht, landet hier:
 *  • Nach unten ziehen dehnt die Platte und klappt sie auf ([expanded]).
 *  • Nach oben ziehen schiebt sie zurück zum Startscreen. Aufgeklappt muss man dafür am Ende des
 *    Inhalts neu ansetzen: Ein Wisch, der gerade noch gescrollt hat, verschiebt sie nie.
 *  • Ein langer, sehr schneller Wisch nach oben schließt sie von jeder Stelle aus ([CloseRules]).
 *
 * @param dp Pixel je dp
 */
@Stable
class ControlPull(
    private val sheet: SheetState,
    private val scope: CoroutineScope,
    private val dp: Float,
    private val onExpand: () -> Unit,
) {
    var expanded by mutableStateOf(false)
        private set

    private val expandPx = 56f * dp // so weit muss man ziehen, damit sie aufklappt
    private val expandSpeed = 910f * dp // oder kürzer, aber mit Schwung
    private val stretch = Animatable(0f)
    private var pulled = 0f

    // Gilt jeweils für eine Berührung
    private var scrolled = false
    private var travel = 0f

    /** Dehnung der untersten Platte in px. Wird nach unten immer zäher. */
    val stretchPx: Float get() = stretch.value

    fun drag(deltaY: Float) {
        if (sheet.isDragging || (deltaY < 0f && pulled <= 0f)) {
            sheet.dragBy(deltaY)
            return
        }
        pulled = (pulled + deltaY).coerceAtLeast(0f)
        val value = expandPx * 0.6f * (pulled / (pulled + expandPx))
        scope.launch { stretch.snapTo(value) }
    }

    fun stop(velocityY: Float) {
        if (sheet.isDragging) {
            // Aufgeklappt ist sie sehr hoch. Die halbe Höhe ziehen zu müssen, wäre zu weit.
            when {
                !expanded || velocityY > 0f -> sheet.settle(velocityY)
                CloseRules.pushed(velocityY / dp, sheet.progress) -> sheet.close()
                else -> sheet.open()
            }
        } else if (!expanded && (pulled > expandPx || (pulled > expandPx * 0.2f && velocityY > expandSpeed))) {
            expanded = true
            onExpand()
        }
        pulled = 0f
        scope.launch { stretch.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 420f)) }
    }

    /** Sobald die Steuerung zu ist: Beim nächsten Öffnen beginnt sie wieder klein. */
    fun reset() {
        expanded = false
        pulled = 0f
        scrolled = false
        travel = 0f
    }

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            travel = (travel + available.y).coerceAtMost(0f) // Strecke am Stück nach oben
            // Hat das Ziehen einmal begonnen, gehört der Finger bis zum Loslassen der Platte.
            if (!sheet.isDragging && pulled <= 0f) return Offset.Zero
            drag(available.y)
            return Offset(0f, available.y)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            if (consumed.y != 0f) scrolled = true
            if (available.y == 0f) return Offset.Zero
            if (expanded && available.y > 0f) return Offset.Zero // oben angekommen, weiter aufklappen geht nicht
            if (scrolled && available.y < 0f) return Offset.Zero // Ende beim Scrollen erreicht: nicht gleich schließen
            drag(available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            val strong = CloseRules.strong(available.y / dp, travel / dp)
            scrolled = false
            travel = 0f
            if (sheet.isDragging || pulled > 0f) {
                stop(available.y)
                return available
            }
            if (strong) {
                sheet.close()
                return available
            }
            return Velocity.Zero
        }
    }
}
