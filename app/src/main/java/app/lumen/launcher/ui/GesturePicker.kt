package app.lumen.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.data.Feature
import app.lumen.launcher.data.Gesture
import app.lumen.launcher.data.GestureAction
import app.lumen.launcher.data.GestureTarget
import app.lumen.launcher.ui.components.AppGlyph
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.windows.WindowLabel
import app.lumen.launcher.ui.windows.rememberLast

/** Auswahl, was eine Geste auf der Uhr macht: eine Lumen-Aktion oder eine App. */
@Composable
fun GesturePicker(
    gesture: Gesture?,
    current: GestureTarget?,
    apps: List<AppEntry>,
    enabled: (Feature) -> Boolean,
    onPick: (Gesture, GestureTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val shown = rememberLast(gesture)
    BackHandler(enabled = gesture != null) { onDismiss() }
    AnimatedVisibility(gesture != null, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).pointerInput(Unit) { detectTapGestures { onDismiss() } },
            contentAlignment = Alignment.BottomCenter,
        ) {
            val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(
                Modifier
                    .animateEnterExit(
                        enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) { it },
                        exit = slideOutVertically { it },
                    )
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .clip(shape)
                    .background(SlabColors.Cream)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(horizontal = 18.dp)
            ) {
                BasicText(
                    shown?.label.orEmpty(),
                    style = SlabType.Title.copy(color = SlabColors.Black, fontSize = 22.sp),
                    modifier = Modifier.padding(top = 20.dp, bottom = 10.dp),
                )
                LazyColumn(Modifier.navigationBarsPadding()) {
                    items(GestureAction.entries.filter { it.feature == null || enabled(it.feature) }, key = { it.name }) { action ->
                        PickRow(action.label, current?.appKey == null && current?.action == action, null) {
                            if (gesture != null) onPick(gesture, GestureTarget(action))
                        }
                    }
                    item(key = "#apps") { WindowLabel("App öffnen", SlabColors.Black, Modifier.padding(top = 18.dp, bottom = 6.dp)) }
                    items(apps, key = { it.key }) { app ->
                        PickRow(app.label, current?.appKey == app.key, app) {
                            if (gesture != null) onPick(gesture, GestureTarget(GestureAction.NONE, app.key))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickRow(label: String, selected: Boolean, app: AppEntry?, onClick: () -> Unit) {
    val ink = SlabColors.Black
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick, pressedScale = 0.98f).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (app != null) {
            AppGlyph(app, 22.dp, ink)
            Spacer(Modifier.width(12.dp))
        }
        BasicText(
            label,
            style = SlabType.Body.copy(color = ink, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) SlabIcon(Icons.Rounded.Check, ink)
    }
}
