package app.lumen.launcher.ui.windows

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.lumen.launcher.ui.components.Handle
import app.lumen.launcher.ui.effects.SeasonEffectLayer
import app.lumen.launcher.ui.theme.SeasonEffect
import app.lumen.launcher.ui.theme.SlabColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Die angetippte Kachel: Von dort wächst das Fenster und dorthin kehrt es zurück. */
class WindowOrigin(val bounds: Rect, val color: Color)

/**
 * Bewegung des Launcher-Fensters. Der Wert wird nur beim Zeichnen gelesen – auch von der
 * App-Ansicht dahinter, die im selben Takt zurücktritt.
 */
@Stable
class WindowMotion {
    /** 0 = zu (Kachel), 1 = ganz offen. Darf beim Öffnen minimal überschwingen. */
    val progress = Animatable(0f)

    /** null = keine Kachel: Das Fenster gleitet als Platte von unten herein und wieder hinaus. */
    var origin by mutableStateOf<WindowOrigin?>(null)

    /** Ohne Kachel: Von dieser Seite kommt das Fenster. Von oben wird es aufgedeckt, der Titel ist also gleich zu sehen. */
    var edge by mutableStateOf(WindowEdge.BOTTOM)

    /** Von oben füllt es wie die Steuerung nur einen Teil des Bildschirms. */
    val panel: Boolean get() = origin == null && edge == WindowEdge.TOP
    val share: Float get() = if (panel) PANEL_SHARE else 1f

    internal var hostSize = IntSize(1, 1)

    /** Strecke in px von ganz zu bis ganz offen. */
    internal val travel: Float
        get() = (if (edge == WindowEdge.TOP) hostSize.height * share else hostSize.width.toFloat()).coerceAtLeast(1f)

    /** Das Fenster hängt gerade am Finger. Erst danach bewegt es sich wieder von selbst. */
    var pulling by mutableStateOf(false)

    val fraction: Float get() = progress.value.coerceIn(0f, 1f)

    /**
     * Unterwegs als fertiges Bild auf der GPU skalieren, statt Text und Formen in jeder Zwischengröße
     * neu zu zeichnen. In Ruhe normal zeichnen: gestochen scharf und ohne zusätzlichen Speicher.
     */
    val compositing: CompositingStrategy
        get() = if (fraction > 0f && fraction < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto

    internal fun frame(size: Size): Rect {
        val w = size.width
        val h = size.height
        val start = origin?.bounds ?: when (edge) {
            WindowEdge.BOTTOM -> Rect(0f, h, w, h * 2)
            WindowEdge.TOP -> Rect(0f, 0f, w, 0f)
            WindowEdge.LEFT -> Rect(-w, 0f, 0f, h)
            WindowEdge.RIGHT -> Rect(w, 0f, w * 2, h)
        }
        return lerp(start, Rect(0f, 0f, w, h * share), fraction)
    }
}

/** Ein Ausschnitt an beliebiger Stelle der Ebene. Pro Bild neu, damit Compose den Umriss aktualisiert. */
private class FrameShape(private val rect: Rect, private val radius: Float, private val top: Float = radius) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(
            RoundRect(
                rect, topLeft = CornerRadius(top), topRight = CornerRadius(top),
                bottomRight = CornerRadius(radius), bottomLeft = CornerRadius(radius),
            )
        )
}

/**
 * Schließt das Fenster der Ebene, in der ein Inhalt gerade steht. Für Inhalte, die in mehreren
 * Ebenen vorkommen können (Mitteilungen auch über einem anderen Fenster, siehe TopEdgePull).
 */
val LocalWindowClose = staticCompositionLocalOf<() -> Unit> { {} }

/** true = das Fenster dieser Ebene kommt als Platte von oben ([WindowMotion.panel]). */
val LocalWindowPanel = compositionLocalOf { false }

/** false = das Fenster dieser Ebene geht gerade zu. */
val LocalWindowOpen = compositionLocalOf { true }

/** Höhe der Mitteilungen, wenn sie von oben kommen. Darunter bleibt der Startscreen zu sehen. */
private const val PANEL_SHARE = 0.76f

private val OpenSpec = spring<Float>(dampingRatio = 0.88f, stiffness = 320f)
private val CloseSpec = spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.004f)

/**
 * Ein Launcher-Fenster: wächst aus seiner Kachel (oder gleitet von unten herein), blockiert
 * Berührungen für alles darunter und folgt beim Schließen der Zurück-Geste.
 */
