package app.lumen.launcher.ui.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.control.ControlTile
import app.lumen.launcher.ui.settings.LiveHome
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/*
 * Die Szenen der Einführung. Endlose Animationen sind hier erlaubt: Jede Szene verschwindet
 * beim Weiterblättern, danach läuft nichts davon weiter.
 */

// ---------- Gemeinsames ----------

/** Läuft einmal von 0 auf 1, sobald das Element erscheint. Gestaffelt über [delayMs]. */
@Composable
internal fun rememberEntrance(delayMs: Int, damping: Float = 0.68f, stiffness: Float = 210f): Animatable<Float, AnimationVector1D> {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        p.animateTo(1f, spring(dampingRatio = damping, stiffness = stiffness))
    }
    return p
}

internal fun Modifier.rise(p: Animatable<Float, AnimationVector1D>, distance: Dp = 26.dp): Modifier = graphicsLayer {
    alpha = p.value.coerceIn(0f, 1f)
    translationY = (1f - p.value) * distance.toPx()
}

internal fun Modifier.pop(p: Animatable<Float, AnimationVector1D>): Modifier = graphicsLayer {
    alpha = (p.value * 2f).coerceIn(0f, 1f)
    scaleX = 0.5f + 0.5f * p.value
    scaleY = 0.5f + 0.5f * p.value
}

// ---------- Willkommen ----------

private val ColumnHeights = floatArrayOf(0.56f, 0.74f, 0.94f, 0.66f, 0.82f)

/** Fünf Säulen wachsen hinter den Platten hervor und tragen den Namen. Danach atmen sie ruhig weiter. */
@Composable
internal fun WelcomeScene() {
    val accent = LocalAccent.current
    val colors = listOf(accent.top, accent.middle, accent.bottom, accent.top, accent.middle)
    val breath by rememberInfiniteTransition(label = "breath")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(5_200, easing = LinearEasing)), label = "breath")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = 8.dp
        val column = (maxWidth - gap * 4) / 5
        val full = maxHeight
        val font = with(LocalDensity.current) { (column * 0.82f).toSp() }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom) {
            "lumen".forEachIndexed { i, letter ->
                val p = rememberEntrance(520 + i * 95, damping = 0.56f, stiffness = 115f)
                val letterIn = rememberEntrance(820 + i * 95, damping = 0.5f, stiffness = 260f)
                Box(
                    Modifier
                        .width(column)
                        .height(full * ColumnHeights[i])
                        .graphicsLayer {
                            val wave = sin((breath * 2 * PI + i * 1.1).toFloat()) * 9.dp.toPx()
                            // Der untere Rand bleibt dabei immer hinter den Platten verborgen.
                            translationY = (1f - p.value) * size.height + wave * p.value.coerceIn(0f, 1f) + 9.dp.toPx()
                        }
                        .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                        .background(colors[i]),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    BasicText(
                        letter.toString(),
                        softWrap = false,
                        style = SlabType.Giant.copy(fontSize = font, lineHeight = font * 1.1f, letterSpacing = 0.sp),
                        modifier = Modifier
                            .padding(top = 14.dp)
                            .graphicsLayer {
                                alpha = letterIn.value.coerceIn(0f, 1f)
                                translationY = (1f - letterIn.value) * 50.dp.toPx()
                                rotationZ = (1f - letterIn.value) * (if (i % 2 == 0) -18f else 18f)
                            },
                    )
                }
            }
        }
    }
}

// ---------- Themes ----------

@Composable
internal fun ThemeScene(themes: List<AccentSet>, picked: AccentSet, screen: DpSize, ink: Color, onPick: (AccentSet) -> Unit) {
    val view = LocalView.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val phone = (maxHeight - 98.dp).coerceIn(150.dp, 420.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.rise(rememberEntrance(80), 60.dp)) {
                key(picked.look) { LiveHome(picked, screen, phone) }
            }
            Spacer(Modifier.height(8.dp))
            BasicText(picked.name, style = SlabType.SmallBold.copy(color = ink))
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                themes.forEachIndexed { i, set ->
                    val selected = set.id == picked.id
                    val lift by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 400f), label = "lift")
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .height(50.dp)
                            .pop(rememberEntrance(260 + i * 55))
                            .graphicsLayer { translationY = -lift * 4.dp.toPx() }
                            .pressable(onClick = { Haptics.tick(view); onPick(set) }, pressedScale = 0.88f)
                            .border(if (selected) 3.dp else 1.6.dp, ink, shape)
                            .clip(shape)
                    ) {
                        listOf(set.top, set.middle, set.bottom).forEach { Box(Modifier.weight(1f).fillMaxWidth().background(it)) }
                    }
                }
            }
        }
    }
}

