package app.lumen.launcher.ui.effects

import android.os.SystemClock
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.lumen.launcher.ui.LumenMotion
import app.lumen.launcher.ui.theme.SeasonEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Ein Partikel: alles in Bruchteilen der Fläche bzw. pro Sekunde, Position wird aus der Zeit berechnet. */
private class P(
    val x: Float, val y: Float, val speed: Float, val size: Float,
    val phase: Float, val sway: Float, val spin: Float, val color: Color,
) {
    /** Alpha einmalig vorberechnen – sonst entsteht pro Partikel und Frame ein neues Color-Objekt. */
    fun withAlpha(a: Float) = P(x, y, speed, size, phase, sway, spin, color.copy(alpha = a))

    fun at(x: Float, y: Float) = P(x, y, speed, size, phase, sway, spin, color)
}

/**
 * Saison-Deko über den Uhr-Bändern. Die Zeit wird nur in der Draw-Phase gelesen,
 * es gibt keine Recomposition pro Frame. Akku: höchstens etwa 30 Bilder/s (siehe [effectWaitMillis]),
 * nur solange Lumen im Vordergrund ist, in den letzten
 * 30 s berührt wurde ([IdleGate]).
 */
@Composable
fun SeasonEffectLayer(effect: SeasonEffect, modifier: Modifier = Modifier, amount: Float = 1f, skier: Boolean = false) {
    if (effect == SeasonEffect.NONE) return
    if (LumenMotion.scaleFactor == 0f) return
    val time = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(effect, skier, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                // Länger nicht berührt: stehen bleiben, ohne Schleife und ohne Bilder, bis zur nächsten Berührung.
                val seen = EffectIdle.wakeups.value
                if (EffectIdle.isIdle(SystemClock.uptimeMillis())) EffectIdle.wakeups.first { it != seen }
                // Weiter beim letzten Stand, damit nach einer Pause nichts an den Anfang springt.
                val start = withFrameNanos { it } - (time.floatValue * 1_000_000_000L).toLong()
                while (!EffectIdle.isIdle(SystemClock.uptimeMillis())) {
                    // Der Skifahrer ist schnell – solange er fährt, flüssiger.
                    val fast = skier && effect == SeasonEffect.SKI && skierVisible(time.floatValue)
                    delay(effectWaitMillis(System.nanoTime(), if (fast) SKIER_STEP_NANOS else EFFECT_STEP_NANOS))
                    withFrameNanos { time.floatValue = (it - start) / 1_000_000_000f }
                }
            }
        }
    }
    val particles = remember(effect, amount) { particlesFor(effect, amount) }

    Spacer(
        // Eigene Ebene: Jedes neue Bild zeichnet nur die Deko neu, nicht die Fläche darunter.
        modifier.graphicsLayer().drawWithCache {
            val bat = batPath()
            onDrawBehind {
                if (skier && effect == SeasonEffect.SKI) drawSkier(time.floatValue)
                drawEffect(effect, particles, time.floatValue, bat)
            }
        }
    )
}

private const val EFFECT_STEP_NANOS = 33_333_333L // ~30 Bilder/s
private const val SKIER_STEP_NANOS = 16_666_667L // ~60 Bilder/s

/**
 * Wartezeit bis zur nächsten Taktgrenze. Alle Deko-Ebenen richten sich nach derselben Uhr und zeichnen
 * deshalb im selben Bild – zwei Ebenen verdoppeln die Bildrate nicht.
 */
internal fun effectWaitMillis(nowNanos: Long, stepNanos: Long): Long = (stepNanos - nowNanos % stepNanos + 999_999) / 1_000_000

/** Ein einzelnes Standbild des Effekts (z. B. für das Hintergrundbild). */
fun DrawScope.drawSeasonFrame(effect: SeasonEffect, amount: Float = 1f, time: Float = 7.3f) {
    if (effect == SeasonEffect.NONE) return
    drawEffect(effect, particlesFor(effect, amount), time, batPath())
}

