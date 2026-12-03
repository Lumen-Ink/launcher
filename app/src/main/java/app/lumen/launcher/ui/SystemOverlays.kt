package app.lumen.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.lumen.launcher.shizuku.SystemAction
import app.lumen.launcher.system.BatteryState
import app.lumen.launcher.system.NetworkState
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.delay

/**
 * Lumens eigene Statusleiste. Außer der Live-Leiste nimmt sie keine Berührungen an; die von Android kommt weiterhin,
 * wenn man vom oberen Rand wischt. [time] = null auf der Uhr, dort steht die Zeit schon groß.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusStrip(
    time: String?,
    notes: Int,
    battery: BatteryState,
    network: NetworkState,
    bluetooth: Boolean,
    airplane: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
    live: @Composable () -> Unit = {},
) {
    val height = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val ink by animateColorAsState(if (dark) SlabColors.Black else SlabColors.Cream, spring(stiffness = 700f), label = "status")
    val style = SlabType.SmallBold.copy(color = ink)
    // Seitlich angeordnet: In der Mitte sitzt die Frontkamera.
    Row(
        modifier.fillMaxWidth().height(height).padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (time != null) {
            BasicText(time, style = style, maxLines = 1)
            Spacer(Modifier.width(10.dp))
        }
        if (notes > 0) {
            SlabIcon(Icons.Rounded.Notifications, ink, size = 14.dp)
            Spacer(Modifier.width(3.dp))
            BasicText(notes.toString(), style = style, maxLines = 1)
            Spacer(Modifier.width(10.dp))
        }
        live()
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (bluetooth) SlabIcon(Icons.Rounded.Bluetooth, ink, size = 14.dp)
            if (airplane) SlabIcon(Icons.Rounded.AirplanemodeActive, ink, size = 14.dp)
            when {
                network.connected -> SlabIcon(if (network.wifi) Icons.Rounded.Wifi else Icons.Rounded.SignalCellularAlt, ink, size = 15.dp)
                !airplane -> SlabIcon(Icons.Rounded.CloudOff, ink, size = 15.dp)
            }
            if (battery.charging) SlabIcon(Icons.Rounded.Bolt, ink, size = 14.dp)
            BasicText("${battery.percent}", style = style, maxLines = 1)
            Canvas(Modifier.size(width = 22.dp, height = 11.dp)) {
                val line = 1.5.dp.toPx()
                val body = Size(size.width - 3.dp.toPx(), size.height)
                drawRoundRect(
                    ink, Offset(line / 2, line / 2), Size(body.width - line, body.height - line),
                    CornerRadius(3.dp.toPx()), style = Stroke(line),
                )
                drawRoundRect(
                    ink, Offset(body.width + 1.dp.toPx(), size.height * 0.3f),
                    Size(2.dp.toPx(), size.height * 0.4f), CornerRadius(1.dp.toPx()),
                )
                val gap = line + 1.dp.toPx()
                drawRoundRect(
                    ink, Offset(gap, gap),
                    Size((body.width - 2 * gap) * battery.fraction.coerceIn(0f, 1f), body.height - 2 * gap),
                    CornerRadius(1.5.dp.toPx()),
                )
            }
        }
    }
}

/** Startet nur Lumen neu, nicht das Handy. Braucht kein Shizuku, steht aber mit im Ein/Aus-Menü. */
const val RESTART_LUMEN = -1

/**
 * Zwei schwarze Platten schließen sich von oben und unten. Läuft vor dem Sperren und vor
 * Lumens Neustart; währenddessen kommt keine Berührung durch.
 */
@Composable
fun Curtain(progress: () -> Float) {
    val visible by remember { derivedStateOf { progress() > 0.001f } }
    if (!visible) return
    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
        },
    ) {
        val p = progress().coerceIn(0f, 1f)
        val half = size.height / 2f + 1f
        val r = CornerRadius(36.dp.toPx() * (1f - p))
        val plate = Size(size.width, half + r.y)
        drawRoundRect(Color.Black, topLeft = Offset(0f, -plate.height + half * p), size = plate, cornerRadius = r)
        drawRoundRect(Color.Black, topLeft = Offset(0f, size.height - half * p), size = plate, cornerRadius = r)
    }
}

/** Ein/Aus-Menü als Platten. Neustarts und Ausschalten brauchen einen zweiten Tipp. */
@Composable
fun PowerMenu(open: Boolean, onDismiss: () -> Unit, onAction: (Int) -> Unit) {
    val progress = animateFloatAsState(
        if (open) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 420f), label = "power",
    )
    val visible by remember { derivedStateOf { progress.value > 0.01f } }
    var armed by remember { mutableIntStateOf(0) }
    LaunchedEffect(open) { if (!open) armed = 0 }
    LaunchedEffect(armed) {
        if (armed != 0) {
            delay(3_500)
            armed = 0
        }
    }
    if (!open && !visible) return
    BackHandler(enabled = open) { onDismiss() }

    val accent = LocalAccent.current
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.8f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(14.dp)
                .graphicsLayer { translationY = (1f - progress.value) * 120.dp.toPx() },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            @Composable
            fun entry(action: Int, icon: ImageVector, label: String, color: Color, confirm: Boolean) = PowerRow(
                icon = icon,
                label = if (armed == action) "Zum Bestätigen nochmal tippen" else label,
                color = if (armed == action) SlabColors.Cream else color,
            ) {
                // Beim Ausblenden nicht mehr reagieren
                if (open) {
                    if (confirm && armed != action) armed = action else { armed = 0; onAction(action) }
                }
            }
            entry(SystemAction.LOCK, Icons.Rounded.Lock, "Sperren", accent.bottom, confirm = false)
            entry(RESTART_LUMEN, Icons.Rounded.Refresh, "Launcher neu starten", lerp(accent.bottom, accent.middle, 0.5f), confirm = true)
            entry(SystemAction.REBOOT, Icons.Rounded.RestartAlt, "Handy neu starten", accent.middle, confirm = true)
            entry(SystemAction.SHUTDOWN, Icons.Rounded.PowerSettingsNew, "Ausschalten", accent.top, confirm = true)
        }
    }
}

@Composable
private fun PowerRow(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = onClick, pressedScale = 0.97f)
            .clip(RoundedCornerShape(26.dp))
            .background(color)
            .padding(horizontal = 22.dp, vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SlabIcon(icon, SlabColors.Black, size = 26.dp)
        Spacer(Modifier.width(16.dp))
        BasicText(label, style = SlabType.Title.copy(color = SlabColors.Black))
    }
}
