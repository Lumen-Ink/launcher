package app.lumen.launcher.ui.dream

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.R
import app.lumen.launcher.data.LauncherSettings
import app.lumen.launcher.dream.dreamPosition
import app.lumen.launcher.dream.isNight
import app.lumen.launcher.system.NowPlaying
import app.lumen.launcher.system.currentMinute
import app.lumen.launcher.system.formatTime
import app.lumen.launcher.system.minuteClock
import app.lumen.launcher.system.nextAlarm
import app.lumen.launcher.system.nowPlaying
import app.lumen.launcher.ui.theme.AccentSets
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.theme.Winter
import app.lumen.launcher.ui.windows.CircleButton
import java.time.ZoneId
import kotlinx.coroutines.flow.distinctUntilChanged

private const val DAY_BRIGHTNESS = 0.2f
private const val NIGHT_BRIGHTNESS = 0.01f

/**
 * Inhalt des Ruhebildschirms: schwarzer Grund, keine Animationen. Neu gezeichnet wird nur zur vollen
 * Minute (Uhr und neue Position) oder wenn sich die Wiedergabe ändert.
 */
@Composable
fun DreamScreen(settings: LauncherSettings, onBrightness: (Float) -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val now by remember { minuteClock() }.collectAsStateWithLifecycle(currentMinute())
    val accentId by settings.accent.collectAsStateWithLifecycle()
    val holiday by settings.holidayMode.collectAsStateWithLifecycle()
    val formats by settings.formats.collectAsStateWithLifecycle()
    val is24h = formats.copy(systemIs24h = DateFormat.is24HourFormat(context)).is24h
    val night = isNight(now.hour)
    LaunchedEffect(night) { onBrightness(if (night) NIGHT_BRIGHTNESS else DAY_BRIGHTNESS) }

    val accent = Winter.resolve(holiday, now.toLocalDate(), AccentSets.byId(accentId)).bottom
    val minute = now.atZone(ZoneId.systemDefault()).toEpochSecond() / 60
    val (x, y) = dreamPosition(minute)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onExit)
    ) {
        Column(
            Modifier.drift(x, y).padding(28.dp).widthIn(max = 320.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val ink = if (night) SlabColors.Cream.copy(alpha = 0.22f) else SlabColors.Cream.copy(alpha = 0.8f)
            BasicText(formatTime(now.hour * 60 + now.minute, is24h), style = SlabType.Display.copy(color = if (night) ink else accent))
            if (!night) {
                BasicText(formats.shortDate(now.toLocalDate()), style = SlabType.Title.copy(color = ink))
                val alarm = remember(now, is24h) { context.nextAlarm(is24h) }
                if (alarm != null) {
                    Spacer(Modifier.height(6.dp))
                    BasicText(stringResource(R.string.dream_next_alarm, alarm), style = SlabType.Body.copy(color = ink))
                }
                Media(ink)
            }
        }
    }
}

/** Laufende Musik mit Play/Pause und Weiter; ohne Medien-Zugriff oder Wiedergabe bleibt der Platz leer. */
@Composable
private fun Media(ink: Color) {
    val context = LocalContext.current
    // Nur sichtbare Änderungen zählen, sonst würde jede Meldung des Players neu zeichnen.
    val media by remember {
        context.nowPlaying().distinctUntilChanged { a, b ->
            a is NowPlaying.Active && b is NowPlaying.Active &&
                a.title == b.title && a.artist == b.artist && a.playing == b.playing && a.canSkip == b.canSkip
        }
    }.collectAsStateWithLifecycle(NowPlaying.Idle)
    val active = media as? NowPlaying.Active ?: return

    Spacer(Modifier.height(24.dp))
    BasicText(
        active.title,
        style = SlabType.Body.copy(color = ink, fontSize = 17.sp, textAlign = TextAlign.Center),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    active.artist?.let { BasicText(it, style = SlabType.Small.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        CircleButton(if (active.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, { active.toggle() }, ink, size = 56.dp)
        if (active.canSkip) CircleButton(Icons.Rounded.SkipNext, { active.next() }, ink, size = 56.dp)
    }
}

/** Setzt den Inhalt an die Stelle [x]/[y] (0..1) des freien Platzes. */
private fun Modifier.drift(x: Float, y: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place(
            ((constraints.maxWidth - placeable.width).coerceAtLeast(0) * x).toInt(),
            ((constraints.maxHeight - placeable.height).coerceAtLeast(0) * y).toInt(),
        )
    }
}