private fun DrawScope.drawEffect(effect: SeasonEffect, particles: List<P>, t: Float, bat: Path) {
    when (effect) {
        SeasonEffect.SNOW -> drawSnow(particles, t, wind = 0f)
        SeasonEffect.SKI -> drawSnow(particles, t, wind = 0.09f)
        SeasonEffect.CONFETTI -> drawConfetti(particles, t)
        SeasonEffect.BATS -> drawBats(particles, t, bat)
        SeasonEffect.EGGS -> drawEggs(particles, t)
        SeasonEffect.NONE -> Unit
    }
}

private fun particlesFor(effect: SeasonEffect, amount: Float): List<P> {
    val r = Random(effect.ordinal * 31 + 7)
    fun list(n: Int, colors: List<Color>, speed: ClosedFloatingPointRange<Float>, size: ClosedFloatingPointRange<Float>) =
        List(n) {
            P(
                x = r.nextFloat(), y = r.nextFloat(),
                speed = speed.start + r.nextFloat() * (speed.endInclusive - speed.start),
                size = size.start + r.nextFloat() * (size.endInclusive - size.start),
                phase = r.nextFloat() * 2f * PI.toFloat(),
                sway = 0.4f + r.nextFloat() * 1.2f,
                spin = (r.nextFloat() - 0.5f) * 540f,
                color = colors[r.nextInt(colors.size)],
            )
        }
    return when (effect) {
        SeasonEffect.SNOW ->
            list((80 * amount).roundToInt(), listOf(Color.White), 0.035f..0.09f, 1.5f..4f)
                .spreadEvenly()
                .map { it.withAlpha(0.55f + 0.4f * (it.size / 4f).coerceAtMost(1f)) }
        SeasonEffect.SKI ->
            list(130, listOf(Color.White), 0.06f..0.16f, 1.2f..3.6f)
                .spreadEvenly()
                .map { it.withAlpha(0.55f + 0.4f * (it.size / 3.6f).coerceAtMost(1f)) }
        SeasonEffect.CONFETTI -> list(
            70,
            listOf(Color(0xFF111111), Color.White, Color(0xFFF2C14E), Color(0xFFFF6FB5), Color(0xFF8FA6FF)),
            0.05f..0.12f, 4f..8f,
        )
        SeasonEffect.BATS -> list(8, listOf(Color(0xFF111111)), 0.025f..0.06f, 14f..24f)
        SeasonEffect.EGGS -> list(
            11,
            listOf(Color(0xFFFF8FB8), Color(0xFF7CC8F2), Color(0xFFFFD34D), Color(0xFF9BDB8A), Color(0xFFB79CFF)),
            0.02f..0.045f, 14f..22f,
        )
        SeasonEffect.NONE -> emptyList()
    }
}

/**
 * Verteilt die Startpositionen gleichmäßig über die Fläche (R2-Folge). Reiner Zufall bildet bei
 * wenigen Flocken sichtbare Klumpen und Lücken; diese Folge bleibt bei jeder Anzahl ausgewogen.
 * Größe, Tempo und Schwanken bleiben zufällig, deshalb sieht es nicht nach Raster aus.
 */
private fun List<P>.spreadEvenly(): List<P> = mapIndexed { i, p ->
    p.at(
        x = ((0.5 + (i + 1) * 0.7548776662466927) % 1.0).toFloat(),
        y = ((0.5 + (i + 1) * 0.5698402909980532) % 1.0).toFloat(),
    )
}

/** Wickelt einen Wert auf [−pad, 1+pad], damit Partikel nahtlos wieder hereinkommen. */
private fun wrap(v: Float, pad: Float = 0.05f): Float {
    val span = 1f + 2 * pad
    return ((v + pad) % span + span) % span - pad
}

