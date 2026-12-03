package app.lumen.launcher.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.launcher.R
import app.lumen.launcher.ui.theme.SlabType

/** Öffnet Androids "Bildschirmschoner", dort wählt der Nutzer Lumens Ruhebildschirm einmal aus. */
@Composable
internal fun DreamSettingsLink(ink: Color, soft: Color) {
    val context = LocalContext.current
    LinkRow(stringResource(R.string.dream_title), null, ink) {
        runCatching { context.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    BasicText(
        stringResource(R.string.dream_hint),
        style = SlabType.Small.copy(color = soft),
        modifier = Modifier.padding(bottom = 10.dp, start = 4.dp),
    )
}
