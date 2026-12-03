package app.lumen.launcher.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lumen.launcher.R
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.data.Slab
import app.lumen.launcher.ui.components.AppGlyph
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.theme.slabColor
import app.lumen.launcher.ui.theme.slabTitle

/** Kontextkarte nach Long-Press: Creme-Platte mit Tintenrand, federt von unten herein. */
@Composable
fun AppMenu(
    target: AppEntry?,
    currentSlab: (AppEntry) -> Slab,
    onDismiss: () -> Unit,
    onMove: (AppEntry, Slab) -> Unit,
    onInfo: (AppEntry) -> Unit,
    onUninstall: (AppEntry) -> Unit,
    canProtect: Boolean,
    isLocked: (AppEntry) -> Boolean,
    onLock: (AppEntry) -> Unit,
    onHide: (AppEntry) -> Unit,
) {
    val last = remember { arrayOfNulls<AppEntry>(1) }
    if (target != null) last[0] = target
    val app = target ?: last[0] ?: return

    val p by animateFloatAsState(
        targetValue = if (target != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "menu",
    )
    if (target == null && p <= 0.01f) return

    val ink = SlabColors.Black
    val shape = RoundedCornerShape(28.dp)
    val selected = currentSlab(app)

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = p.coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.5f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(14.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val s = 0.9f + 0.1f * p
                    scaleX = s; scaleY = s
                    translationY = (1f - p) * 56.dp.toPx()
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .clip(shape)
                .background(SlabColors.Cream)
                .border(2.dp, ink, shape)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppGlyph(app, 30.dp, ink)
                Spacer(Modifier.width(14.dp))
                BasicText(app.label, style = SlabType.Title.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(20.dp))
            BasicText(stringResource(R.string.move_to).uppercase(), style = SlabType.Label.copy(color = ink))
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Slab.entries.forEach { slab ->
                    val isSelected = slab == selected
                    Column(
                        Modifier.weight(1f).pressable(onClick = { onMove(app, slab) }, pressedScale = 0.92f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(slabColor(slab))
                                .border(if (isSelected) 2.5.dp else 1.dp, ink.copy(alpha = if (isSelected) 1f else 0.3f), RoundedCornerShape(12.dp))
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(slabTitle(slab), style = SlabType.SmallBold.copy(color = ink), maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.2f)))
            if (canProtect) {
                MenuAction(if (isLocked(app)) "Sperre entfernen" else "Sperren", ink) { onLock(app) }
                MenuAction("Verstecken", ink) { onHide(app) }
            }
            MenuAction(stringResource(R.string.app_info), ink) { onInfo(app) }
            MenuAction(stringResource(R.string.uninstall), SlabColors.Orange) { onUninstall(app) }
        }
    }
}

@Composable
private fun MenuAction(text: String, color: Color, onClick: () -> Unit) {
    BasicText(
        text,
        style = SlabType.Body.copy(color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
        modifier = Modifier
            .fillMaxWidth()
            .pressable(onClick = onClick, pressedScale = 0.98f)
            .padding(vertical = 14.dp),
    )
}