// ---------- Steuerung ----------

private val Volumes = listOf("Medien" to 0.72f, "Klingelton" to 0.46f, "Mitteilungen" to 0.6f, "Wecker" to 0.9f)

/** Kacheln tauschen von selbst die Plätze: eine hebt ab, die anderen rücken nach. */
@Composable
internal fun ControlScene(ink: Color) {
    val accent = LocalAccent.current
    var order by remember {
        mutableStateOf(
            listOf(
                ControlTile.WIFI, ControlTile.BLUETOOTH, ControlTile.TODAY, ControlTile.DARK,
                ControlTile.QR, ControlTile.DND, ControlTile.NOTES, ControlTile.TORCH,
            )
        )
    }
    var lifted by remember { mutableStateOf<ControlTile?>(null) }
    LaunchedEffect(Unit) {
        delay(1_300)
        val moves = listOf(0 to 6, 5 to 1, 3 to 4, 7 to 2)
        var i = 0
        while (true) {
            val (from, to) = moves[i++ % moves.size]
            val tile = order[from]
            lifted = tile
            delay(420)
            order = (order - tile).toMutableList().apply { add(to, tile) }
            delay(780)
            lifted = null
            delay(620)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val gap = 8.dp
        val bar = 38.dp
        val cellW = (maxWidth - gap * 3) / 4
        val cellH = ((maxHeight - (bar + gap) * Volumes.size - gap * 2) / 2).coerceIn(44.dp, cellW)
        val density = LocalDensity.current
        Column {
            Box(Modifier.fillMaxWidth().height(cellH * 2 + gap)) {
                ControlTile.entries.filter { it in order }.forEach { tile ->
                    key(tile) {
                        val index = order.indexOf(tile)
                        val up = lifted == tile
                        val target = with(density) {
                            IntOffset(((cellW + gap) * (index % 4)).roundToPx(), ((cellH + gap) * (index / 4)).roundToPx())
                        }
                        val place by animateIntOffsetAsState(target, spring(dampingRatio = 0.74f, stiffness = if (up) 130f else 260f), label = "place")
                        val lift by animateFloatAsState(if (up) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 420f), label = "lift")
                        val fill by animateColorAsState(if (up) ink else Color.Transparent, label = "fill")
                        val content = if (up) accent.bottom else ink
                        val shape = RoundedCornerShape(18.dp)
                        Column(
                            Modifier
                                .zIndex(if (up) 2f else if (lift > 0.02f) 1f else 0f)
                                .offset { place }
                                .size(cellW, cellH)
                                .pop(rememberEntrance(120 + index * 45))
                                .graphicsLayer {
                                    scaleX = 1f + lift * 0.12f
                                    scaleY = 1f + lift * 0.12f
                                    rotationZ = lift * -4f
                                }
                                .clip(shape)
                                .background(fill)
                                .border(1.6.dp, ink, shape)
                                .padding(9.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            SlabIcon(tile.icon, content)
                            if (cellH >= 62.dp) {
                                BasicText(tile.label, style = SlabType.Small.copy(color = content), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(gap * 2))
            Volumes.forEachIndexed { i, (label, level) ->
                val rowIn = rememberEntrance(480 + i * 80)
                val fill = rememberEntrance(640 + i * 110, damping = 0.6f, stiffness = 80f)
                Box(
                    Modifier
                        .padding(bottom = gap)
                        .fillMaxWidth()
                        .height(bar)
                        .rise(rowIn)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SlabColors.Cream),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(accent.middle, size = size)
                        drawRect(SlabColors.Black, size = Size(size.width * (level * fill.value).coerceIn(0f, 1f), size.height))
                    }
                    // Der schwarze Teil reicht immer weiter als der Text, sobald der Balken gefüllt ist.
                    BasicText(
                        label,
                        style = SlabType.SmallBold.copy(color = SlabColors.Cream),
                        modifier = Modifier.padding(start = 14.dp).graphicsLayer { alpha = ((fill.value - 0.6f) * 3f).coerceIn(0f, 1f) },
                    )
                }
            }
        }
    }
}

// ---------- Suche ----------

private class Query(val typed: String, val answer: String, val note: String)

private val Queries = listOf(
    Query("15 % von 80", "12", "Rechnet sofort mit"),
    Query("WLAN aus", "WLAN ausschalten", "Schnellbefehl"),
    Query("5 km in Meilen", "3,11 Meilen", "Wandelt Einheiten um"),
    Query("Timer 10 min", "Timer starten", "Schnellbefehl"),
    Query("Mama", "Anrufen oder schreiben", "Findet deine Kontakte"),
)

@Composable
internal fun SearchScene(ink: Color) {
    val accent = LocalAccent.current
    var index by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    var answered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(700)
        while (true) {
            for (n in 1..Queries[index].typed.length) {
                count = n
                delay(65)
            }
            delay(260)
            answered = true
            delay(2_000)
            answered = false
            delay(240)
            while (count > 0) {
                count--
                delay(22)
            }
            index = (index + 1) % Queries.size
            delay(260)
        }
    }
    val blink by rememberInfiniteTransition(label = "caret").animateFloat(0f, 1f, infiniteRepeatable(tween(1_000, easing = LinearEasing)), label = "caret")
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(66.dp)
                .rise(rememberEntrance(100), 50.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(SlabColors.Black)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SlabIcon(Icons.Rounded.Search, SlabColors.Cream, size = 26.dp)
            Spacer(Modifier.width(14.dp))
            BasicText(Queries[index].typed.take(count), style = SlabType.Title.copy(color = SlabColors.Cream, fontSize = 21.sp), maxLines = 1)
            Spacer(Modifier.width(2.dp))
            Box(Modifier.width(3.dp).height(26.dp).graphicsLayer { alpha = if (blink < 0.5f) 1f else 0f }.background(accent.bottom))
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(170.dp)) {
            AnimatedContent(
                targetState = if (answered) index else -1,
                transitionSpec = {
                    (slideInVertically(spring(dampingRatio = 0.62f, stiffness = 300f)) { -it / 2 } + fadeIn(tween(120))) togetherWith
                        (slideOutVertically(tween(180)) { -it / 4 } + fadeOut(tween(140)))
                },
                label = "answer",
            ) { shown ->
                if (shown >= 0) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(SlabColors.Cream).padding(20.dp)
                    ) {
                        BasicText(Queries[shown].note.uppercase(), style = SlabType.Label.copy(color = SlabColors.Black))
                        Spacer(Modifier.height(8.dp))
                        BasicText(
                            Queries[shown].answer,
                            style = SlabType.Headline.copy(color = SlabColors.Black, fontSize = 32.sp, lineHeight = 37.sp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Spacer(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

// ---------- Werkzeuge ----------

private class Tool(val label: String, val icon: ImageVector, val text: String)

private val Tools = listOf(
    Tool("Heute", ControlTile.TODAY.icon, "Termine, To-dos, Ziele, Wetter und Wecker auf einer Seite."),
    Tool("Ziele", ControlTile.HABITS.icon, "Täglich abhaken. Serien und das ganze Jahr siehst du auf einen Blick."),
    Tool("Aufgaben", ControlTile.TASKS.icon, "To-dos abhaken. Was offen ist, steht auch unter Heute."),
    Tool("QR-Code", ControlTile.QR.icon, "Wird auf dem Handy gelesen. Links öffnen sich erst, wenn du tippst."),
    Tool("Aufnahme", ControlTile.VOICE.icon, "Sprachnotizen aufnehmen und anhören."),
    Tool("Notizen", ControlTile.NOTES.icon, "Notizen und Listen, schnell zur Hand."),
    Tool("Timer", ControlTile.TIMER.icon, "Timer und Stoppuhr, die auch im Hintergrund weiterlaufen."),
    Tool("Kalender", ControlTile.CALENDAR.icon, "Dein Monat und alle Termine des Tages."),
    Tool("Rechner", ControlTile.CALCULATOR.icon, "Mit Verlauf, damit kein Ergebnis verloren geht."),
    Tool("Podcasts", Icons.Rounded.Podcasts, "Abonnieren und im eigenen Player anhören."),
    Tool("LocalSend", ControlTile.LOCALSEND.icon, "Dateien im WLAN senden und empfangen, ganz ohne Cloud."),
)

@Composable
internal fun ToolsScene(ink: Color) {
    val accent = LocalAccent.current
    val view = LocalView.current
    var selected by remember { mutableIntStateOf(0) }
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(touched) {
        if (touched) return@LaunchedEffect
        delay(2_200)
        while (true) {
            selected = (selected + 1) % Tools.size
            delay(1_900)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val gap = 8.dp
        val card = 96.dp
        val cellH = ((maxHeight - card - gap * 4) / 3).coerceIn(46.dp, 92.dp)
        Column {
            Box(
                Modifier.fillMaxWidth().height(card).rise(rememberEntrance(60)).clip(RoundedCornerShape(26.dp)).background(SlabColors.Black)
            ) {
                AnimatedContent(
                    targetState = selected,
                    transitionSpec = {
                        (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 320f)) { it } + fadeIn()) togetherWith
                            (slideOutVertically(spring(dampingRatio = 1f, stiffness = 320f)) { -it } + fadeOut())
                    },
                    label = "tool",
                ) { i ->
                    Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(accent.bottom), contentAlignment = Alignment.Center) {
                            SlabIcon(Tools[i].icon, SlabColors.Black, size = 30.dp)
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            BasicText(Tools[i].label, style = SlabType.Title.copy(color = SlabColors.Cream), maxLines = 1)
                            BasicText(Tools[i].text, style = SlabType.Small.copy(color = SlabColors.Cream.copy(alpha = 0.8f)), maxLines = 3)
                        }
                    }
                }
            }
            Spacer(Modifier.height(gap * 2))
            Tools.chunked(4).forEachIndexed { row, tools ->
                Row(Modifier.padding(bottom = if (row < 2) gap else 0.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    tools.forEachIndexed { column, tool ->
                        val i = row * 4 + column
                        val on = i == selected
                        val fill by animateColorAsState(if (on) ink else Color.Transparent, spring(stiffness = 500f), label = "tool-fill")
                        val content by animateColorAsState(if (on) SlabColors.Cream else ink, spring(stiffness = 500f), label = "tool-ink")
                        val shape = RoundedCornerShape(18.dp)
                        Column(
                            Modifier
                                .weight(1f)
                                .height(cellH)
                                // Schräg gestaffelt: Die Kacheln erscheinen als Welle von links oben.
                                .pop(rememberEntrance(160 + (row + column) * 75))
                                .pressable(
                                    onClick = { touched = true; selected = i; Haptics.tick(view) },
                                    pressedScale = 0.9f,
                                )
                                .clip(shape)
                                .background(fill)
                                .border(1.6.dp, ink, shape)
                                .padding(9.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            SlabIcon(tool.icon, content)
                            if (cellH >= 62.dp) {
                                BasicText(tool.label, style = SlabType.Small.copy(color = content), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    // Eine kürzere letzte Zeile behält dieselbe Kachelbreite.
                    repeat(4 - tools.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// ---------- Effekte ----------

/** Der Rest der Einführung liegt über dieser Szene, deshalb zeigt [EffectStage] die Effekte ganz oben. */
internal enum class Effect(val label: String, val icon: ImageVector) {
    CHARGE("Laden", Icons.Rounded.Bolt),
    GLOW("Leuchtrand", Icons.Rounded.Notifications),
    LOCK("Sperren", Icons.Rounded.Lock),
    SNOW("Schnee", Icons.Rounded.AcUnit),
}

@Composable
internal fun EffectsScene(ink: Color, onPlay: (Effect) -> Unit) {
    val accent = LocalAccent.current
    val colors = listOf(accent.bottom, SlabColors.Cream, accent.middle, SlabColors.Sky)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Effect.entries.chunked(2).forEachIndexed { row, effects ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                effects.forEachIndexed { column, effect ->
                    val i = row * 2 + column
                    val shape = RoundedCornerShape(30.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pop(rememberEntrance(120 + i * 90))
                            .pressable(onClick = { onPlay(effect) }, pressedScale = 0.93f)
                            .clip(shape)
                            .background(colors[i])
                            .border(2.dp, ink, shape)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        EffectIcon(effect, i)
                        Column {
                            BasicText(effect.label, style = SlabType.Title.copy(color = SlabColors.Black), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicText("Antippen", style = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.65f)))
                        }
                    }
                }
            }
        }
    }
}

/** Hüpft ab und zu, jedes Symbol zu einer anderen Zeit. */
@Composable
private fun EffectIcon(effect: Effect, index: Int) {
    val hop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(1_200L + index * 500)
        while (true) {
            hop.animateTo(1f, tween(140))
            hop.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 380f))
            delay(1_600)
        }
    }
    SlabIcon(
        effect.icon, SlabColors.Black,
        Modifier.graphicsLayer {
            translationY = -hop.value * 10.dp.toPx()
            rotationZ = hop.value * 14f
        },
        size = 46.dp,
    )
}

// ---------- Routinen ----------

private val Rules = listOf(
    "Ladekabel eingesteckt" to "Dunkelmodus an",
    "Um 22:00 Uhr" to "Ruhe an",
    "Mit WLAN verbunden" to "Mobile Daten aus",
)

/** "Wenn" und "Dann" schießen von beiden Seiten aufeinander zu und rasten ein. */
@Composable
internal fun RoutinesScene() {
    val accent = LocalAccent.current
    var index by remember { mutableIntStateOf(0) }
    val near = remember { Animatable(0f) }
    val spark = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(350)
        while (true) {
            near.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 190f))
            spark.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f))
            delay(1_700)
            launch { spark.animateTo(0f, tween(160)) }
            near.animateTo(0f, tween(320))
            index = (index + 1) % Rules.size
            delay(140)
        }
    }
    val (trigger, action) = Rules[index]
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val block = ((maxHeight - 10.dp) / 2).coerceIn(84.dp, 150.dp)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RuleBlock("Wenn", trigger, SlabColors.Cream, SlabColors.Black, block, -1f, near)
            RuleBlock("Dann", action, SlabColors.Black, SlabColors.Cream, block, 1f, near)
        }
        Box(
            Modifier
                .size(62.dp)
                .graphicsLayer {
                    alpha = spark.value.coerceIn(0f, 1f)
                    scaleX = spark.value
                    scaleY = spark.value
                    rotationZ = (1f - spark.value) * -120f
                }
                .clip(CircleShape)
                .background(accent.bottom)
                .border(4.dp, SlabColors.Black, CircleShape),
            contentAlignment = Alignment.Center,
        ) { SlabIcon(Icons.Rounded.AutoAwesome, SlabColors.Black, size = 30.dp) }
    }
}

@Composable
private fun RuleBlock(
    label: String, text: String, color: Color, ink: Color, height: Dp, side: Float, near: Animatable<Float, AnimationVector1D>,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                translationX = (1f - near.value) * side * size.width * 1.15f
                rotationZ = (1f - near.value) * side * 7f
            }
            .clip(RoundedCornerShape(30.dp))
            .background(color)
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = if (side < 0f) Arrangement.Top else Arrangement.Bottom,
    ) {
        BasicText(label.uppercase(), style = SlabType.Label.copy(color = ink.copy(alpha = 0.7f)))
        Spacer(Modifier.height(4.dp))
        BasicText(
            text, style = SlabType.Headline.copy(color = ink, fontSize = 25.sp, lineHeight = 29.sp, letterSpacing = (-0.8).sp),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------- Datenschutz ----------

private val Promises = listOf(
    "Notizen, Aufgaben, Ziele und Aufnahmen bleiben auf dem Handy",
    "QR-Codes werden nur auf dem Handy gelesen",
    "Apps verstecken oder sperren, gilt beim Öffnen über Lumen",
)

/** Das Schloss fällt zu, dann folgen die Versprechen. */
@Composable
internal fun PrivacyScene(ink: Color) {
    val accent = LocalAccent.current
    val view = LocalView.current
    val body = rememberEntrance(120)
    val shut = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(780)
        Haptics.threshold(view)
        shut.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 420f))
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(width = 130.dp, height = 158.dp).pop(body)) {
            val line = 17.dp.toPx()
            val top = size.height * 0.42f
            val lift = (1f - shut.value) * 24.dp.toPx()
            val left = size.width * 0.22f
            val right = size.width * 0.78f
            val r = (right - left) / 2f
            val y = line / 2f + 12.dp.toPx() - lift
            // Bügel: links kürzer, solange das Schloss offen ist
            val shackle = Path().apply {
                moveTo(left, top + 10.dp.toPx() - lift)
                lineTo(left, y + r)
                arcTo(androidx.compose.ui.geometry.Rect(left, y, right, y + 2 * r), 180f, 180f, false)
                lineTo(right, top + 14.dp.toPx())
            }
            drawPath(shackle, ink, style = Stroke(line, cap = StrokeCap.Butt, join = StrokeJoin.Round))
            drawRoundRect(accent.bottom, Offset(0f, top), Size(size.width, size.height - top), CornerRadius(26.dp.toPx()))
            val c = Offset(size.width / 2f, top + (size.height - top) * 0.42f)
            drawCircle(SlabColors.Black, 11.dp.toPx(), c)
            drawRoundRect(
                SlabColors.Black, Offset(c.x - 5.dp.toPx(), c.y), Size(10.dp.toPx(), 28.dp.toPx()), CornerRadius(5.dp.toPx()),
            )
        }
        Spacer(Modifier.height(20.dp))
        val colors = listOf(accent.top, accent.middle, accent.bottom)
        Promises.forEachIndexed { i, promise ->
            val p = rememberEntrance(980 + i * 130)
            Row(
                Modifier
                    .padding(bottom = 8.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = p.value.coerceIn(0f, 1f)
                        translationX = (1f - p.value) * (if (i % 2 == 0) -1 else 1) * 120.dp.toPx()
                    }
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors[i])
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlabIcon(Icons.Rounded.Check, SlabColors.Black, size = 22.dp)
                Spacer(Modifier.width(12.dp))
                BasicText(promise, style = SlabType.SmallBold.copy(color = SlabColors.Black, fontSize = 13.sp))
            }
        }
    }
}

// ---------- Berechtigungen ----------

@Composable
internal fun AccessScene(steps: List<SetupStep>, ink: Color) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            "${steps.count { it.done }} von ${steps.size} erlaubt".uppercase(),
            style = SlabType.Label.copy(color = ink),
            modifier = Modifier.rise(rememberEntrance(60)),
        )
        steps.forEachIndexed { i, step -> StepCard(step, ink, Modifier.rise(rememberEntrance(120 + i * 60), 44.dp)) }
    }
}

