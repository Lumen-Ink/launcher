package app.lumen.launcher.ui.control

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import app.lumen.launcher.ui.components.BusyBars
import app.lumen.launcher.ui.components.LayoutAnchor
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.windows.WindowOrigin

private const val COLUMNS = 4
private val TileGap = 10.dp

/**
 * Anordnen per Gedrückthalten und Ziehen, auch von einem Bereich in den anderen.
 *
 * Die Geste gehört der ganzen Platte, nicht der Kachel: Wechselt eine Kachel den Bereich, wird
 * sie dort neu aufgebaut, und eine eigene Geste würde dabei abreißen.
 */
@Stable
class TileEditor {
    var editing by mutableStateOf(false)
    var dragged by mutableStateOf<ControlTile?>(null)
        private set

    /** Fingerposition im Fenster. */
    var pointer by mutableStateOf(Offset.Zero)
        private set

    /** Zählt beim automatischen Scrollen hoch: Dann bewegt sich das Raster unter dem ruhenden Finger. */
    var scrolled by mutableIntStateOf(0)
    var grab = Offset.Zero
        private set

    internal class Grid(val coordinates: LayoutCoordinates, val cell: Float, val gap: Float, val tiles: List<ControlTile>)

    internal val grids = HashMap<TileArea, Grid>()
    internal var panel: LayoutCoordinates? = null
    internal var onMove: (ControlTile, TileArea, Int) -> Unit = { _, _, _ -> }
    internal var onStart: () -> Unit = {}

    private fun hit(at: Offset): Triple<TileArea, Grid, Int>? {
        for ((area, grid) in grids) {
            if (!grid.coordinates.isAttached) continue
            val local = at - grid.coordinates.positionInRoot()
            if (local.y < -grid.gap || local.y > grid.coordinates.size.height + grid.gap) continue
            val step = grid.cell + grid.gap
            val column = (local.x / step).toInt().coerceIn(0, COLUMNS - 1)
            val row = (local.y / step).toInt().coerceAtLeast(0)
            return Triple(area, grid, row * COLUMNS + column)
        }
        return null
    }

    internal fun start(local: Offset): Boolean {
        val at = panel?.takeIf { it.isAttached }?.localToRoot(local) ?: return false
        val (_, grid, index) = hit(at) ?: return false
        val tile = grid.tiles.getOrNull(index) ?: return false
        val step = grid.cell + grid.gap
        val inGrid = at - grid.coordinates.positionInRoot()
        grab = Offset(inGrid.x - (index % COLUMNS) * step, inGrid.y - (index / COLUMNS) * step)
        if (grab.x !in 0f..grid.cell || grab.y !in 0f..grid.cell) return false // Lücke zwischen zwei Kacheln
        pointer = at
        dragged = tile
        editing = true
        onStart()
        return true
    }

    internal fun drag(local: Offset) {
        pointer = panel?.takeIf { it.isAttached }?.localToRoot(local) ?: return
        place()
    }

    /** Kachel dorthin legen, wo der Finger gerade ist. */
    internal fun place() {
        val tile = dragged ?: return
        val (area, grid, index) = hit(pointer) ?: return
        val current = grid.tiles.indexOf(tile)
        val target = index.coerceIn(0, if (current >= 0) grid.tiles.size - 1 else grid.tiles.size)
        if (current != target) onMove(tile, area, target)
    }

    internal fun end() {
        dragged = null
    }
}

/**
 * Läuft im Initial-Durchgang, also vor den Kacheln und dem Scrollen: Ab dem langen Druck gehört
 * der Finger dem Verschieben, und beim Loslassen löst die Kachel darunter nicht noch aus.
 */
fun Modifier.tileDrag(editor: TileEditor, enabled: Boolean): Modifier = if (!enabled) this else this
    .onPlaced { editor.panel = it }
    .pointerInput(editor) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val hold = if (editor.editing) 180L else viewConfiguration.longPressTimeoutMillis
            val aborted = withTimeoutOrNull(hold) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    val moved = change == null || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    if (moved || change?.pressed != true || event.changes.size > 1) break
                }
                true
            }
            if (aborted != null || !editor.start(down.position)) return@awaitEachGesture
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.firstOrNull { it.id == down.id }?.let { editor.drag(it.position) }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.id == down.id && it.pressed })
            } finally {
                editor.end()
            }
        }
    }

/** Scrollt die Platte mit, solange eine Kachel am oberen oder unteren Rand gehalten wird. */
@Composable
fun TileAutoScroll(editor: TileEditor, scroll: ScrollState, edgePx: Float) {
    val active = editor.dragged != null
    LaunchedEffect(active) {
        while (active) {
            withFrameNanos { }
            val panel = editor.panel?.takeIf { it.isAttached } ?: continue
            val y = editor.pointer.y - panel.positionInRoot().y
            val force = when {
                y < edgePx -> -(1f - y / edgePx)
                y > panel.size.height - edgePx -> 1f - (panel.size.height - y) / edgePx
                else -> 0f
            }.coerceIn(-1f, 1f)
            if (force != 0f && scroll.dispatchRawDelta(force * edgePx * 0.14f) != 0f) {
                editor.scrolled++
                editor.place()
            }
        }
    }
}

