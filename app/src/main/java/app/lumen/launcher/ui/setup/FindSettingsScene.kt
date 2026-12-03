package app.lumen.launcher.ui.setup

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.launcher.data.Slab
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.theme.slabColor
import app.lumen.launcher.ui.theme.slabTitle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Finger = 38.dp
private val SystemHeight = 62.dp

private enum class FindStep(val label: String, val icon: ImageVector) {
    SWIPE("Hochwischen", Icons.Rounded.KeyboardArrowUp),
    TAP("Regler antippen", Icons.Rounded.Tune),
    DONE("Da!", Icons.Rounded.Settings),
}

/** Macht den Weg zu den Einstellungen vor: Stapel hochziehen, unten bei "System" auf die Regler tippen. */
@Composable
internal fun FindSettingsScene(ink: Color) {
    val up = remember { Animatable(0f) }
    val page = remember { Animatable(0f) }
    val press = remember { Animatable(0f) }
    // Finger als Anteil der Fläche. [aim]: 0 = freie Position, 1 = genau auf den Reglern
    val fingerY = remember { Animatable(0.8f) }
    val fingerAlpha = remember { Animatable(0f) }
    val aim = remember { Animatable(0f) }
    var step by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        delay(900)
        while (true) {
            step = 0
            aim.snapTo(0f)
            fingerY.snapTo(0.85f)
            fingerAlpha.animateTo(1f, tween(180))
            coroutineScope {
                launch { up.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
                fingerY.animateTo(0.3f, tween(700, easing = FastOutSlowInEasing))
            }
            fingerAlpha.animateTo(0f, tween(180))
            step = 1
            fingerY.snapTo(0.5f)
            delay(350)
            fingerAlpha.animateTo(1f, tween(180))
            aim.animateTo(1f, tween(750, easing = FastOutSlowInEasing))
            delay(150)
            press.animateTo(1f, tween(130))
            press.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 420f))
            step = 2
            coroutineScope {
                launch { fingerAlpha.animateTo(0f, tween(160)) }
                page.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 260f))
            }
            delay(2_300)
            page.animateTo(0f, tween(320))
            up.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
            delay(450)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val phoneH = (maxHeight - 104.dp).coerceIn(150.dp, 420.dp)
        val phoneW = phoneH * 0.52f
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .rise(rememberEntrance(80), 70.dp)
                    .size(phoneW, phoneH)
                    .semantics { contentDescription = "Nach oben wischen, dann bei System auf das Regler-Symbol tippen" }
                    .clip(RoundedCornerShape(32.dp))
                    .background(Color.Black)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(26.dp))
            ) {
                MiniClock(phoneW)
                StackWithSystem(Modifier.graphicsLayer { translationY = (1f - up.value) * size.height * 1.05f }) { press.value }
                MiniSettings(Modifier.graphicsLayer { translationX = (1f - page.value) * size.width * 1.05f })
                Box(
                    Modifier
                        .graphicsLayer {
                            val w = (phoneW - 12.dp).toPx()
                            val h = (phoneH - 12.dp).toPx()
                            val half = Finger.toPx() / 2f
                            val targetX = w - 20.dp.toPx()
                            val targetY = h - SystemHeight.toPx() + 18.dp.toPx()
                            translationX = w / 2f + (targetX - w / 2f) * aim.value - half
                            translationY = fingerY.value * h + (targetY - fingerY.value * h) * aim.value - half
                            alpha = fingerAlpha.value * 0.85f
                            val s = 1f - press.value * 0.25f
                            scaleX = s
                            scaleY = s
                        }
                        .size(Finger)
                        .border(4.dp, SlabColors.Black, CircleShape)
                        .padding(2.dp)
                        .border(3.dp, SlabColors.Cream, CircleShape) // offene Mitte, damit man das Symbol darunter sieht
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FindStep.entries.forEachIndexed { i, s -> StepChip(s, i == step, ink, Modifier.pop(rememberEntrance(320 + i * 90))) }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .rise(rememberEntrance(640))
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(SlabColors.Black)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlabIcon(Icons.Rounded.Search, SlabColors.Cream, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                BasicText("Oder suche nach „Einstellungen“", style = SlabType.SmallBold.copy(color = SlabColors.Cream), maxLines = 1)
            }
        }
    }
}