private fun DrawScope.drawSnow(ps: List<P>, t: Float, wind: Float) {
    val w = size.width
    val h = size.height
    ps.forEach { p ->
        val y = wrap(p.y + t * p.speed)
        val x = wrap(p.x + t * wind * p.speed * 10f) * w + sin(t * p.sway + p.phase) * 14f * density
        drawCircle(p.color, p.size * density, Offset(x, y * h))
    }
}

private const val SKI_EVERY = 16f // Sekunden
private const val SKI_RIDE = 5.5f
private const val SKI_TRAIL = 0.34f // Anteil der Strecke
private const val SKI_STEPS = 60

private fun skierProgress(t: Float) = (t % SKI_EVERY - 2f) / SKI_RIDE

private fun skierVisible(t: Float) = skierProgress(t).let { it > -0.05f && it <= 1f + SKI_TRAIL }

/**
 * Ab und zu fährt jemand in zwei ruhigen Schwüngen quer über die Bänder. Die Figur neigt sich nur
 * leicht in die Kurve, statt der Steigung ganz zu folgen: Sonst kippt sie bei jedem Schwung sichtbar
 * hin und her. Die beiden Spuren laufen dagegen genau parallel zur Kurve.
 */
private fun DrawScope.drawSkier(t: Float) {
    val p = skierProgress(t)
    if (p <= 0f || p > 1f + SKI_TRAIL) return
    val dp = density
    val w = size.width
    val h = size.height
    val turns = 4f * PI.toFloat()
    val swing = 13f * dp
    fun at(q: Float) = Offset((-0.15f + 1.3f * q) * w, h * (0.3f + 0.32f * q) + sin(q * turns) * swing)
    /** Richtung der Kurve, genau berechnet statt aus zwei Punkten geschätzt. */
    fun slope(q: Float) = atan2(h * 0.32f + cos(q * turns) * turns * swing, 1.3f * w)

    val step = SKI_TRAIL / SKI_STEPS
    for (i in 0 until SKI_STEPS) {
        val q = p - i * step
        if (q > 1f) continue
        val before = q - step
        if (before < 0f) break
        val fade = 1f - i / SKI_STEPS.toFloat()
        val color = Color.White.copy(alpha = 0.8f * fade * fade)
        val a1 = slope(before)
        val a2 = slope(q)
        for (side in -1..1 step 2) {
            val d = side * 2.8f * dp
            drawLine(
                color,
                at(before) + Offset(-sin(a1) * d, cos(a1) * d),
                at(q) + Offset(-sin(a2) * d, cos(a2) * d),
                1.8f * dp,
                StrokeCap.Round,
            )
        }
    }
    if (p > 1f) return

    val pos = at(p)
    val hill = atan2(h * 0.32f, 1.3f * w)
    val angle = (hill + (slope(p) - hill) * 0.4f) * 180f / PI.toFloat()
    // Geht zwischen den Schwüngen weich in die Knie
    val bend = (1f - cos(p * turns * 2f)) * 1.1f
    rotate(angle, pos) {
        val ink = Color(0xFF111111)
        val jacket = Color(0xFFFF4B3E)
        fun o(x: Float, y: Float) = Offset(pos.x + x * dp, pos.y + y * dp)
        fun line(color: Color, from: Offset, to: Offset, width: Float) = drawLine(color, from, to, width * dp, StrokeCap.Round)
        val hip = o(-5f, -13f + bend)
        val neck = o(5f, -24f + bend)
        val hand = o(13f, -16f + bend)
        line(ink, o(-17f, 0f), o(17f, 0f), 2.6f) // Ski
        line(ink, o(17f, 0f), o(22f, -4f), 2.6f)
        line(ink, hand, o(-13f, -4f), 1.5f) // Stock
        line(ink, o(0f, -2f), o(5f, -9f + bend * 0.6f), 5f) // Beine
        line(ink, o(5f, -9f + bend * 0.6f), hip, 5.5f)
        line(jacket, hip, neck, 9f) // Jacke
        line(jacket, o(4f, -21f + bend), hand, 4f) // Arm
        drawCircle(ink, 5.6f * dp, o(10f, -31f + bend)) // Helm mit Brille
        drawRoundRect(Color(0xFFFFE45C), o(11f, -33f + bend), Size(5.5f * dp, 4f * dp), CornerRadius(2f * dp))
    }
}

