package app.lumen.launcher.ui.control

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.lumen.launcher.R
import app.lumen.launcher.system.ControlState
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.system.Hotspot
import app.lumen.launcher.system.HotspotState
import app.lumen.launcher.system.NowPlaying
import app.lumen.launcher.system.VolumeKind
import app.lumen.launcher.ui.components.Handle
import app.lumen.launcher.ui.components.LayoutAnchor
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.SlabSlider
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.windows.SlabButton
import app.lumen.launcher.ui.windows.WindowOrigin

private val Radius = 30.dp
private val Overlap = 48.dp

/**
 * Steuerung aus mehreren Platten, die von oben hereinfallen. Jede untere zeichnet ihre Farbe nach
 * oben unter die vorige → überlappende runde Kanten. Aufgeklappt ([ControlPull.expanded]) kommen
 * Werkzeuge und weitere Lautstärken dazu, dann lässt sich der Inhalt scrollen.
 */
@Composable
fun ControlPanel(
    state: ControlState,
    layout: TileLayout,
    onLayout: (TileLayout) -> Unit,
    visible: (ControlTile) -> Boolean,
    busy: Set<ControlTile>,
    canArrange: Boolean,
    allVolumes: Boolean,
    pull: ControlPull,
    editor: TileEditor,
    scroll: ScrollState,
    media: NowPlaying,
    notes: Int,
    canPower: Boolean,
    onTile: (ControlTile, WindowOrigin?) -> Unit,
    onDetails: (ControlTile, WindowOrigin?) -> Unit,
    onNotes: (WindowOrigin?) -> Unit,
    onPower: () -> Unit,
    onBrightness: (Float) -> Unit,
    onBrightnessLocked: () -> Unit,
    onVolume: (Float) -> Unit,
    onVolumeKind: (VolumeKind, Float) -> Unit,
    onMediaClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = SlabColors.Black
    val view = LocalView.current
    // Folgt dem Theme: Tür-Farbe oben, Mittelband, oberes Band (Standard: Lime, Lavendel→Blau, Orange).
    val accent = LocalAccent.current
    val expanded = pull.expanded
    val editing = editor.editing
    // Live, auch wenn er über Android geschaltet wird. Einschalten dauert, bis dahin dreht die Kachel.
    val hotspot by Hotspot.state.collectAsStateWithLifecycle()
    SideEffect {
        editor.onStart = { Haptics.longPress(view) }
        editor.onMove = { tile, area, index ->
            val next = layout.move(tile, area, index, visible)
            if (next != layout) {
                Haptics.tick(view)
                onLayout(next)
            }
        }
    }
    TileAutoScroll(editor, scroll, with(LocalDensity.current) { 72.dp.toPx() })

    @Composable
    fun grid(area: TileArea) = TileGrid(area, layout[area].filter(visible), editor, ink) { tile ->
        val details: ((WindowOrigin?) -> Unit)? = if (tile.hasDetails) ({ onDetails(tile, it) }) else null
        ControlTileView(
            tile = tile,
            active = tile.active(state) || (tile == ControlTile.HOTSPOT && hotspot == HotspotState.ON),
            busy = tile in busy || (tile == ControlTile.HOTSPOT && (hotspot == HotspotState.TURNING_ON || hotspot == HotspotState.TURNING_OFF)),
            editing = editing,
            hidden = area == TileArea.HIDDEN,
            ink = ink,
            onClick = { origin ->
                if (!editing) onTile(tile, origin)
                // Beim Anordnen blendet ein Tipp die Kachel aus oder holt sie zurück.
                else onLayout(layout.move(tile, if (area == TileArea.HIDDEN) TileArea.MORE else TileArea.HIDDEN, Int.MAX_VALUE, visible))
            },
            onDetails = details,
            longPressDetails = !canArrange,
        )
    }

    // Erst abrunden, dann füllen: Sonst bleibt der weiße Grund an den unteren Ecken eckig stehen
    // und schaut neben der runden letzten Platte (z. B. „Läuft gerade“) als weiße Ecke hervor.
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = Radius, bottomEnd = Radius)).background(Color.White)) {
    // Der Streifen hinter der Statusleiste scrollt nicht mit, sonst lägen Kacheln unter Uhrzeit und Akku.
    Spacer(Modifier.zIndex(5f).fillMaxWidth().background(accent.bottom).topBarPadding())
    Column(Modifier.weight(1f, fill = false).fillMaxWidth().tileDrag(editor, canArrange).verticalScroll(scroll)) {
        // --- Erste Platte: Titel, Kacheln, Helligkeit
        Column(
            Modifier
                .zIndex(4f)
                .fillMaxWidth()
                .slabUp(accent.bottom, Radius, Overlap)
                .padding(horizontal = 18.dp)
                .padding(top = 22.dp, bottom = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    if (editing) "Anordnen" else stringResource(R.string.control),
                    style = SlabType.Headline.copy(color = ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (editing) {
                    SlabButton("Fertig", ink, onClick = { editor.editing = false })
                } else {
                    val bell = remember { LayoutAnchor() }
                    Row(
                        Modifier
                            .onPlaced { bell.coordinates = it }
                            .pressable(onClick = { onNotes(bell.windowOrigin(accent.bottom)) }, pressedScale = 0.9f)
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SlabIcon(Icons.Rounded.Notifications, ink, size = 24.dp)
                        if (notes > 0) {
                            Spacer(Modifier.width(4.dp))
                            BasicText("$notes", style = SlabType.SmallBold.copy(color = ink))
                        }
                    }
                    if (canPower) {
                        SlabIcon(
                            Icons.Rounded.PowerSettingsNew, ink,
                            Modifier.pressable(onClick = onPower, pressedScale = 0.9f).padding(8.dp),
                            size = 24.dp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            grid(TileArea.TOP)
            Spacer(Modifier.height(14.dp))
            SlabSlider(
                icon = Icons.Rounded.LightMode,
                label = stringResource(R.string.brightness),
                value = state.brightness,
                onValueChange = onBrightness,
                enabled = state.canWriteSettings,
                onDisabledClick = onBrightnessLocked,
                trailing = if (state.canWriteSettings) "${(state.brightness * 100).toInt()}%" else stringResource(R.string.tap_to_allow),
            )
        }

        // --- Zweite Platte: Lautstärke
        Column(
            Modifier
                .zIndex(3f)
                .fillMaxWidth()
                .slabUp(accent.slabs?.play ?: SlabColors.Sky, Radius, Overlap)
                .padding(horizontal = 18.dp)
                .padding(top = 22.dp, bottom = 20.dp)
        ) {
            SlabSlider(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                label = if (expanded && allVolumes) "Medien" else stringResource(R.string.volume),
                value = state.volume,
                onValueChange = onVolume,
            )
            Unfold(expanded && allVolumes) {
                Column {
                    VolumeKind.entries.forEach { kind ->
                        Spacer(Modifier.height(10.dp))
                        SlabSlider(
                            icon = when (kind) {
                                VolumeKind.RING -> Icons.Rounded.RingVolume
                                VolumeKind.NOTIFICATION -> Icons.Rounded.NotificationsActive
                                VolumeKind.ALARM -> Icons.Rounded.Alarm
                            },
                            label = kind.label,
                            value = state.volumes[kind] ?: 0f,
                            onValueChange = { onVolumeKind(kind, it) },
                        )
                    }
                }
            }
        }

        // --- Dritte Platte, nur aufgeklappt: Werkzeuge. Die Platte zeichnet Unfold selbst (siehe dort).
        Unfold(expanded || editing, Modifier.zIndex(2f), plate = SlabColors.Cream) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(top = 20.dp, bottom = 20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(TileArea.MORE.title.uppercase(), style = SlabType.Label.copy(color = ink), modifier = Modifier.weight(1f))
                    if (canArrange && !editing) SlabButton("Anpassen", ink, onClick = { editor.editing = true })
                }
                Spacer(Modifier.height(12.dp))
                grid(TileArea.MORE)
                Unfold(editing) {
                    Column {
                        Spacer(Modifier.height(20.dp))
                        BasicText(TileArea.HIDDEN.title.uppercase(), style = SlabType.Label.copy(color = ink))
                        BasicText(
                            "Gedrückt halten und ziehen zum Verschieben, antippen zum Aus- oder Einblenden. Oben passen ${TileLayout.MAX_TOP} Kacheln hin.",
                            style = SlabType.Small.copy(color = ink.copy(alpha = 0.65f)),
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                        )
                        grid(TileArea.HIDDEN)
                        Spacer(Modifier.height(16.dp))
                        SlabButton("Standard wiederherstellen", ink, onClick = { onLayout(TileLayout.Default) })
                    }
                }
            }
        }

        // --- Letzte Platte: Läuft gerade. Sie dehnt sich, wenn man nach unten zieht.
        Column(
            Modifier
                .zIndex(1f)
                .fillMaxWidth()
                .slabUp(accent.top, Radius, Overlap)
                .padding(horizontal = 18.dp)
                .padding(top = 20.dp, bottom = 12.dp)
        ) {
            BasicText(stringResource(R.string.now_playing).uppercase(), style = SlabType.Label.copy(color = ink))
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).pressable(onClick = onMediaClick, pressedScale = 0.98f)) {
                    BasicText(
                        when (media) {
                            is NowPlaying.Active -> media.title
                            NowPlaying.Idle -> stringResource(R.string.nothing_playing)
                            NowPlaying.NoAccess -> stringResource(R.string.media_connect)
                        },
                        style = SlabType.Title.copy(color = ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (media is NowPlaying.Active && media.artist != null) {
                        BasicText(media.artist, style = SlabType.Small.copy(color = ink.copy(alpha = 0.7f)), maxLines = 1)
                    }
                }
                Spacer(Modifier.width(14.dp))
                RoundButton(
                    icon = when {
                        media is NowPlaying.Active && media.playing -> Icons.Rounded.Pause
                        media is NowPlaying.Active -> Icons.Rounded.PlayArrow
                        else -> Icons.Rounded.MusicNote
                    },
                    onClick = onMediaClick,
                )
            }
            // Höhe erst im Layout gelesen: Beim Ziehen wird nichts neu zusammengesetzt.
            Spacer(
                Modifier.layout { measurable, constraints ->
                    val h = 16.dp.roundToPx() + pull.stretchPx.toInt().coerceAtLeast(0)
                    val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                    layout(placeable.width, h) { placeable.place(0, 0) }
                }
            )
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Handle(ink) }
        }
    }
    }
}

