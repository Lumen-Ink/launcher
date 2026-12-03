package app.lumen.launcher.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.shizuku.PowerKey
import app.lumen.launcher.shizuku.PowerKeyState
import app.lumen.launcher.shizuku.PowerKeyStep
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.flow.first

private const val RESULT_MS = 3_500L
private const val FAILED_MS = 8_000L

private fun PowerKeyState.busy() = this is PowerKeyState.Starting || this == PowerKeyState.Stopping

/** So lange bleibt ein Schritt mindestens zu sehen, damit die Animation auch bei einem schnellen Start ganz läuft. */
private fun PowerKeyState.minMs(): Long = when {
    this is PowerKeyState.Starting && step != PowerKeyStep.HELPER -> 800
    else -> 1_250
}

/**
 * Was die Karte als Nächstes zeigt. Sie darf dem echten Zustand hinterherlaufen, ihm aber nie
 * voraus sein: "Bereit" kommt erst, wenn die Taste wirklich läuft.
 */
internal fun nextShown(shown: PowerKeyState, actual: PowerKeyState, on: Boolean): PowerKeyState {
    if (!on) return if (actual == PowerKeyState.Off || actual is PowerKeyState.Failed) actual else PowerKeyState.Stopping
    if (shown !is PowerKeyState.Starting) return shown
    fun following(attempt: Int) = PowerKeyState.Starting(PowerKeyStep.entries[shown.step.ordinal + 1], attempt)
    return when (actual) {
        is PowerKeyState.Failed, PowerKeyState.Waiting -> actual
        PowerKeyState.On -> if (shown.step == PowerKeyStep.entries.last()) actual else following(shown.attempt)
        is PowerKeyState.Starting -> when {
            actual.attempt != shown.attempt -> PowerKeyState.Starting(PowerKeyStep.HELPER, actual.attempt)
            actual.step > shown.step -> following(shown.attempt)
            else -> shown
        }
        // Noch vom Stand vor dem Tipp
        PowerKeyState.Off, PowerKeyState.Stopping -> shown
    }
}

/** Über Frames statt delay(): Ist Lumen nicht zu sehen, wartet die Karte, bis man zurück ist. */
private suspend fun hold(millis: Long) {
    val start = withFrameMillis { it }
    while (withFrameMillis { it } - start < millis) Unit
}

/**
 * Zeigt nach einem Tipp auf den Schalter, was gerade passiert, und danach das Ergebnis.
 * Automatische Starts (z. B. nach einem Neustart) bleiben still.
 */
@Composable
fun PowerKeyBanner(top: Boolean, modifier: Modifier = Modifier) {
    val announce by PowerKey.announce.collectAsStateWithLifecycle()
    val request by PowerKey.request.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf<PowerKeyState>(PowerKeyState.Off) }
    val view = LocalView.current

    LaunchedEffect(announce, request) {
        if (!announce) return@LaunchedEffect
        val on = request.on
        shown = if (on) PowerKeyState.Starting(PowerKeyStep.HELPER) else PowerKeyState.Stopping
        while (shown.busy()) {
            hold(shown.minMs())
            val before = shown
            shown = nextShown(before, PowerKey.state.first { nextShown(before, it, on) != before }, on)
        }
        Haptics.threshold(view)
        hold(if (shown is PowerKeyState.Failed) FAILED_MS else RESULT_MS)
        PowerKey.announced()
    }

    AnimatedVisibility(
        visible = announce,
        modifier = modifier,
        enter = slideInVertically(spring(dampingRatio = 0.78f, stiffness = 380f)) { if (top) -it else it } + fadeIn(),
        exit = slideOutVertically(spring(dampingRatio = 0.9f, stiffness = 420f)) { if (top) -it else it } + fadeOut(),
    ) { BannerCard(shown, if (top) Modifier.topBarPadding() else Modifier.navigationBarsPadding()) }
}

