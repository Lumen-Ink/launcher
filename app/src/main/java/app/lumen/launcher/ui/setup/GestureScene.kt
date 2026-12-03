package app.lumen.launcher.ui.setup

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.lumen.launcher.data.Slab
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.theme.slabColor
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ab diesem Anteil einer Stufe rastet das Übungs-Handy auf die nächste ein. */
private const val SNAP = 0.22f

/**
 * Ein kleines Handy zum Üben. Bis man es berührt, macht ein Finger die Gesten vor.
 * up: 0 = Uhr, 1 = Apps. notes: 1 = Mitteilungen (links runter).
 * down: 1 = Steuerung (rechts runter), 2 = mit Werkzeugen.
 */
@Composable
internal fun GestureScene(ink: Color) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val up = remember { Animatable(0f) }
    val down = remember { Animatable(0f) }
    val notes = remember { Animatable(0f) }
    var fingerSide by remember { mutableFloatStateOf(0f) }
    val finger = remember { Animatable(0.5f) }
    val fingerAlpha = remember { Animatable(0f) }
    var touched by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(emptySet<Int>()) }
    val settle = spring<Float>(dampingRatio = 0.76f, stiffness = 320f)

    LaunchedEffect(touched) {
        if (touched) {
            fingerAlpha.snapTo(0f)
            return@LaunchedEffect
        }
        suspend fun show(from: Float, to: Float, sheet: Animatable<Float, AnimationVector1D>, target: Float) = coroutineScope {
            finger.snapTo(from)
            fingerAlpha.animateTo(1f, tween(160))
            launch { sheet.animateTo(target, tween(620, easing = FastOutSlowInEasing)) }
            finger.animateTo(to, tween(620, easing = FastOutSlowInEasing))
            fingerAlpha.animateTo(0f, tween(200))
            delay(650)
        }
        delay(1_100)
        while (true) {
            show(0.85f, 0.3f, up, 1f)
            show(0.25f, 0.8f, up, 0f)
            fingerSide = -0.26f
            show(0.12f, 0.75f, notes, 1f)
            show(0.8f, 0.15f, notes, 0f)
            fingerSide = 0.26f
            show(0.12f, 0.5f, down, 1f)
            show(0.3f, 0.75f, down, 2f)
            show(0.8f, 0.15f, down, 0f)
            fingerSide = 0f
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val phoneH = (maxHeight - 54.dp).coerceIn(150.dp, 440.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .rise(rememberEntrance(80), 70.dp)
                    .size(width = phoneH * 0.5f, height = phoneH)
                    .semantics { contentDescription = "Handy zum Üben der Wischgesten" }
                    .pointerInput(Unit) {
                        var sheet = up
                        var startX = 0f
                        var fresh = false
                        var begin = 0
                        var value = 0f
                        var decided = false
                        fun end() {
                            if (!decided) return
                            val moved = value - begin
                            val last = if (sheet === down) 2 else 1
                            val stage = when {
                                moved > SNAP -> (begin + 1).coerceAtMost(last)
                                moved < -SNAP -> 0 // nach oben geht die Steuerung wie in echt ganz zu
                                else -> begin
                            }
                            val moving = sheet
                            scope.launch { moving.animateTo(stage.toFloat(), settle) }
                            val task = if (sheet === up) 0 else if (sheet === notes) 1 else stage + 1
                            if (stage > begin && task !in done) {
                                done = done + task
                                Haptics.threshold(view)
                            }
                        }
                        detectVerticalDragGestures(
                            onDragStart = { fresh = !touched; touched = true; decided = false; startX = it.x },
                            onDragEnd = { end() },
                            onDragCancel = { end() },
                        ) { change, dy ->
                            change.consume()
                            if (!decided) {
                                decided = true
                                sheet = when {
                                    !fresh && up.value > 0.02f -> up
                                    !fresh && down.value > 0.02f -> down
                                    !fresh && notes.value > 0.02f -> notes
                                    dy < 0f -> up
                                    startX < size.width / 2f -> notes
                                    else -> down
                                }
                                if (fresh) {
                                    // Mitten aus der Vorführung heraus: Die anderen Flächen gehen zu.
                                    val mine = sheet
                                    listOf(up, down, notes).filter { it !== mine }.forEach { other -> scope.launch { other.animateTo(0f, settle) } }
                                }
                                value = if (fresh) 0f else sheet.value
                                begin = value.roundToInt()
                            }
                            // Wie in echt geht es pro Wisch höchstens eine Stufe weiter auf.
                            value = if (sheet === up) (value - dy / (size.height * 0.7f)).coerceIn(0f, 1f)
                            else if (sheet === notes) (value + dy / (size.height * 0.7f)).coerceIn(0f, 1f)
                            else (value + dy / (size.height * 0.5f)).coerceIn(0f, (begin + 1f).coerceAtMost(2f))
                            val v = value
                            val moving = sheet
                            scope.launch { moving.snapTo(v) }
                        }
                    }
                    .clip(RoundedCornerShape(32.dp))
                    .background(Color.Black)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(26.dp))
            ) {
                MiniClock(phoneH * 0.5f)
                MiniApps(up)
                MiniControl(down)
                MiniNotes(notes)
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationY = (finger.value - 0.5f) * size.height
                            translationX = fingerSide * (phoneH * 0.5f).toPx()
                            alpha = fingerAlpha.value
                            val s = 1.25f - 0.25f * fingerAlpha.value
                            scaleX = s
                            scaleY = s
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(SlabColors.Cream.copy(alpha = 0.9f))
                            .border(3.dp, SlabColors.Black, CircleShape)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("Apps", "Mitteilungen", "Steuerung", "Werkzeuge").forEachIndexed { i, label ->
                    TaskChip(label, i in done, ink, Modifier.pop(rememberEntrance(320 + i * 90)))
                }
            }
        }
    }
}