/**
 * Klappt Inhalt federnd auf und zu.
 *
 * [plate] = Farbe einer eigenen Platte (wie [slabUp]). Sie liegt außerhalb der Ein-/Ausblend-Ebene:
 * Mit Alpha < 1 zeichnet Compose den Inhalt offscreen und schneidet ihn an seinen Grenzen ab – die
 * nach oben verlängerte Platte fehlte dann, und hinter den runden Ecken der Platte darüber schien
 * Fremdes durch. So bleibt sie deckend und wächst mit der animierten Höhe.
 *
 * Nur während der Animation wird der Inhalt auf die animierte Höhe beschnitten, sonst ragt er unten
 * über die eigene Platte (z. B. schwarze Regler in die Ecken). In Ruhe nicht: Gezogene Kacheln
 * müssen aus dem Bereich heraus dürfen.
 */
@Composable
private fun Unfold(visible: Boolean, modifier: Modifier = Modifier, plate: Color? = null, content: @Composable () -> Unit) {
    val state = remember { MutableTransitionState(visible) }
    state.targetState = visible
    AnimatedVisibility(
        state,
        modifier
            .then(if (plate != null) Modifier.slabUp(plate, Radius, Overlap) else Modifier)
            // Liest den Zustand nur in der Ebene: kein Recompose pro Frame.
            .graphicsLayer { clip = !state.isIdle },
        enter = expandVertically(spring(dampingRatio = 0.82f, stiffness = 380f), expandFrom = Alignment.Top, clip = false) + fadeIn(),
        exit = shrinkVertically(spring(dampingRatio = 1f, stiffness = 520f), shrinkTowards = Alignment.Top, clip = false) + fadeOut(spring(stiffness = 1_500f)),
    ) { content() }
}

private fun Modifier.slabUp(color: Color, radius: Dp, extendUp: Dp) = drawBehind {
    val r = radius.toPx()
    val up = extendUp.toPx()
    drawRoundRect(color, topLeft = Offset(0f, -up), size = Size(size.width, size.height + up), cornerRadius = CornerRadius(r, r))
}

private fun LayoutAnchor.windowOrigin(color: Color): WindowOrigin? =
    bounds()?.takeUnless { it.isEmpty }?.let { WindowOrigin(it, color) }

@Composable
private fun RoundButton(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier
            .size(50.dp)
            .pressable(onClick = onClick, pressedScale = 0.9f)
            .clip(CircleShape)
            .border(2.dp, SlabColors.Black, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        SlabIcon(icon, SlabColors.Black, size = 24.dp)
    }
}
