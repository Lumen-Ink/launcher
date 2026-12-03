package app.lumen.launcher.ui.components

import android.os.UserHandle
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.data.IconCache
import app.lumen.launcher.data.MonoIcon
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.theme.HeavyFont
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlin.math.roundToInt

val LocalIconCache = staticCompositionLocalOf<IconCache> { error("IconCache not provided") }

/** true = Linien-Icons (monochromes Layer, eingefärbt), false = Original-Icons. */
val LocalLineIcons = compositionLocalOf { true }

/** Hält die (lebenden) Koordinaten eines Elements, um beim Tap die Startanimation daraus aufzuziehen. */
class LayoutAnchor {
    var coordinates: LayoutCoordinates? = null
    fun bounds(): Rect? = coordinates?.takeIf { it.isAttached }?.boundsInWindow()
}

/** Abstand für die Statusleiste – auch, wenn die von Android gerade ausgeblendet ist. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Modifier.topBarPadding(): Modifier = windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)

/** true = Lumens Statusleiste ist aktiv, die von Android bleibt ausgeblendet. */
val LocalOwnStatusBar = staticCompositionLocalOf { false }

/** Apps mit neuen Mitteilungen (Paket + Nutzerprofil). */
val LocalNotifiedApps = compositionLocalOf { emptySet<String>() }
fun notifiedKey(packageName: String, user: UserHandle) = "$packageName|${user.hashCode()}"

/** Punkt an der Kachel, wenn die App neue Mitteilungen hat. */
@Composable
fun NoteDot(app: AppEntry, color: Color) {
    if (notifiedKey(app.component.packageName, app.user) in LocalNotifiedApps.current) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
    }
}

// ---------- Icons ----------

@Composable
fun AppIcon(app: AppEntry, size: Dp, modifier: Modifier = Modifier) {
    val cache = LocalIconCache.current
    var bitmap by remember(app.key) { mutableStateOf(cache.peek(app)) }
    if (bitmap == null) {
        LaunchedEffect(app.key) { bitmap = cache.get(app) }
    }
    Box(modifier.size(size)) {
        bitmap?.let {
            Image(bitmap = it, contentDescription = null, modifier = Modifier.fillMaxSize(), filterQuality = FilterQuality.High)
        }
    }
}

/**
 * Linien-Glyph einer App: das monochrome Icon-Layer (Android 13+) in [color] eingefärbt.
 * Hat die App keins, steht ihr Anfangsbuchstabe in Archivo Black da – passt zum Stil statt bunt rauszufallen.
 */
@Composable
fun AppGlyph(app: AppEntry, size: Dp, color: Color, modifier: Modifier = Modifier) {
    if (!LocalLineIcons.current) {
        AppIcon(app, size, modifier)
        return
    }
    val cache = LocalIconCache.current
    var mono by remember(app.key) { mutableStateOf(cache.peekMono(app)) }
    if (mono == null) {
        LaunchedEffect(app.key) { mono = cache.getMono(app) }
    }
    val fontSize = with(LocalDensity.current) { (size * 0.82f).toSp() }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        when (val m = mono) {
            is MonoIcon.Ready -> Image(
                bitmap = m.bitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                colorFilter = ColorFilter.tint(color),
                filterQuality = FilterQuality.High,
            )
            MonoIcon.None -> BasicText(
                app.label.take(1).uppercase(),
                style = TextStyle(fontFamily = HeavyFont, fontSize = fontSize, lineHeight = fontSize, color = color),
            )
            null -> Unit
        }
    }
}

@Composable
fun SlabIcon(vector: ImageVector, color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Image(imageVector = vector, contentDescription = null, colorFilter = ColorFilter.tint(color), modifier = modifier.size(size))
}

// ---------- Interaktion ----------

/**
 * Tap-Feedback ohne Ripple: das Element gibt unter dem Finger federnd nach (Scale-Spring).
 * Die Skalierung wird nur im graphicsLayer gelesen → kein Recompose pro Frame.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    pressedScale: Float = 0.96f,
    interactionSource: MutableInteractionSource? = null,
): Modifier {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "press",
    )
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick,
        )
}

// ---------- Regler ----------

/**
 * Brutalistischer Regler: Outline-Pille, Füllung in Tinte. Text und Icon wechseln exakt
 * an der Füllkante die Farbe (zweite, geclippte Ebene). Haptik-Tick alle 10 %.
 */
@Composable
fun SlabSlider(
    icon: ImageVector,
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    ink: Color = SlabColors.Black,
    onInk: Color = SlabColors.Cream,
    trailing: String = "${(value * 100).roundToInt()}%",
    enabled: Boolean = true,
    onDisabledClick: () -> Unit = {},
) {
    val view = LocalView.current
    val shape = RoundedCornerShape(18.dp)
    val shown by animateFloatAsState(value.coerceIn(0f, 1f), spring(stiffness = 900f), label = "slider")
    val currentValue by rememberUpdatedState(value)
    val onChange by rememberUpdatedState(onValueChange)
    val onDisabled by rememberUpdatedState(onDisabledClick)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .border(1.6.dp, ink, shape)
            .pointerInput(enabled) {
                detectTapGestures { offset ->
                    if (enabled) onChange((offset.x / size.width).coerceIn(0f, 1f)) else onDisabled()
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                var v = 0f
                detectHorizontalDragGestures(
                    onDragStart = { v = currentValue },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        val next = (v + dx / size.width).coerceIn(0f, 1f)
                        if ((next * 10).toInt() != (v * 10).toInt()) Haptics.tick(view)
                        v = next
                        onChange(next)
                    },
                )
            }
    ) {
        val fullWidthPx = constraints.maxWidth
        SliderContent(icon, label, trailing, ink, Modifier.fillMaxSize())
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(shown)
                .clipToBounds()
                .background(ink)
        ) {
            SliderContent(
                icon, label, trailing, onInk,
                Modifier.layout { measurable, c ->
                    val placeable = measurable.measure(Constraints.fixed(fullWidthPx, c.maxHeight))
                    layout(c.maxWidth, c.maxHeight) { placeable.place(0, 0) }
                },
            )
        }
    }
}

@Composable
private fun SliderContent(icon: ImageVector, label: String, trailing: String, color: Color, modifier: Modifier) {
    Row(modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        SlabIcon(icon, color)
        Spacer(Modifier.width(12.dp))
        BasicText(label, style = SlabType.Body.copy(color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
        Spacer(Modifier.weight(1f))
        BasicText(trailing, style = SlabType.Body.copy(color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
    }
}

// ---------- Segment-Schalter ----------

@Composable
fun SegmentedToggle(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    ink: Color,
    modifier: Modifier = Modifier,
    selectedFill: Color = SlabColors.Cream,
    selectedInk: Color = SlabColors.Black,
) {
    val outer = RoundedCornerShape(26.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(outer)
            .border(1.6.dp, ink, outer)
            .padding(4.dp)
    ) {
        options.forEachIndexed { i, option ->
            val isSelected = i == selected
            val fill by animateColorAsState(if (isSelected) selectedFill else Color.Transparent, spring(stiffness = 700f), label = "seg")
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .background(fill)
                    .pressable(onClick = { onSelect(i) }, pressedScale = 0.97f),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(option, style = SlabType.SmallBold.copy(fontSize = SlabType.Body.fontSize, color = if (isSelected) selectedInk else ink))
            }
        }
    }
}

/** Kleiner Griff-Balken, wie auf den Platten der Vorlage. */
@Composable
fun Handle(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(width = 40.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(color))
}