/** Füllt sich, sobald der Schritt erledigt ist, und der Haken zeichnet sich hinein. */
@Composable
private fun StepCard(step: SetupStep, ink: Color, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val fill by animateColorAsState(if (step.done) SlabColors.Black else Color.Transparent, spring(stiffness = 220f), label = "step")
    val content by animateColorAsState(if (step.done) SlabColors.Cream else ink, spring(stiffness = 220f), label = "step-ink")
    val mark by animateFloatAsState(if (step.done) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 260f), label = "mark")
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .fillMaxWidth()
            .pressable(onClick = { if (!step.done) step.onClick() }, pressedScale = if (step.done) 1f else 0.96f)
            .clip(shape)
            .background(fill)
            .border(1.8.dp, ink, shape)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(step.title, style = SlabType.Title.copy(color = content, fontSize = 17.sp))
            BasicText(step.why, style = SlabType.Small.copy(color = content.copy(alpha = 0.75f)))
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            if (!step.done) SlabIcon(Icons.AutoMirrored.Rounded.ArrowForward, ink, size = 22.dp)
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = mark.coerceIn(0f, 1f)
                        scaleX = mark
                        scaleY = mark
                    }
                    .clip(CircleShape)
                    .background(accent.bottom),
                contentAlignment = Alignment.Center,
            ) { SlabIcon(Icons.Rounded.Check, SlabColors.Black, size = 20.dp) }
        }
    }
}