@Composable
fun WindowHost(
    kind: WindowKind?,
    motion: WindowMotion,
    onClose: () -> Unit,
    effect: SeasonEffect = SeasonEffect.NONE,
    effectAmount: Float = 1f,
    content: @Composable (WindowKind) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val shown = rememberLast(kind)
    val previous = remember { arrayOfNulls<WindowKind>(1) }
    val visible by remember(motion) { derivedStateOf { motion.progress.value > 0.001f } }
    val close by rememberUpdatedState(onClose)
    val closeNow = remember { { close() } }
    val dp = LocalDensity.current.density
    val pull = remember(motion, dp) { WindowPull(motion, scope, dp) { close() } }
    val showEffect by remember(motion) { derivedStateOf { motion.fraction > 0.8f } }

    LaunchedEffect(kind, motion.pulling) {
        if (kind != null) {
            // Anderes Fenster, während das alte noch zugeht → von vorn beginnen.
            if (previous[0] != kind) motion.progress.snapTo(0f)
            previous[0] = kind
            if (motion.pulling) return@LaunchedEffect
            withFrameNanos { } // erst den Inhalt aufbauen, dann bewegen – sonst stockt der Anfang
            motion.progress.animateTo(1f, OpenSpec)
        } else if (motion.progress.value > 0f) {
            focusManager.clearFocus() // Tastatur gleich mit schließen
            motion.progress.animateTo(0f, CloseSpec)
        }
    }

    if (shown == null || (kind == null && !visible)) return

    PredictiveBackHandler(enabled = kind != null) { events ->
        try {
            events.collect { motion.progress.snapTo(1f - 0.14f * it.progress) }
            onClose()
        } catch (e: CancellationException) {
            scope.launch { motion.progress.animateTo(1f, OpenSpec) }
            throw e
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 0.55f * motion.fraction }
            .background(Color.Black)
            // Nichts darunter antippbar. Füllt das Fenster nicht alles aus, schließt ein Tipp daneben es.
            .pointerInput(motion) { detectTapGestures { if (motion.panel) close() } }
            .draggable(
                orientation = Orientation.Vertical,
                enabled = kind != null && motion.panel,
                state = rememberDraggableState { pull.drag(it) },
                onDragStopped = { pull.stop(it) },
            )
    )
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = motion.fraction
                val start = if (motion.origin != null) 16.dp.toPx() else 32.dp.toPx()
                // Unterwegs deutlich rund, ganz offen eckig
                val radius = lerp(start, 36.dp.toPx(), p) * ((1f - p) * 10f).coerceAtMost(1f)
                shape = if (motion.panel) FrameShape(motion.frame(size), 32.dp.toPx(), top = 0f) else FrameShape(motion.frame(size), radius)
                clip = true
                // Auf den letzten Metern in die echte Kachel überblenden
                alpha = if (motion.origin != null) (p / 0.12f).coerceAtMost(1f) else 1f
            }
            .drawBehind {
                drawRect(lerp(motion.origin?.color ?: SlabColors.Night, SlabColors.Night, (motion.fraction * 2f).coerceAtMost(1f)))
            }
            .onSizeChanged { motion.hostSize = it }
            .pointerInput(Unit) { detectTapGestures { } } // nichts darunter antippbar
            // Was der Inhalt nicht selbst braucht (z. B. zum Scrollen), schiebt das Fenster zurück.
            .draggable(
                orientation = Orientation.Horizontal,
                enabled = kind != null && motion.origin == null && (motion.edge == WindowEdge.LEFT || motion.edge == WindowEdge.RIGHT),
                state = rememberDraggableState { pull.drag(it) },
                onDragStopped = { pull.stop(it) },
            )
            .draggable(
                orientation = Orientation.Vertical,
                enabled = kind != null && motion.panel,
                state = rememberDraggableState { pull.drag(it) },
                onDragStopped = { pull.stop(it) },
            )
            .then(if (motion.panel) Modifier.nestedScroll(pull.connection) else Modifier)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Inhalt bleibt in voller Größe aufgebaut und wird nur skaliert → kein neues Layout pro Bild.
                    val frame = motion.frame(size)
                    val scale = frame.width / size.width.coerceAtLeast(1f)
                    compositingStrategy = motion.compositing
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = frame.left
                    translationY = frame.top
                    alpha = if (motion.origin != null) ((motion.fraction - 0.12f) / 0.33f).coerceIn(0f, 1f) else 1f
                }
        ) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(motion.share)) {
                Box(Modifier.fillMaxSize().padding(bottom = if (motion.panel) 28.dp else 0.dp)) {
                    CompositionLocalProvider(LocalWindowClose provides closeNow, LocalWindowPanel provides motion.panel, LocalWindowOpen provides (kind != null)) {
                        content(shown)
                    }
                }
                if (motion.panel) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)) { Handle(SlabColors.Cream) }
            }
        }
        // Saison-Deko liegt über dem Fenster, nimmt aber keine Berührungen an. Eigene Ebene und erst
        // gegen Ende: Sie ändert sich in jedem Bild und würde das fertige Bild des Inhalts verwerfen.
        if (showEffect) {
            SeasonEffectLayer(
                effect = effect,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = ((motion.fraction - 0.8f) / 0.2f).coerceIn(0f, 1f) },
                amount = effectAmount,
            )
        }
    }
}

/**
 * Seitenwechsel im Fenster: Die neue Seite schiebt sich wie eine Karte von rechts darüber, beim
 * Zurückgehen gleitet sie wieder weg. Die untere wandert langsamer mit. Die obere Seite blendet
 * bewusst nicht. Seiten brauchen einen deckenden Grund.
 */
internal fun pageTransition(forward: Boolean): ContentTransform {
    val slide = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 380f,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    val fade = spring<Float>(stiffness = 380f)
    return if (forward) {
        ContentTransform(
            targetContentEnter = slideInHorizontally(slide) { it },
            initialContentExit = slideOutHorizontally(slide) { -it / 4 } + fadeOut(fade, targetAlpha = 0.4f),
            targetContentZIndex = 1f,
            sizeTransform = null,
        )
    } else {
        ContentTransform(
            targetContentEnter = slideInHorizontally(slide) { -it / 4 } + fadeIn(fade, initialAlpha = 0.4f),
            initialContentExit = slideOutHorizontally(slide) { it },
            targetContentZIndex = 0f,
            sizeTransform = null,
        )
    }
}

/** Der letzte Wert ungleich null – damit Ausblendendes seinen Inhalt bis zum Ende behält. */
@Composable
internal fun <T : Any> rememberLast(value: T?): T? {
    val last = remember { mutableListOf<T>() }
    if (value != null) {
        last.clear()
        last += value
    }
    return value ?: last.firstOrNull()
}
