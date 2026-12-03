package app.lumen.launcher.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.lumen.launcher.data.SnowPage
import app.lumen.launcher.system.BatteryState
import app.lumen.launcher.ui.HomeArrival
import app.lumen.launcher.ui.clock.ClockBands
import app.lumen.launcher.ui.clock.ClockIntro
import app.lumen.launcher.ui.clock.ClockMode
import app.lumen.launcher.ui.components.Handle
import app.lumen.launcher.ui.components.SlabLoader
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.effects.SeasonEffectLayer
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.windows.SlabButton
import app.lumen.launcher.ui.windows.rememberLast
import java.time.LocalDateTime
import kotlinx.coroutines.delay

/** Karte, die von unten hereinfedert. Antippen daneben oder Zurück schließt sie. */
@Composable
private fun Popup(open: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val progress = animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 0.84f, stiffness = 420f), label = "popup")
    val visible by remember { derivedStateOf { progress.value > 0.01f } }
    if (!open && !visible) return
    BackHandler(enabled = open) { onDismiss() }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.75f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .navigationBarsPadding()
                .padding(12.dp)
                .fillMaxWidth()
                .graphicsLayer { translationY = (1f - progress.value) * 160.dp.toPx() }
                .clip(RoundedCornerShape(30.dp))
                .background(SlabColors.Cream)
                .pointerInput(Unit) { detectTapGestures { } } // Tipps auf die Karte schließen sie nicht
                .padding(18.dp)
        ) { content() }
    }
}

// ---------- Schneefall ----------

