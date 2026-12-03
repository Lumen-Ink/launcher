package app.lumen.launcher.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType

/*
 * Alle Ladeanimationen laufen endlos. Deshalb nur anzeigen, solange wirklich gewartet wird,
 * sonst zeichnet der Launcher ständig neu und kostet Akku.
 */

/** Zwei kleine Platten, die sich abwechselnd heben. Für Zeilen und Kacheln. */
@Composable
fun BusyBars(ink: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "busy")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "busy")
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(2) { i ->
            Box(
                Modifier
                    .size(width = 5.dp, height = 14.dp)
                    .graphicsLayer { scaleY = 0.4f + 0.6f * (if (i == 0) p else 1f - p) }
                    .clip(CircleShape)
                    .background(ink)
            )
        }
    }
}

/** Drei Platten in den Theme-Farben gleiten nacheinander herein und wieder hinaus. */
@Composable
fun SlabLoader(modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val t = rememberInfiniteTransition(label = "loader")
    val time by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_500, easing = LinearEasing)), label = "loader")
    Canvas(modifier.size(width = 76.dp, height = 52.dp).clip(RoundedCornerShape(16.dp))) {
        val gap = 5.dp.toPx()
        val h = (size.height - 2 * gap) / 3f
        val r = CornerRadius(h / 2f)
        listOf(accent.top, accent.middle, accent.bottom).forEachIndexed { i, color ->
            // Je Platte: 0–30 % hinein, dann stehen bleiben, 60–90 % hinaus.
            val p = (time - i * 0.1f + 1f) % 1f
            val x = when {
                p < 0.3f -> -(1f - FastOutSlowInEasing.transform(p / 0.3f))
                p < 0.6f -> 0f
                p < 0.9f -> FastOutSlowInEasing.transform((p - 0.6f) / 0.3f)
                else -> 1f
            }
            drawRoundRect(color, topLeft = Offset(x * size.width * 1.05f, i * (h + gap)), size = Size(size.width, h), cornerRadius = r)
        }
    }
}

/** Ersetzt einen einfachen "Lädt …"-Text in einer sonst leeren Liste. */
@Composable
fun LoadingMessage(text: String, ink: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SlabLoader()
        Spacer(Modifier.height(18.dp))
        BasicText(text, style = SlabType.Body.copy(color = ink.copy(alpha = 0.6f)))
    }
}

enum class LoadPhase { BUSY, DONE, FAILED }

/** Karte für einen Vorgang, auf den man wartet: WLAN-Wellen, dazu Titel und Text. */
@Composable
fun WaveCard(phase: LoadPhase, title: String, text: String, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val color = when (phase) {
        LoadPhase.BUSY -> SlabColors.Cream
        LoadPhase.DONE -> accent.bottom
        LoadPhase.FAILED -> accent.top
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(color).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Waves(phase, SlabColors.Black)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            BasicText(title, style = SlabType.Title.copy(color = SlabColors.Black), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(text, style = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.75f)), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Waves(phase: LoadPhase, ink: Color) {
    val wave = remember { Animatable(0f) }
    LaunchedEffect(phase) {
        if (phase == LoadPhase.BUSY) {
            wave.snapTo(0f)
            wave.animateTo(4f, infiniteRepeatable(tween(1_250, easing = LinearEasing)))
        } else {
            wave.animateTo(if (phase == LoadPhase.DONE) 4f else 0f, spring(dampingRatio = 0.7f, stiffness = 260f))
        }
    }
    Canvas(Modifier.size(width = 54.dp, height = 44.dp)) {
        val base = Offset(size.width / 2f, size.height - 6.dp.toPx())
        drawCircle(ink, 5.dp.toPx(), base)
        for (i in 1..3) {
            val strength = (wave.value - (i - 0.5f)).coerceIn(0f, 1f)
            val r = i * 11.dp.toPx()
            drawArc(
                ink.copy(alpha = 0.15f + 0.85f * strength),
                startAngle = 225f, sweepAngle = 90f, useCenter = false,
                topLeft = Offset(base.x - r, base.y - r), size = Size(2 * r, 2 * r),
                style = Stroke(5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}
