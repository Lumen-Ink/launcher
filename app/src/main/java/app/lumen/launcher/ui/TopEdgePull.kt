package app.lumen.launcher.ui

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.theme.SeasonEffect
import app.lumen.launcher.ui.windows.WindowEdge
import app.lumen.launcher.ui.windows.WindowHost
import app.lumen.launcher.ui.windows.WindowKind
import app.lumen.launcher.ui.windows.WindowMotion
import app.lumen.launcher.ui.windows.WindowPull
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** So weit unter der Statusleiste beginnt die Geste noch. Darunter gehört der Finger dem Inhalt. */
private val StripBelow = 24.dp

/**
 * Steuerung und Mitteilungen von überall im Launcher aufziehen: Ein Wisch nach unten, der an der
 * Oberkante beginnt, zieht sie über das, was gerade offen ist – Uhr, Stapel, Einstellungen oder ein
 * Fenster. Das bleibt darunter offen; Zuschieben oder Zurück kehrt genau dorthin zurück.
 *
 * Mitteilungen kommen ohne offenes Fenster wie bisher als Launcher-Fenster von oben. Ist schon eines
 * offen, kommen sie in einer eigenen Ebene darüber ([notesOver]) – es gibt nur einen Fensterplatz,
 * und der soll erhalten bleiben.
 *
 * @param window liest das offene Launcher-Fenster, [setWindow] setzt es.
 * @param dp Pixel je dp
 */
@Stable
class TopEdgePull(
    private val control: SheetState,
    private val main: WindowMotion,
    private val scope: CoroutineScope,
    private val view: View,
    private val dp: Float,
    private val window: () -> WindowKind?,
    private val setWindow: (WindowKind?) -> Unit,
) {
    /** true = die Steuerung liegt über Fenstern und Einstellungen, statt darunter. */
    var controlOver by mutableStateOf(false)

    /** Mitteilungen in der eigenen Ebene über einem offenen Fenster. */
    var notesOver by mutableStateOf(false)
        private set
    val notesMotion = WindowMotion().apply { edge = WindowEdge.TOP }

    /** Die gerade gezogenen Mitteilungen, null = es werden keine gezogen. */
    private var pulling: WindowMotion? = null
    private var pulled = 0f

    val pullingNotes: Boolean get() = pulling != null

    /** Mitteilungen gehen über das offene Fenster – außer, es sind selbst die Mitteilungen. */
    internal val notesAllowed: Boolean get() = window() != WindowKind.NOTIFICATIONS

    /**
     * Nur, solange nichts anderes von oben zu sehen ist: Die offene Steuerung und die Mitteilungen haben
     * eigene Gesten zum Aufklappen und Zuschieben, die dürfen nicht abgefangen werden.
     * Ein aus der Steuerung geöffnetes Fenster lässt sie darunter offen – verdeckt zählt sie nicht.
     */
    internal val available: Boolean
        get() {
            val controlHidden = window() != null && !controlOver
            val controlAway = control.progress < 0.001f && !control.isOpen
            return (controlHidden || controlAway) && !control.isDragging &&
                !notesOver && notesMotion.progress.value < 0.001f && pulling == null &&
                !main.pulling && !(window() != null && main.panel)
        }

    fun beginNotes(host: IntSize) {
        val motion = if (window() == null) {
            setWindow(WindowKind.NOTIFICATIONS)
            main
        } else {
            notesOver = true
            notesMotion
        }
        motion.origin = null
        motion.edge = WindowEdge.TOP
        motion.hostSize = host
        motion.pulling = true
        pulling = motion
        pulled = 0f
    }

    /** [delta] positiv = weiter auf */
    fun dragNotes(delta: Float) {
        val motion = pulling ?: return
        pulled = (pulled + delta).coerceAtLeast(0f)
        val value = (pulled / motion.travel).coerceIn(0f, 1f)
        scope.launch { if (motion.pulling) motion.progress.snapTo(value) }
    }

    /** [velocity] positiv = in Richtung auf */
    fun endNotes(velocity: Float) {
        val motion = pulling ?: return
        pulling = null
        val open = WindowPull.opens(velocity / dp, pulled / motion.travel)
        if (motion.pulling) {
            if (open) Haptics.threshold(view)
            else if (motion === main) setWindow(null) else notesOver = false
            motion.pulling = false
        }
    }

    internal fun beginControl(covered: Boolean) {
        // Liegt sie noch offen unter dem Fenster, kommt sie trotzdem von oben herein statt aufzuspringen.
        if (covered && control.progress > 0f) control.dragTo(0f)
        controlOver = covered
    }

    internal fun dragControl(delta: Float) = control.dragBy(delta)
    internal fun endControl(velocity: Float) {
        control.settle(velocity)
        // Kaum bewegt: progress ändert sich nicht, TopEdgeLayers bekäme das Schließen nicht mit.
        if (!control.isOpen && control.progress < 0.01f) controlOver = false
    }

    fun closeNotesOver() {
        notesOver = false
    }

    /** Home-Taste: alles von oben weg. Ohne Animation, wenn Lumen gerade nicht zu sehen ist. */
    fun closeAll(animate: Boolean) {
        notesOver = false
        // Mitten im Zug: sonst bliebe main.pulling stehen und der Streifen wäre dauerhaft aus.
        pulling?.pulling = false
        pulling = null
        controlOver = false
        if (!animate) scope.launch { notesMotion.progress.snapTo(0f) }
    }
}

