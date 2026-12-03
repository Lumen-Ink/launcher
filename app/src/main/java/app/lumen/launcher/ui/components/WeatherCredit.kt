package app.lumen.launcher.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import app.lumen.launcher.ui.theme.SlabType

/** Namensnennung neben angezeigten Wetterdaten (CC BY 4.0 verlangt Nennung mit Link). */
@Composable
fun WeatherCredit(ink: Color, modifier: Modifier = Modifier, text: String = "Open-Meteo.com") {
    val context = LocalContext.current
    BasicText(
        text,
        modifier.clickable {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))) }
        },
        style = SlabType.Small.copy(color = ink.copy(alpha = 0.7f), fontSize = 9.sp, lineHeight = 11.sp, textDecoration = TextDecoration.Underline),
    )
}
