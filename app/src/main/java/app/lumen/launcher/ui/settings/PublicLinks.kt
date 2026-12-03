package app.lumen.launcher.ui.settings

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.lumen.launcher.R
import app.lumen.launcher.system.DebugLog
import app.lumen.launcher.ui.LicensesActivity

@Composable
internal fun LicensesLink(ink: Color) {
    val context = LocalContext.current
    LinkRow(stringResource(R.string.licenses), null, ink) {
        context.startActivity(Intent(context, LicensesActivity::class.java))
    }
}

@Composable
internal fun DebugLogLink(ink: Color) {
    val context = LocalContext.current
    LinkRow(stringResource(R.string.share_debug_log), null, ink) { DebugLog.share(context) }
}