@Composable
private fun StepChip(step: FindStep, active: Boolean, ink: Color, modifier: Modifier) {
    val accent = LocalAccent.current
    val fill by animateColorAsState(if (active) ink else Color.Transparent, spring(stiffness = 320f), label = "find")
    val content by animateColorAsState(if (active) accent.bottom else ink, spring(stiffness = 320f), label = "find-ink")
    val scale by animateFloatAsState(if (active) 1f else 0.94f, spring(dampingRatio = 0.45f, stiffness = 360f), label = "find-scale")
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .height(38.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.8.dp, ink, CircleShape)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SlabIcon(step.icon, content, size = 18.dp)
        Spacer(Modifier.width(5.dp))
        BasicText(step.label, style = SlabType.SmallBold.copy(color = content), maxLines = 1)
    }
}

/** Wie der echte Stapel, unten die System-Platte mit den Reglern rechts. */
@Composable
private fun StackWithSystem(modifier: Modifier, press: () -> Float) {
    val accent = LocalAccent.current
    Column(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(SlabColors.Night)
            .padding(top = 16.dp)
    ) {
        Box(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(24.dp).clip(RoundedCornerShape(10.dp)).background(SlabColors.Cream))
        Spacer(Modifier.height(12.dp))
        Slab.entries.filter { it != Slab.SYSTEM }.forEachIndexed { i, slab ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(if (i == 0) SlabColors.Night else slabColor(Slab.entries[i - 1]))
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(slabColor(slab))
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) { MiniBar(SlabColors.Black, 0.35f, 7.dp) }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(SystemHeight)
                .background(slabColor(Slab.SPIELEN))
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(slabColor(Slab.SYSTEM))
                .padding(start = 10.dp, end = 5.dp, top = 3.dp),
        ) {
            BasicText(
                slabTitle(Slab.SYSTEM),
                style = SlabType.SmallBold.copy(color = SlabColors.Black, fontSize = 13.sp),
                modifier = Modifier.weight(1f).padding(top = 6.dp),
            )
            Box(
                Modifier
                    .size(30.dp)
                    .graphicsLayer {
                        val s = 1f + press() * 0.25f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(accent.bottom)
                    .border(1.6.dp, SlabColors.Black, CircleShape),
                contentAlignment = Alignment.Center,
            ) { SlabIcon(Icons.Rounded.Tune, SlabColors.Black, size = 18.dp) }
        }
    }
}

@Composable
private fun MiniSettings(modifier: Modifier) {
    val accent = LocalAccent.current
    Column(modifier.fillMaxSize().background(SlabColors.Night)) {
        Column(Modifier.fillMaxWidth().background(SlabColors.Cream).padding(start = 10.dp, end = 10.dp, top = 18.dp, bottom = 10.dp)) {
            BasicText(
                "Einstellungen",
                style = SlabType.Headline.copy(color = SlabColors.Black, fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = (-0.5).sp),
                maxLines = 1, softWrap = false,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(5) { i -> MiniTab(active = i == 3, accent.bottom, Modifier.weight(1f)) }
            }
        }
        repeat(4) { i ->
            Row(
                Modifier
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp)
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.2.dp, SlabColors.Cream.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(18.dp).clip(RoundedCornerShape(6.dp)).background(if (i == 1) accent.bottom else SlabColors.Cream.copy(alpha = 0.2f)))
                Spacer(Modifier.width(8.dp))
                MiniBar(SlabColors.Cream, 0.7f, 6.dp)
            }
        }
    }
}

@Composable
private fun MiniTab(active: Boolean, color: Color, modifier: Modifier, height: Dp = 26.dp) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier.height(height).clip(shape).background(if (active) SlabColors.Black else Color.Transparent).border(1.2.dp, SlabColors.Black, shape),
        contentAlignment = Alignment.Center,
    ) { if (active) Box(Modifier.size(8.dp).clip(CircleShape).background(color)) }
}