@Composable
fun TileGrid(
    area: TileArea,
    tiles: List<ControlTile>,
    editor: TileEditor,
    ink: Color,
    tile: @Composable (ControlTile) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = (maxWidth - TileGap * (COLUMNS - 1)) / COLUMNS
        val rows = ((tiles.size + COLUMNS - 1) / COLUMNS).coerceAtLeast(if (editor.editing) 1 else 0)
        val height by animateDpAsState(
            if (rows == 0) 0.dp else cell * rows + TileGap * (rows - 1),
            spring(dampingRatio = 0.9f, stiffness = 500f), label = "grid",
        )
        val density = LocalDensity.current
        val cellPx = with(density) { cell.toPx() }
        val gapPx = with(density) { TileGap.toPx() }
        val origin = remember { arrayOfNulls<LayoutCoordinates>(1) }
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .onGloballyPositioned { origin[0] = it }
                .onGloballyPositioned { editor.grids[area] = TileEditor.Grid(it, cellPx, gapPx, tiles) }
        ) {
            if (tiles.isEmpty() && editor.editing) {
                BasicText("Hierher ziehen", style = SlabType.Small.copy(color = ink.copy(alpha = 0.6f)), modifier = Modifier.padding(6.dp))
            }
            tiles.forEachIndexed { index, item ->
                key(item) {
                    val dragging = editor.dragged == item
                    val step = cellPx + gapPx
                    val slot = Offset((index % COLUMNS) * step, (index / COLUMNS) * step).round()
                    val position = remember { Animatable(slot, IntOffset.VectorConverter) }
                    val last = remember { arrayOf(slot) }
                    LaunchedEffect(slot, dragging) {
                        if (dragging) return@LaunchedEffect
                        // Nach dem Loslassen gleitet die Kachel von dort, wo der Finger war, an ihren Platz.
                        if (last[0] != position.value) position.snapTo(last[0])
                        position.animateTo(slot, spring(dampingRatio = 0.78f, stiffness = 520f)) { last[0] = value }
                    }
                    val lift by animateFloatAsState(if (dragging) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "lift")
                    Box(
                        Modifier
                            .zIndex(if (dragging) 1f else 0f)
                            .offset {
                                val grid = origin[0]
                                if (dragging && grid != null && grid.isAttached) {
                                    editor.scrolled // beim automatischen Scrollen neu berechnen
                                    (editor.pointer - editor.grab - grid.positionInRoot()).round().also { last[0] = it }
                                } else {
                                    position.value
                                }
                            }
                            .graphicsLayer {
                                val s = 1f + 0.1f * lift - if (editor.editing && !dragging) 0.06f else 0f
                                scaleX = s
                                scaleY = s
                                rotationZ = lift * 4f
                            }
                            .size(cell)
                    ) { tile(item) }
                }
            }
        }
    }
}

/** Aktiv = Tinte gefüllt, inaktiv = Umriss. Beim Anordnen zeigt die Ecke, was ein Tipp macht. */
@Composable
fun ControlTileView(
    tile: ControlTile,
    active: Boolean,
    busy: Boolean,
    editing: Boolean,
    hidden: Boolean,
    ink: Color,
    onClick: (WindowOrigin?) -> Unit,
    onDetails: ((WindowOrigin?) -> Unit)?,
    longPressDetails: Boolean,
) {
    val anchor = remember { LayoutAnchor() }
    val shape = RoundedCornerShape(18.dp)
    val on = active && !editing
    val fill by animateColorAsState(if (on) ink else Color.Transparent, spring(stiffness = 900f), label = "tile")
    val content = if (on) LocalAccent.current.bottom else ink
    fun origin() = anchor.bounds()?.takeUnless { it.isEmpty }?.let { WindowOrigin(it, if (on) SlabColors.Black else SlabColors.Cream) }
    Column(
        Modifier
            .fillMaxSize()
            .onPlaced { anchor.coordinates = it }
            .graphicsLayer { alpha = if (hidden) 0.55f else 1f }
            .pressable(
                onClick = { onClick(origin()) },
                onLongClick = onDetails?.takeIf { longPressDetails }?.let { open -> { open(origin()) } },
            )
            .clip(shape)
            .background(fill)
            .border(1.6.dp, ink, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth()) {
            SlabIcon(tile.icon, content, size = 22.dp)
            Spacer(Modifier.weight(1f))
            when {
                editing -> SlabIcon(if (hidden) Icons.Rounded.Add else Icons.Rounded.Close, ink, size = 18.dp)
                busy -> BusyBars(content)
                onDetails != null -> SlabIcon(
                    Icons.Rounded.ChevronRight, content,
                    Modifier.pressable(onClick = { onDetails(origin()) }, pressedScale = 0.8f),
                    size = 26.dp,
                )
            }
        }
        BasicText(tile.label, style = SlabType.SmallBold.copy(color = content), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
