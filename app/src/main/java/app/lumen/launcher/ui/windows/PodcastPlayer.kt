package app.lumen.launcher.ui.windows

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.media.Playback
import app.lumen.launcher.system.NowPlaying
import app.lumen.launcher.ui.components.Handle
import app.lumen.launcher.ui.components.SegmentedToggle
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

private val Speeds = listOf(1f to "1×", 1.25f to "1,25×", 1.5f to "1,5×", 2f to "2×")

/**
 * Großer Podcast-Player: gleitet über die Podcast-Seite. Schließen per Pfeil, Zurück oder
 * Herunterziehen; die Wiedergabe läuft dabei weiter. [episode] = null, wenn nichts mehr läuft.
 */
@Composable
internal fun PodcastPlayer(open: Boolean, episode: NowPlaying.Active?, color: Color, onClose: () -> Unit) {
    val visible = open && episode != null
    val shown = rememberLast(episode)
    val slide = spring(dampingRatio = 0.88f, stiffness = 380f, visibilityThreshold = IntOffset(1, 1))
    LaunchedEffect(open, episode == null) { if (open && episode == null) onClose() }
    BackHandler(enabled = visible) { onClose() }

    AnimatedVisibility(visible, enter = slideInVertically(slide) { it }, exit = slideOutVertically(slide) { it }) {
        if (shown != null) PlayerPage(shown, color, onClose)
    }
}

@Composable
private fun PlayerPage(episode: NowPlaying.Active, color: Color, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val player by Playback.player.collectAsStateWithLifecycle()
    val artwork by Playback.artwork.collectAsStateWithLifecycle()
    val speed by Playback.podcastSpeed.collectAsStateWithLifecycle()
    val drag = remember { Animatable(0f) }
    val closeAt = with(LocalDensity.current) { 140.dp.toPx() }
    val ink = SlabColors.Black

    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = drag.value }
            .background(color)
            .pointerInput(Unit) { detectTapGestures { } } // nichts darunter antippbar
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta -> scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) } },
                onDragStopped = { velocity ->
                    if (drag.value > closeAt || velocity > 1_800f) onClose()
                    else drag.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 420f))
                },
            )
            .topBarPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Handle(ink)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            CircleButton(Icons.Rounded.KeyboardArrowDown, onClose, ink)
        }
        // Das Cover nimmt den freien Platz, damit die Tasten auch auf kleinen Displays sichtbar bleiben.
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(32.dp)).background(ink),
                contentAlignment = Alignment.Center,
            ) {
                SlabIcon(Icons.Rounded.Podcasts, color, size = 96.dp) // bleibt sichtbar, wenn es kein Cover gibt
                AsyncImage(artwork, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column(Modifier.fillMaxWidth()) {
            BasicText(
                episode.title,
                style = SlabType.Title.copy(color = ink, fontSize = 22.sp, lineHeight = 27.sp),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            episode.artist?.let {
                Spacer(Modifier.height(4.dp))
                BasicText(it, style = SlabType.Body.copy(color = ink.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(16.dp))
        SeekBar(player, accent = ink, ink = ink, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleButton(Icons.Rounded.Replay10, { Playback.seekBy(-10_000) }, ink, size = 60.dp)
            CircleButton(
                if (episode.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                { Playback.togglePlay() }, ink, size = 84.dp, filled = ink, iconTint = color,
            )
            CircleButton(Icons.Rounded.Forward30, { Playback.seekBy(30_000) }, ink, size = 60.dp)
        }
        Spacer(Modifier.height(20.dp))
        SegmentedToggle(
            options = Speeds.map { it.second },
            selected = Speeds.indexOfFirst { it.first == speed },
            onSelect = { Playback.setPodcastSpeed(Speeds[it].first) },
            ink = ink,
            selectedFill = ink, // Creme wäre auf hellen Themes nicht zu sehen
            selectedInk = color,
        )
    }
}
