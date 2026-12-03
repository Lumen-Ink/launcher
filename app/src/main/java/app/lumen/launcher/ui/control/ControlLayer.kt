package app.lumen.launcher.ui.control

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import app.lumen.launcher.ui.SheetState

/**
 * Die Steuerung als Ebene: abgedunkelter Grund (Tippen schließt, Ziehen dehnt bzw. schiebt zu) und
 * die Platte, die von oben hereinfällt. [panel] bekommt den Modifier, der sie bewegt.
 *
 * Eine Aufrufstelle für alle Lagen: Ob sie unter oder über Fenstern und Einstellungen liegt,
 * entscheidet der Aufrufer per zIndex im [modifier]. So bleibt ihr Zustand beim Umschalten erhalten.
 */
@Composable
fun ControlLayer(
    sheet: SheetState,
    pull: ControlPull,
    modifier: Modifier = Modifier,
    panel: @Composable (Modifier) -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        val visible by remember(sheet) { derivedStateOf { sheet.progress > 0.001f } }
        if (visible) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = sheet.progress.coerceIn(0f, 1f) }
                    .background(Color.Black.copy(alpha = 0.82f))
                    .pointerInput(sheet) { detectTapGestures { sheet.close() } }
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { pull.drag(it) },
                        onDragStopped = { pull.stop(it) },
                    )
            )
        }
        // Unten bleibt ein Streifen frei: zum Wegtippen, und man sieht, dass es nur eine Platte ist.
        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 36.dp)) {
            panel(
                Modifier
                    .onSizeChanged { sheet.travelPx = it.height.toFloat().coerceAtLeast(1f) }
                    .graphicsLayer {
                        translationY = -(1f - sheet.progress.coerceAtMost(1f)) * (size.height + 60.dp.toPx())
                    }
                    .nestedScroll(pull.connection)
            )
        }
    }
}