// ---------- Shizuku ----------

private val Powers = listOf(
    "WLAN" to ControlTile.WIFI.icon,
    "Bluetooth" to ControlTile.BLUETOOTH.icon,
    "Daten" to ControlTile.DATA.icon,
    "Dunkel" to ControlTile.DARK.icon,
    "Ruhe" to ControlTile.DND.icon,
    "Ein/Aus-Menü & Standby" to Icons.Rounded.PowerSettingsNew,
)

/** Ist Shizuku verbunden, schalten sich alle Kacheln nacheinander ein. Vorher läuft nur ein Licht darüber. */
@Composable
internal fun ShizukuScene(step: SetupStep, ink: Color) {
    val accent = LocalAccent.current
    var lit by remember { mutableIntStateOf(0) }
    LaunchedEffect(step.done) {
        lit = 0
        delay(700)
        if (step.done) {
            while (lit < Powers.size) {
                lit++
                delay(130)
            }
        } else {
            while (true) {
                lit = lit % Powers.size + 1
                delay(620)
            }
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Powers.chunked(3).forEachIndexed { row, powers ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                powers.forEachIndexed { column, (label, icon) ->
                    val i = row * 3 + column
                    val on = if (step.done) i < lit else i == lit - 1
                    val fill by animateColorAsState(if (on) SlabColors.Black else Color.Transparent, spring(stiffness = 300f), label = "power")
                    val content by animateColorAsState(if (on) accent.bottom else ink, spring(stiffness = 300f), label = "power-ink")
                    val bump by animateFloatAsState(if (on) 1f else 0.94f, spring(dampingRatio = 0.4f, stiffness = 420f), label = "bump")
                    val shape = RoundedCornerShape(24.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pop(rememberEntrance(100 + i * 70))
                            .graphicsLayer { scaleX = bump; scaleY = bump }
                            .clip(shape)
                            .background(fill)
                            .border(1.8.dp, ink, shape)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SlabIcon(icon, content, size = 30.dp)
                        BasicText(label, style = SlabType.SmallBold.copy(color = content), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        StepCard(step, ink, Modifier.rise(rememberEntrance(560), 44.dp))
    }
}

// ---------- Fertig ----------

private class Piece(val angle: Float, val speed: Float, val size: Float, val spin: Float, val color: Int)

/** Ein Haken zeichnet sich in eine Scheibe, dabei fliegen kleine Platten davon. */
@Composable
internal fun DoneScene() {
    val accent = LocalAccent.current
    val view = LocalView.current
    val disc = rememberEntrance(260, damping = 0.5f, stiffness = 150f)
    val tick = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    val pieces = remember {
        val random = Random(11)
        List(46) {
            Piece(
                angle = random.nextFloat() * 2f * PI.toFloat(),
                speed = 0.45f + random.nextFloat() * 0.75f,
                size = 8f + random.nextFloat() * 14f,
                spin = (random.nextFloat() - 0.5f) * 900f,
                color = it % 4,
            )
        }
    }
    LaunchedEffect(Unit) {
        delay(620)
        Haptics.threshold(view)
        launch { burst.animateTo(1f, tween(2_400, easing = LinearEasing)) }
        tick.animateTo(1f, tween(420))
    }
    val bursting by remember { derivedStateOf { burst.value > 0f && burst.value < 1f } }
    val colors = listOf(accent.top, accent.middle, accent.bottom, SlabColors.Cream)
    val line = remember { Path() }
    val part = remember { Path() }
    val measure = remember { PathMeasure() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (bursting) {
            Canvas(Modifier.fillMaxSize()) {
                val t = burst.value
                val out = 1f - (1f - t) * (1f - t) * (1f - t)
                pieces.forEach { piece ->
                    val reach = size.width * 0.62f * piece.speed * out
                    val at = Offset(
                        center.x + cos(piece.angle) * reach,
                        center.y + sin(piece.angle) * reach + size.height * 0.75f * t * t,
                    )
                    val w = piece.size.dp.toPx()
                    rotate(piece.spin * t, at) {
                        drawRoundRect(
                            colors[piece.color], Offset(at.x - w / 2f, at.y - w / 4f), Size(w, w / 2f), CornerRadius(w / 7f),
                            alpha = ((1f - t) * 3f).coerceIn(0f, 1f),
                        )
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxWidth(0.52f).aspectRatio(1f).pop(disc)) {
            // Zwei versetzte Scheiben dahinter, passend zu den Platten unten
            drawCircle(accent.top, center = center + Offset(-9.dp.toPx(), 9.dp.toPx()) * disc.value)
            drawCircle(accent.middle, center = center + Offset(9.dp.toPx(), -9.dp.toPx()) * disc.value)
            drawCircle(accent.bottom)
            line.rewind()
            line.moveTo(size.width * 0.28f, size.height * 0.52f)
            line.lineTo(size.width * 0.44f, size.height * 0.67f)
            line.lineTo(size.width * 0.73f, size.height * 0.36f)
            measure.setPath(line, false)
            part.rewind()
            measure.getSegment(0f, measure.length * tick.value, part, true)
            if (tick.value > 0f) {
                drawPath(part, SlabColors.Black, style = Stroke(size.width * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
