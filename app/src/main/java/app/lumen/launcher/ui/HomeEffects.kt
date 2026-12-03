package app.lumen.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Beim Anstecken steigt eine Platte bis zum Akkustand und verschwindet von selbst wieder.
 * @param trigger wird bei jedem Anstecken hochgezählt, 0 = noch nie
 */
@Composable
fun ChargeOverlay(trigger: Int, level: Float) {
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    val alpha = remember { Animatable(0f) }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        rise.snapTo(0f)
        launch { alpha.animateTo(1f, tween(180)) }
        rise.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 60f))
        delay(700)
        alpha.animateTo(0f, tween(320))
    }
    val visible by remember { derivedStateOf { alpha.value > 0.001f } }
    if (!visible) return
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.value }
            .pointerInput(Unit) { detectTapGestures { scope.launch { alpha.animateTo(0f, tween(160)) } } },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(SlabColors.Night)
            val r = CornerRadius(40.dp.toPx())
            // Auch fast leer bleibt ein Rand der Platte sichtbar.
            val h = size.height * level.coerceIn(0.06f, 1f) * rise.value.coerceAtLeast(0f)
            val extra = r.y * 2
            drawRoundRect(accent.middle, topLeft = Offset(0f, size.height - h - 26.dp.toPx() * rise.value), size = Size(size.width, h + extra), cornerRadius = r)
            drawRoundRect(accent.bottom, topLeft = Offset(0f, size.height - h), size = Size(size.width, h + extra), cornerRadius = r)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Der Grund kann dunkel oder farbig sein, deshalb eine eigene Platte für die Zahl.
            Box(
                Modifier.graphicsLayer {
                    val s = 0.8f + 0.2f * rise.value
                    scaleX = s
                    scaleY = s
                },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.matchParentSize()) { drawRoundRect(SlabColors.Black, cornerRadius = CornerRadius(34.dp.toPx())) }
                Column(
                    Modifier.padding(horizontal = 34.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SlabIcon(Icons.Rounded.Bolt, accent.bottom, size = 40.dp)
                    BasicText(
                        "${(level * 100 * rise.value.coerceIn(0f, 1f)).roundToInt()} %",
                        style = SlabType.Headline.copy(color = SlabColors.Cream, fontSize = 60.sp, lineHeight = 66.sp),
                    )
                }
            }
        }
    }
}

/**
 * Bei einer neuen Mitteilung läuft kurz Farbe um den Displayrand. Zeigt keinen Inhalt und nimmt keine Berührungen an.
 * @param trigger wird bei jeder neuen Mitteilung hochgezählt, 0 = noch nie
 */
@Composable
fun GlowBorder(trigger: Int) {
    val accent = LocalAccent.current
    val run = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        run.snapTo(0f)
        run.animateTo(1f, tween(1_700, easing = FastOutSlowInEasing))
    }
    val visible by remember { derivedStateOf { run.value < 1f } }
    if (!visible) return
    val outline = remember { Path() }
    val part = remember { Path() }
    val measure = remember { PathMeasure() }
    Canvas(Modifier.fillMaxSize()) {
        val width = 6.dp.toPx()
        val inset = width / 2 + 1.dp.toPx()
        outline.rewind()
        outline.addRoundRect(
            RoundRect(Rect(inset, inset, size.width - inset, size.height - inset), CornerRadius(38.dp.toPx()))
        )
        measure.setPath(outline, false)
        val total = measure.length
        val t = run.value
        // Wächst am Anfang an und läuft am Ende aus.
        val piece = total * 0.2f * minOf(1f, t * 5f, (1f - t) * 4f)
        listOf(accent.top, accent.middle, accent.bottom).forEachIndexed { i, color ->
            val from = total * ((t * 1.3f + i / 3f) % 1f)
            part.rewind()
            measure.getSegment(from, minOf(from + piece, total), part, true)
            // Über den Anfangspunkt des Pfads hinweg weiterzeichnen
            if (from + piece > total) measure.getSegment(0f, from + piece - total, part, true)
            drawPath(part, color, style = Stroke(width, cap = StrokeCap.Round))
        }
    }
}
