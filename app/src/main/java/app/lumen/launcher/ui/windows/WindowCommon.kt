@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.lumen.launcher.ui.windows

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.delay

enum class WindowKind { PODCASTS, LOCALSEND, WIFI, BLUETOOTH, NOTIFICATIONS, NOTES, TIMER, CALENDAR, CALCULATOR, MONITOR, HIDDEN, TODAY, QR, VOICE, HABITS, ROUTINES, TASKS, HOTSPOT }

@Composable
fun CircleButton(
    icon: ImageVector,
    onClick: () -> Unit,
    ink: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    filled: Color? = null,
    iconTint: Color = ink,
) {
    Box(
        modifier
            .size(size)
            .pressable(onClick = onClick, pressedScale = 0.88f)
            .clip(CircleShape)
            .background(filled ?: Color.Transparent)
            .border(if (filled == null) 2.dp else 0.dp, ink, CircleShape),
        contentAlignment = Alignment.Center,
    ) { SlabIcon(icon, iconTint, size = size * 0.48f) }
}

@Composable
fun BackButton(ink: Color, onClick: () -> Unit) {
    CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, onClick, ink)
}

/** Creme-Suchpille wie im Stapel. */
@Composable
fun WindowSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
) {
    val ink = SlabColors.Black
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = SlabType.Body.copy(color = ink),
        cursorBrush = SolidColor(ink),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onGo() }, onGo = { onGo() }),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Row(
                Modifier.clip(shape).background(SlabColors.Cream).height(48.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlabIcon(Icons.Rounded.Search, ink, size = 18.dp)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) BasicText(hint, style = SlabType.Body.copy(color = ink.copy(alpha = 0.45f)))
                    inner()
                }
                if (value.isNotEmpty()) {
                    AnimatedVisibility(visible = true, enter = fadeIn(), exit = fadeOut()) {
                        SlabIcon(
                            Icons.Rounded.Close,
                            ink,
                            Modifier.pressable(onClick = { if (onClear != null) onClear() else onValueChange("") }),
                            size = 18.dp,
                        )
                    }
                }
            }
        },
    )
}

/** Fortschritt mit Ziehen/Tippen zum Springen; Zeiten darunter. */
@Composable
fun SeekBar(player: Player?, accent: Color, ink: Color, modifier: Modifier = Modifier) {
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (true) {
            position = player?.currentPosition ?: 0L
            duration = player?.duration?.takeIf { it > 0 } ?: 0L
            delay(250)
        }
    }
    val fraction = dragFraction ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(player) {
                    detectTapGestures { o -> if (duration > 0) player?.seekTo((o.x / size.width * duration).toLong()) }
                }
                .pointerInput(player) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragFraction = (o.x / size.width).coerceIn(0f, 1f) },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            dragFraction?.let { f -> if (duration > 0) player?.seekTo((f * duration).toLong()) }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                val y = size.height / 2
                val stroke = 3.dp.toPx()
                drawLine(ink.copy(alpha = 0.2f), Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
                drawLine(accent, Offset(0f, y), Offset(size.width * fraction, y), stroke, StrokeCap.Round)
                drawCircle(accent, if (dragFraction != null) 9.dp.toPx() else 7.dp.toPx(), Offset(size.width * fraction, y))
            }
        }
        Row {
            BasicText(formatDuration((fraction * duration / 1000).toLong()).ifEmpty { "0:00" }, style = SlabType.Small.copy(color = ink.copy(alpha = 0.6f), fontSize = 11.sp))
            Spacer(Modifier.weight(1f))
            BasicText(formatDuration(duration / 1000), style = SlabType.Small.copy(color = ink.copy(alpha = 0.6f), fontSize = 11.sp))
        }
    }
}

/** Abschnitts-Label wie "RESULTS" in der Vorlage. */
@Composable
fun WindowLabel(text: String, ink: Color, modifier: Modifier = Modifier) {
    BasicText(text.uppercase(), style = SlabType.Label.copy(color = ink.copy(alpha = 0.6f)), modifier = modifier)
}

@Composable
fun CenterMessage(text: String, ink: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp), contentAlignment = Alignment.Center) {
        BasicText(text, style = SlabType.Body.copy(color = ink.copy(alpha = 0.6f)))
    }
}

/** Schmale Platte unten: läuft gerade + Play/Pause + Stopp. */
@Composable
fun MiniPlayer(
    title: String,
    subtitle: String?,
    isPlaying: Boolean,
    color: Color,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onStop: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(color)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).pressable(onClick = onOpen, pressedScale = 0.98f)) {
            BasicText(title, style = SlabType.SmallBold.copy(color = SlabColors.Black), maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { BasicText(it, style = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.65f), fontSize = 11.sp), maxLines = 1) }
        }
        Spacer(Modifier.width(10.dp))
        CircleButton(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, onToggle, SlabColors.Black, size = 42.dp, filled = SlabColors.Black, iconTint = color)
        Spacer(Modifier.width(8.dp))
        CircleButton(Icons.Rounded.Close, onStop, SlabColors.Black, size = 42.dp)
    }
}

/** "0:07", "12:30", "1:02:03"; leer bei unbekannter Länge. */
fun formatDuration(seconds: Long): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
