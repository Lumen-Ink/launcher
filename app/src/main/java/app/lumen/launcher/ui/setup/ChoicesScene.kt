package app.lumen.launcher.ui.setup

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.data.Feature
import app.lumen.launcher.shizuku.PowerKey
import app.lumen.launcher.system.Banners
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.components.BusyBars
import app.lumen.launcher.ui.components.busy
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.running
import app.lumen.launcher.ui.components.status
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType

private class Choice(val feature: Feature, val title: String, val text: String, val demo: Effect? = null)

private val Choices = listOf(
    Choice(Feature.POWER_KEY, "Sperr-Animation", ""), // Text und Schalter zeigen, was wirklich läuft
    Choice(Feature.OWN_MOTION, "Lumen-Animationen", "Auch wenn sie in Android aus sind"),
    Choice(Feature.ARRIVAL, "Beim Zurückkommen", "Die Flächen gleiten an ihren Platz"),
    Choice(Feature.GLOW, "Leuchtrand", "Bei neuen Mitteilungen", Effect.GLOW),
    Choice(Feature.HIDE_BANNER, "Banner ausblenden", "Nur in Lumen. Braucht Mitteilungen und einmal Shizuku"),
    Choice(Feature.CHARGE, "Lade-Animation", "Beim Anstecken des Kabels", Effect.CHARGE),
)

/** Echte Schalter, sie gelten sofort. Beim Einschalten sieht man gleich, was man bekommt. */
@Composable
internal fun ChoicesScene(
    features: Set<Feature>,
    notesReady: Boolean,
    onFeature: (Feature, Boolean) -> Unit,
    onPlay: (Effect) -> Unit,
    ink: Color,
) {
    val key by PowerKey.state.collectAsStateWithLifecycle()
    val bannerAccess by Banners.access.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Choices.forEachIndexed { i, choice ->
            val isKey = choice.feature == Feature.POWER_KEY
            val on = when (choice.feature) {
                Feature.POWER_KEY -> key.running
                Feature.HIDE_BANNER -> choice.feature in features && bannerAccess && notesReady
                else -> choice.feature in features
            }
            ChoiceRow(
                choice.title, if (isKey) key.status() else choice.text, on, isKey && key.busy, ink,
                Modifier.rise(rememberEntrance(80 + i * 65), 44.dp),
            ) {
                onFeature(choice.feature, !on)
                if (!on) choice.demo?.let(onPlay)
            }
        }
    }
}

@Composable
private fun ChoiceRow(title: String, text: String, on: Boolean, busy: Boolean, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val view = LocalView.current
    val fill by animateColorAsState(if (on) SlabColors.Black else Color.Transparent, spring(stiffness = 320f), label = "choice")
    val content by animateColorAsState(if (on) SlabColors.Cream else ink, spring(stiffness = 320f), label = "choice-ink")
    val track by animateColorAsState(if (on) accent.bottom else Color.Transparent, spring(stiffness = 500f), label = "choice-track")
    val knob by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "choice-knob")
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .fillMaxWidth()
            .pressable(onClick = { Haptics.tick(view); onClick() }, pressedScale = 0.96f)
            .semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off }
            .clip(shape)
            .background(fill)
            .border(1.8.dp, ink, shape)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(title, style = SlabType.Title.copy(color = content, fontSize = 17.sp))
            BasicText(text, style = SlabType.Small.copy(color = content.copy(alpha = 0.75f)))
        }
        Spacer(Modifier.width(12.dp))
        if (busy) {
            BusyBars(content)
            Spacer(Modifier.width(10.dp))
        }
        Box(Modifier.size(50.dp, 30.dp).clip(CircleShape).background(track).border(1.6.dp, content, CircleShape).padding(6.dp)) {
            Box(
                Modifier
                    .size(18.dp)
                    .graphicsLayer { translationX = knob * 20.dp.toPx() }
                    .clip(CircleShape)
                    .background(if (on) SlabColors.Black else ink)
            )
        }
    }
}