private fun DrawScope.drawConfetti(ps: List<P>, t: Float) {
    val w = size.width
    val h = size.height
    ps.forEach { p ->
        val y = wrap(p.y + t * p.speed) * h
        val x = p.x * w + sin(t * p.sway * 1.6f + p.phase) * 22f * density
        val s = p.size * density
        rotate(degrees = p.phase * 57f + t * p.spin, pivot = Offset(x, y)) {
            // "Flattern": Breite pulsiert, als würde das Papier sich drehen
            val flip = abs(sin(t * 3f + p.phase))
            drawRect(p.color, topLeft = Offset(x - s / 2 * flip, y - s * 0.3f), size = Size(s * flip + 1f, s * 0.6f))
        }
    }
}

private fun DrawScope.drawBats(ps: List<P>, t: Float, bat: Path) {
    val w = size.width
    val h = size.height
    ps.forEachIndexed { i, p ->
        // Abwechselnd nach links/rechts, in der oberen Hälfte, leicht auf und ab
        val dir = if (i % 2 == 0) 1f else -1f
        val x = wrap(p.x + dir * t * p.speed, 0.15f) * w
        val y = (0.08f + p.y * 0.55f) * h + sin(t * 1.3f * p.sway + p.phase) * 18f * density
        val flap = 0.35f + 0.65f * abs(sin(t * 9f * p.sway + p.phase))
        val s = p.size * density / 20f
        translate(x, y) {
            scale(scaleX = s * dir, scaleY = s * flap, pivot = Offset.Zero) {
                drawPath(bat, p.color)
            }
        }
    }
}

private val EggLine = Color.White.copy(alpha = 0.85f)
private val EggInk = Color(0xFF111111)

private fun DrawScope.drawEggs(ps: List<P>, t: Float) {
    val w = size.width
    val h = size.height
    ps.forEach { p ->
        // Eier schweben langsam nach oben und schaukeln
        val y = wrap(p.y - t * p.speed, 0.1f) * h
        val x = p.x * w + sin(t * p.sway + p.phase) * 10f * density
        val ew = p.size * density
        val eh = ew * 1.3f
        rotate(degrees = sin(t * 1.4f + p.phase) * 14f, pivot = Offset(x, y)) {
            drawOval(p.color, topLeft = Offset(x - ew / 2, y - eh / 2), size = Size(ew, eh))
            drawLine(EggLine, Offset(x - ew * 0.42f, y), Offset(x + ew * 0.42f, y), strokeWidth = 2f * density, cap = StrokeCap.Round)
            drawOval(EggInk, topLeft = Offset(x - ew / 2, y - eh / 2), size = Size(ew, eh), style = Stroke(1.4f * density))
        }
    }
}

/** Fledermaus-Silhouette, ~40 Einheiten breit, um (0,0) zentriert. */
private fun batPath(): Path = Path().apply {
    moveTo(0f, -3f)
    cubicTo(6f, -10f, 14f, -9f, 20f, -4f)
    cubicTo(16f, -2f, 15f, 2f, 16f, 5f)
    cubicTo(12f, 2f, 8f, 3f, 6f, 6f)
    cubicTo(4f, 3f, 2f, 4f, 0f, 6f)
    cubicTo(-2f, 4f, -4f, 3f, -6f, 6f)
    cubicTo(-8f, 3f, -12f, 2f, -16f, 5f)
    cubicTo(-15f, 2f, -16f, -2f, -20f, -4f)
    cubicTo(-14f, -9f, -6f, -10f, 0f, -3f)
    close()
}