/**
 * Fängt Wische nach unten ab, die an der Oberkante beginnen (Statusleiste plus [StripBelow]).
 * Gehört an die äußerste Fläche: Im Initial-Durchgang sieht sie jede Berührung vor dem Inhalt.
 * Erst wenn der Finger nach unten wandert, übernimmt sie – Tippen (z. B. Zurück-Knopf im
 * Fensterkopf) und Wische zur Seite oder nach oben bleiben beim Inhalt.
 *
 * Mit [split] (Feature.SPLIT_SWIPE): linke Hälfte → Mitteilungen, rechte → Steuerung.
 * [covered] = ein Fenster oder die Einstellungen sind offen; dann legt sich die Steuerung darüber.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Modifier.topEdgePull(
    pull: TopEdgePull,
    split: Boolean,
    covered: () -> Boolean,
    enabled: () -> Boolean,
): Modifier {
    val density = LocalDensity.current
    val stripPx = WindowInsets.statusBarsIgnoringVisibility.getTop(density) + with(density) { StripBelow.toPx() }
    val strip by rememberUpdatedState(stripPx)
    val splitNow by rememberUpdatedState(split)
    val isCovered by rememberUpdatedState(covered)
    val isEnabled by rememberUpdatedState(enabled)
    return pointerInput(pull) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.y > strip || !isEnabled() || !pull.available) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            var total = Offset.Zero
            var first: PointerInputChange
            while (true) {
                first = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    ?: return@awaitEachGesture
                if (!first.pressed || first.isConsumed) return@awaitEachGesture
                total += first.positionChange()
                if (total.getDistance() < slop) continue
                // Nur ein klarer Wisch nach unten gehört uns.
                if (total.y <= 0f || abs(total.x) > total.y) return@awaitEachGesture
                break
            }
            first.consume()
            val notes = splitNow && down.position.x < size.width / 2f && pull.notesAllowed
            if (notes) pull.beginNotes(size) else pull.beginControl(isCovered())
            val move: (Float) -> Unit = if (notes) pull::dragNotes else { dy -> pull.dragControl(dy) }
            move((total.y - slop).coerceAtLeast(0f))
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            tracker.addPosition(first.uptimeMillis, first.position)
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                tracker.addPosition(change.uptimeMillis, change.position)
                val dy = change.positionChange().y
                change.consume() // auch das Loslassen: Darunter soll kein Tipp ankommen
                if (!change.pressed) break
                move(dy)
            }
            val velocity = tracker.calculateVelocity().y
            if (notes) pull.endNotes(velocity) else pull.endControl(velocity)
        }
    }
}

/**
 * Was [TopEdgePull] über die anderen Ebenen legt: die Mitteilungen über einem offenen Fenster und
 * das Zurück für die Steuerung darüber. Gehört hinter den [WindowHost] des Launchers.
 * [content] = derselbe Fensterinhalt wie im Launcher-Fenster; Schließen und Panel-Form kommen über
 * [app.lumen.launcher.ui.windows.LocalWindowClose] und [app.lumen.launcher.ui.windows.LocalWindowPanel].
 *
 * Zurück-Reihenfolge: Android fragt den zuletzt angemeldeten Handler zuerst. Beide Handler hier
 * werden erst beim Öffnen angemeldet, kommen also vor dem Fenster darunter dran.
 */
@Composable
fun TopEdgeLayers(
    pull: TopEdgePull,
    control: SheetState,
    effect: SeasonEffect,
    effectAmount: Float,
    content: @Composable (WindowKind) -> Unit,
) {
    if (pull.controlOver && control.isOpen) BackHandler { control.close() }
    // Ganz zu → beim nächsten Mal entscheidet die Geste neu, wo die Steuerung liegt.
    LaunchedEffect(pull, control) {
        snapshotFlow { control.progress <= 0.001f && !control.isOpen }
            .filter { it }
            .collect { pull.controlOver = false }
    }
    WindowHost(
        kind = if (pull.notesOver) WindowKind.NOTIFICATIONS else null,
        motion = pull.notesMotion,
        onClose = pull::closeNotesOver,
        effect = effect,
        effectAmount = effectAmount,
        content = content,
    )
}