@Composable
private fun TaskChip(label: String, done: Boolean, ink: Color, modifier: Modifier) {
    val accent = LocalAccent.current
    val fill by animateColorAsState(if (done) ink else Color.Transparent, spring(stiffness = 300f), label = "chip")
    val bump by animateFloatAsState(if (done) 1f else 0.94f, spring(dampingRatio = 0.3f, stiffness = 360f), label = "chip-check")
    Row(
        modifier
            .graphicsLayer { scaleX = bump; scaleY = bump }
            .height(38.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.8.dp, ink, CircleShape)
            .semantics { stateDescription = if (done) "Geschafft" else "Offen" }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = SlabType.SmallBold.copy(color = if (done) accent.bottom else ink), maxLines = 1)
    }
}

// ---------- Die drei Ebenen des Handys ----------

@Composable
internal fun MiniClock(width: Dp) {
    val accent = LocalAccent.current
    val font = with(LocalDensity.current) { (width * 0.44f).toSp() }
    val digits = SlabType.Giant.copy(fontSize = font, lineHeight = font)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().background(accent.top).padding(horizontal = 10.dp), Alignment.BottomStart) {
            BasicText("09", style = digits, softWrap = false)
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(accent.middle).padding(horizontal = 10.dp), Alignment.CenterEnd) {
            BasicText("41", style = digits, softWrap = false)
        }
        Column(Modifier.weight(0.7f).fillMaxWidth().background(accent.bottom).padding(12.dp)) {
            MiniBar(SlabColors.Black, 0.6f, 10.dp)
            Spacer(Modifier.height(8.dp))
            MiniBar(SlabColors.Black.copy(alpha = 0.5f), 0.8f, 6.dp)
        }
    }
}

@Composable
private fun MiniApps(up: Animatable<Float, AnimationVector1D>) {
    Column(
        Modifier
            .fillMaxSize()
            // Etwas weiter als die Höhe, damit beim Nachfedern nichts hervorblitzt
            .graphicsLayer { translationY = (1f - up.value.coerceAtMost(1f)) * size.height * 1.05f }
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(SlabColors.Night)
            .padding(top = 16.dp)
    ) {
        Box(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(24.dp).clip(RoundedCornerShape(10.dp)).background(SlabColors.Cream))
        Spacer(Modifier.height(12.dp))
        Slab.entries.forEachIndexed { i, slab ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(if (i == 2) 2.6f else 1f)
                    .background(if (i == 0) SlabColors.Night else slabColor(Slab.entries[i - 1]))
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(slabColor(slab))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                MiniBar(SlabColors.Black, 0.35f, 7.dp)
                if (i == 2) {
                    Spacer(Modifier.height(8.dp))
                    MiniTiles(SlabColors.Black, 3, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MiniNotes(notes: Animatable<Float, AnimationVector1D>) {
    val accent = LocalAccent.current
    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = -(1f - notes.value.coerceAtMost(1f)) * size.height * 1.05f }
            .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
            .background(SlabColors.Night)
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.22f).background(accent.middle).padding(12.dp), Alignment.BottomStart) {
            MiniBar(SlabColors.Black, 0.65f, 10.dp)
        }
        listOf(accent.top, accent.middle, accent.bottom).forEach { color ->
            Row(
                Modifier
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp)
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlabColors.Cream.copy(alpha = 0.12f))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(18.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(8.dp))
                MiniBar(SlabColors.Cream, 0.8f, 6.dp)
            }
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.padding(10.dp).fillMaxWidth().height(24.dp).clip(CircleShape).background(accent.middle))
    }
}

/** Werkzeuge liegen ganz hinten und fahren bei der zweiten Stufe hinter der Lautstärke hervor. */
@Composable
private fun MiniControl(down: Animatable<Float, AnimationVector1D>) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = -(1f - down.value.coerceIn(0f, 1f)) * size.height * 1.05f }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .graphicsLayer { translationY = -(2f - down.value.coerceIn(1f, 2f)) * size.height * 0.4f }
                .clip(shape)
                .background(SlabColors.Cream)
                .padding(10.dp),
            contentAlignment = Alignment.BottomCenter,
        ) { MiniTiles(SlabColors.Black, 3, Modifier.fillMaxWidth().fillMaxHeight(0.34f)) }
        Box(
            Modifier.fillMaxWidth().fillMaxHeight(0.56f).clip(shape).background(slabColor(Slab.SPIELEN)).padding(10.dp),
            contentAlignment = Alignment.BottomStart,
        ) { MiniBar(SlabColors.Black, 0.7f, 14.dp) }
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.44f).clip(shape).background(accent.bottom).padding(10.dp)) {
            Spacer(Modifier.height(8.dp))
            MiniBar(SlabColors.Black, 0.5f, 10.dp)
            Spacer(Modifier.height(10.dp))
            MiniTiles(SlabColors.Black, 4, Modifier.weight(1f).fillMaxWidth(), filled = 3)
        }
    }
}

@Composable
private fun MiniTiles(ink: Color, columns: Int, modifier: Modifier, filled: Int = 0) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(2) { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(columns) { column ->
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(shape)
                            .background(if (row * columns + column < filled) ink else Color.Transparent)
                            .border(1.4.dp, ink, shape)
                    )
                }
            }
        }
    }
}

@Composable
internal fun MiniBar(color: Color, fraction: Float, height: Dp) {
    Box(Modifier.fillMaxWidth(fraction).height(height).clip(CircleShape).background(color))
}