@Composable
private fun BannerCard(state: PowerKeyState, modifier: Modifier) {
    val accent = LocalAccent.current
    val ink = SlabColors.Black
    val color by animateColorAsState(
        when (state) {
            PowerKeyState.On -> accent.bottom
            is PowerKeyState.Failed -> accent.top
            else -> SlabColors.Cream
        },
        spring(stiffness = 300f), label = "banner",
    )
    val (title, text) = when (state) {
        is PowerKeyState.Starting -> "Standby-Taste wird eingerichtet" to
            if (state.attempt > 1) "${state.step.label} (Versuch ${state.attempt})" else state.step.label
        PowerKeyState.Stopping -> "Standby-Taste wird zurückgestellt" to "Einen Moment"
        PowerKeyState.On -> "Standby-Taste ist bereit" to "Drück sie einmal, um die Animation zu sehen."
        is PowerKeyState.Failed -> "Das hat nicht geklappt" to "${state.reason}. Deine Taste funktioniert normal."
        PowerKeyState.Waiting -> "Wartet auf Shizuku" to "Starte Shizuku und komm zurück, dann geht sie von selbst an."
        PowerKeyState.Off -> "Standby-Taste ist wieder normal" to "Der Helfer ist beendet."
    }

    Row(
        modifier
            .padding(14.dp)
            .fillMaxWidth()
            .pressable(onClick = { if (!state.busy()) PowerKey.announced() }, pressedScale = 0.98f)
            .clip(RoundedCornerShape(28.dp))
            .background(color)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiniPhone(state, ink, color)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            AnimatedContent(
                targetState = title to text,
                transitionSpec = { (slideInVertically { it / 3 } + fadeIn()) togetherWith (slideOutVertically { -it / 3 } + fadeOut()) },
                label = "text",
            ) { (head, body) ->
                Column {
                    BasicText(head, style = SlabType.Title.copy(color = ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    BasicText(body, style = SlabType.Small.copy(color = ink.copy(alpha = 0.75f)), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            if (state is PowerKeyState.Starting || state == PowerKeyState.On) {
                Spacer(Modifier.height(12.dp))
                Steps(done = if (state is PowerKeyState.Starting) state.step.ordinal else PowerKeyStep.entries.size, ink = ink)
            }
        }
    }
}

/** Ein Balken je Schritt: fertige sind voll, der aktuelle ist halb gefüllt. */
@Composable
private fun Steps(done: Int, ink: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PowerKeyStep.entries.forEach { step ->
            val fill by animateFloatAsState(
                when {
                    step.ordinal < done -> 1f
                    step.ordinal == done -> 0.5f
                    else -> 0f
                },
                spring(dampingRatio = 0.85f, stiffness = 220f), label = "step",
            )
            Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(ink.copy(alpha = 0.16f))) {
                Canvas(Modifier.fillMaxWidth().height(6.dp)) { drawRect(ink, size = Size(size.width * fill, size.height)) }
            }
        }
    }
}

/**
 * Kleines Handy: Beim Laden öffnen und schließen sich die zwei Platten wie beim Sperren.
 * Am Ende gehen sie auf, und ein Haken oder Kreuz zeichnet sich hinein.
 */
@Composable
private fun MiniPhone(state: PowerKeyState, ink: Color, background: Color) {
    val busy = state.busy() || state == PowerKeyState.Waiting // sonst stünde beim Warten schon ein Haken da
    val close = remember { Animatable(0f) }
    val mark = remember { Animatable(0f) }
    LaunchedEffect(busy) {
        if (busy) {
            mark.snapTo(0f)
            close.animateTo(1f, infiniteRepeatable(tween(620, easing = FastOutSlowInEasing), RepeatMode.Reverse))
        } else {
            close.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 320f))
            mark.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        }
    }
    val failed = state is PowerKeyState.Failed
    val screen = remember { Path() }
    val symbol = remember { Path() }
    val part = remember { Path() }
    val measure = remember { PathMeasure() }

    Canvas(Modifier.size(width = 46.dp, height = 78.dp)) {
        val line = 3.dp.toPx()
        val body = Size(size.width - 5.dp.toPx(), size.height)
        val r = 11.dp.toPx()
        drawRoundRect(ink, size = body, cornerRadius = CornerRadius(r))
        // Die Standby-Taste drückt sich bei jedem Schließen hinein.
        val press = 2.5.dp.toPx() * close.value.coerceIn(0f, 1f)
        drawRoundRect(
            ink, topLeft = Offset(body.width - press, body.height * 0.28f),
            size = Size(4.dp.toPx(), body.height * 0.2f), cornerRadius = CornerRadius(2.dp.toPx()),
        )
        val inner = Size(body.width - 2 * line, body.height - 2 * line)
        screen.rewind()
        screen.addRoundRect(RoundRect(line, line, line + inner.width, line + inner.height, CornerRadius(r - line)))
        clipPath(screen) {
            drawRect(background, topLeft = Offset(line, line), size = inner)
            val p = close.value.coerceIn(0f, 1f)
            val half = (inner.height / 2f + 1f) * p
            drawRect(ink, topLeft = Offset(line, line), size = Size(inner.width, half))
            drawRect(ink, topLeft = Offset(line, line + inner.height - half), size = Size(inner.width, half))
        }
        if (mark.value > 0f) {
            val cx = body.width / 2f
            val cy = body.height / 2f
            val s = body.width * 0.22f
            fun stroke(from: Float, to: Float, build: Path.() -> Unit) {
                val progress = ((mark.value - from) / (to - from)).coerceIn(0f, 1f)
                if (progress <= 0f) return
                symbol.rewind()
                symbol.build()
                measure.setPath(symbol, false)
                part.rewind()
                measure.getSegment(0f, measure.length * progress, part, true)
                drawPath(part, ink, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (failed) {
                stroke(0f, 0.5f) { moveTo(cx - s, cy - s); lineTo(cx + s, cy + s) }
                stroke(0.5f, 1f) { moveTo(cx + s, cy - s); lineTo(cx - s, cy + s) }
            } else {
                stroke(0f, 1f) { moveTo(cx - s * 1.1f, cy); lineTo(cx - s * 0.2f, cy + s * 0.9f); lineTo(cx + s * 1.2f, cy - s * 0.9f) }
            }
        }
    }
}