@Composable
fun SnowPopup(open: Boolean, pages: Set<SnowPage>, onChange: (SnowPage, Boolean) -> Unit, onDismiss: () -> Unit) {
    val ink = SlabColors.Black
    val accent = LocalAccent.current
    Popup(open, onDismiss) {
        Column {
            BasicText("Schneefall", style = SlabType.Headline.copy(color = ink))
            BasicText("Wo soll es schneien?", style = SlabType.Small.copy(color = ink.copy(alpha = 0.65f)))
            Spacer(Modifier.height(14.dp))
            Column(Modifier.weight(1f, fill = false).heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                SnowPage.entries.chunked(2).forEach { row ->
                    Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { page ->
                            val on = page in pages
                            val shape = RoundedCornerShape(16.dp)
                            BasicText(
                                page.label,
                                style = SlabType.SmallBold.copy(color = if (on) ink else ink.copy(alpha = 0.6f)),
                                maxLines = 1,
                                modifier = Modifier
                                    .weight(1f)
                                    .pressable(onClick = { onChange(page, !on) }, pressedScale = 0.96f)
                                    .clip(shape)
                                    .background(if (on) accent.bottom else Color.Transparent)
                                    .border(1.6.dp, if (on) ink else ink.copy(alpha = 0.3f), shape)
                                    .padding(horizontal = 14.dp, vertical = 15.dp),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SlabButton("Fertig", ink, onClick = onDismiss)
        }
    }
}

// ---------- Theme ansehen ----------

/** Erst ansehen, dann übernehmen. Bis zum Tipp auf "Anwenden" ändert sich nichts. */
@Composable
fun ThemePopup(
    theme: AccentSet?,
    current: Boolean,
    covered: Boolean,
    screen: DpSize,
    onApply: (AccentSet, now: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val shown = rememberLast(theme)
    val ink = SlabColors.Black
    var replay by remember { mutableIntStateOf(0) }
    Popup(theme != null, onDismiss) {
        if (shown != null) CompositionLocalProvider(LocalAccent provides shown) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BasicText(shown.name, style = SlabType.Headline.copy(color = ink))
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    key(shown.look, replay) { LiveHome(shown, screen, height = 340.dp) }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Sample("App-Stapel") { StackSample(shown) }
                    Sample("Steuerung") { ControlSample(shown) }
                    Sample("Fenster") { WindowSample(shown) }
                    Sample("Laden") { LoadingSample() }
                }
                if (covered) {
                    Spacer(Modifier.height(12.dp))
                    BasicText(
                        "Gerade ist der Winter aktiv. „Jetzt anwenden“ schaltet ihn aus, „Für später“ zeigt dein Theme erst danach.",
                        style = SlabType.Small.copy(color = ink.copy(alpha = 0.7f)))
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (covered) {
                        SlabButton("Jetzt anwenden", ink, filled = true, onClick = { onApply(shown, true) })
                        if (!current) SlabButton("Für später", ink, onClick = { onApply(shown, false) })
                    } else if (current) {
                        SlabButton("Ist aktiv", ink.copy(alpha = 0.5f), onClick = onDismiss)
                    } else {
                        SlabButton("Anwenden", ink, filled = true, onClick = { onApply(shown, true) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SlabButton("Nochmal", ink, onClick = { replay++ })
                    SlabButton("Abbrechen", ink, onClick = onDismiss)
                }
            }
        }
    }
}

/**
 * Der echte Startscreen mit echtem Intro, in voller Größe aufgebaut und nur verkleinert
 * gezeichnet. So stimmt die Vorschau immer mit dem überein, was man danach bekommt.
 */
@Composable
internal fun LiveHome(set: AccentSet, screen: DpSize, height: Dp) {
    val scale = height / screen.height
    val intro = remember { ClockIntro(playOnStart = true) }
    val arrival = remember { HomeArrival() }
    val now = remember { LocalDateTime.now() }
    val door = screen.height * 0.27f
    LaunchedEffect(Unit) {
        delay(350) // erst die Karte hereinfedern lassen
        intro.play()
    }
    Box(
        Modifier
            // Schwarzer Rahmen wie ein Handy: Sonst verschwimmen helle Themes mit der Karte.
            .clip(RoundedCornerShape(28.dp))
            .background(Color.Black)
            .padding(6.dp)
            .size(width = screen.width * scale, height = height)
            .clip(RoundedCornerShape(22.dp))
    ) {
        Box(
            Modifier
                .requiredSize(screen)
                .align(Alignment.Center)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin.Center
                }
                .background(if (intro.running) Color.Black else set.top)
                .clipToBounds()
        ) {
            ClockBands(
                now = now,
                battery = BatteryState(0.8f, false),
                accent = set,
                mode = ClockMode.TIME,
                intro = intro,
                arrival = arrival,
                bleed = { 0f },
                doorOverlap = { 0f },
                modifier = Modifier.fillMaxSize().padding(bottom = door - 32.dp),
            )
            if (!intro.running) {
                SeasonEffectLayer(set.effect, Modifier.fillMaxSize().padding(bottom = door - 32.dp), set.effectAmount)
            }
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(door + 40.dp)
                    .offset(y = 40.dp)
                    .graphicsLayer { translationY = (1f - intro.door.value) * size.height }
                    .clip(RoundedCornerShape(32.dp))
                    .background(set.bottom)
                    .padding(22.dp)
                    .graphicsLayer { alpha = intro.doorContent.value },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Handle(SlabColors.Black)
                Spacer(Modifier.height(20.dp))
                Bar(SlabColors.Black, 0.55f, 22.dp, Modifier.align(Alignment.Start))
                Spacer(Modifier.height(18.dp))
                Bar(SlabColors.Black.copy(alpha = 0.5f), 0.75f, 12.dp, Modifier.align(Alignment.Start))
            }
        }
    }
}

@Composable
private fun Sample(label: String, content: @Composable () -> Unit) {
    Column {
        Box(
            Modifier
                .size(width = 96.dp, height = 168.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black)
                .padding(3.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(SlabColors.Night)
        ) { content() }
        Spacer(Modifier.height(6.dp))
        BasicText(label, style = SlabType.SmallBold.copy(color = SlabColors.Black))
    }
}

@Composable
private fun Bar(color: Color, fraction: Float, height: Dp, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(fraction).height(height).clip(RoundedCornerShape(50)).background(color))
}

@Composable
private fun StackSample(set: AccentSet) {
    val p = set.slabs
    val colors = listOf(
        p?.watch ?: SlabColors.Orange, p?.talk ?: SlabColors.Lavender, p?.make ?: SlabColors.Lime,
        p?.play ?: SlabColors.Sky, p?.system ?: SlabColors.Cream,
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val full = maxHeight
        Bar(SlabColors.Cream, 0.5f, 10.dp, Modifier.padding(10.dp))
        colors.forEachIndexed { i, color ->
            // Die erste Platte ist offen, die anderen schauen nur unten heraus.
            val top = if (i == 0) full * 0.2f else full - 17.dp * (colors.size - i)
            Box(Modifier.offset(y = top).fillMaxWidth().height(full).clip(RoundedCornerShape(12.dp)).background(color)) {
                if (i == 0) Tiles(SlabColors.Black, rows = 2, columns = 3, Modifier.padding(8.dp).padding(top = 12.dp))
            }
        }
    }
}

@Composable
private fun Tiles(ink: Color, rows: Int, columns: Int, modifier: Modifier = Modifier, filled: Int = 0) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(rows) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(columns) { column ->
                    val shape = RoundedCornerShape(6.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(if (columns == 3) 22.dp else 16.dp)
                            .clip(shape)
                            .background(if (row * columns + column < filled) ink else Color.Transparent)
                            .border(1.2.dp, ink, shape)
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlSample(set: AccentSet) {
    Box(Modifier.fillMaxSize()) {
        // Von hinten nach vorn: unterste Platte zuerst
        Box(Modifier.fillMaxWidth().height(142.dp).clip(RoundedCornerShape(12.dp)).background(set.top))
        Box(Modifier.fillMaxWidth().height(106.dp).clip(RoundedCornerShape(12.dp)).background(set.slabs?.play ?: SlabColors.Sky))
        Column(Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(12.dp)).background(set.bottom).padding(8.dp)) {
            Bar(SlabColors.Black, 0.6f, 9.dp)
            Spacer(Modifier.height(10.dp))
            Tiles(SlabColors.Black, rows = 2, columns = 4, filled = 2)
        }
        Bar(SlabColors.Black, 0.8f, 9.dp, Modifier.offset(x = 8.dp, y = 89.dp))
        Bar(SlabColors.Black, 0.5f, 8.dp, Modifier.offset(x = 8.dp, y = 119.dp))
    }
}

@Composable
private fun WindowSample(set: AccentSet) {
    Column(Modifier.fillMaxHeight()) {
        Column(Modifier.fillMaxWidth().height(54.dp).background(set.middle).padding(8.dp), verticalArrangement = Arrangement.Bottom) {
            Bar(SlabColors.Black, 0.65f, 11.dp)
        }
        repeat(3) { i ->
            Row(
                Modifier.padding(start = 7.dp, end = 7.dp, top = 7.dp).fillMaxWidth().height(28.dp)
                    .clip(RoundedCornerShape(8.dp)).background(SlabColors.Cream.copy(alpha = 0.1f)).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(16.dp).clip(RoundedCornerShape(50)).background(listOf(set.bottom, set.top, set.middle)[i]))
                Spacer(Modifier.width(6.dp))
                Bar(SlabColors.Cream, 0.8f, 6.dp)
            }
        }
    }
}

@Composable
private fun LoadingSample() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SlabLoader() }
}
