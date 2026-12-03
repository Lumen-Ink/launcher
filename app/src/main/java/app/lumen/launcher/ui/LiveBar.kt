package app.lumen.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.localsend.LsServer
import app.lumen.launcher.localsend.Receive
import app.lumen.launcher.system.NowPlaying
import app.lumen.launcher.system.TimerState
import app.lumen.launcher.system.Timers
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.windows.Transfer
import app.lumen.launcher.ui.windows.countdown
import app.lumen.launcher.ui.windows.rememberLast
import app.lumen.launcher.ui.windows.rememberTick

enum class LiveKind { TIMER, TRANSFER, MEDIA }

private class Live(val kind: LiveKind, val icon: ImageVector, val text: String, val alert: Boolean = false)

/**
 * Zeigt das Wichtigste, was gerade läuft: abgelaufener Timer, Übertragung, laufender Timer,
 * Stoppuhr, Musik. Animiert nur bei Änderungen, es läuft keine Endlos-Animation im Hintergrund.
 */
@Composable
fun LiveBar(transfer: Transfer, media: NowPlaying, showTimers: Boolean, maxText: Dp, onClick: (LiveKind) -> Unit, modifier: Modifier = Modifier) {
    val timers by Timers.timers.collectAsStateWithLifecycle()
    val watch by Timers.stopwatch.collectAsStateWithLifecycle()
    val receive by LsServer.state.collectAsStateWithLifecycle()
    val next = timers.filter { it.state == TimerState.RUNNING }.minByOrNull { it.end }
    val now = rememberTick(active = showTimers && (next != null || watch.running), periodMs = 500)

    val receiving = receive as? Receive.Receiving
    val sending = transfer as? Transfer.Sending
    val playing = (media as? NowPlaying.Active)?.takeIf { it.playing }
    val live = when {
        showTimers && timers.any { it.state == TimerState.DONE } -> Live(LiveKind.TIMER, Icons.Rounded.Timer, "Fertig", alert = true)
        sending != null -> Live(LiveKind.TRANSFER, Icons.Rounded.SwapHoriz, "${(sending.fraction * 100).toInt()} %")
        receiving != null -> Live(LiveKind.TRANSFER, Icons.Rounded.SwapHoriz, "${(receiving.fraction * 100).toInt()} %")
        showTimers && next != null -> Live(LiveKind.TIMER, Icons.Rounded.Timer, countdown(next.left(now)))
        showTimers && watch.running -> Live(LiveKind.TIMER, Icons.Rounded.HourglassEmpty, countdown((watch.elapsed(now) - 999).coerceAtLeast(0)))
        playing != null -> Live(LiveKind.MEDIA, Icons.Rounded.MusicNote, playing.title)
        else -> null
    }
    val shown = rememberLast(live)
    AnimatedVisibility(
        visible = live != null,
        enter = fadeIn() + scaleIn(spring(dampingRatio = 0.6f, stiffness = 420f), initialScale = 0.6f),
        exit = fadeOut() + scaleOut(targetScale = 0.6f),
        modifier = modifier,
    ) {
        if (shown != null) {
            val accent = LocalAccent.current
            val fill = if (shown.alert) SlabColors.Cream else SlabColors.Black
            val ink = if (shown.alert) SlabColors.Black else accent.bottom
            Row(
                Modifier
                    .height(22.dp)
                    .pressable(onClick = { onClick(shown.kind) }, pressedScale = 0.93f)
                    .clip(RoundedCornerShape(13.dp))
                    .background(fill)
                    .animateContentSize(spring(dampingRatio = 0.75f, stiffness = 420f, visibilityThreshold = IntSize.VisibilityThreshold))
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlabIcon(shown.icon, ink, size = 14.dp)
                Spacer(Modifier.width(5.dp))
                BasicText(
                    shown.text, style = SlabType.SmallBold.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = maxText),
                )
            }
        }
    }
}
