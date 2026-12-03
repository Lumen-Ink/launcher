package app.lumen.launcher

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import app.lumen.launcher.data.Feature
import app.lumen.launcher.localsend.LocalSend
import app.lumen.launcher.localsend.LsServer
import app.lumen.launcher.localsend.Receive
import app.lumen.launcher.localsend.SendItem
import app.lumen.launcher.ui.LumenMotion
import app.lumen.launcher.ui.setLumenContent
import app.lumen.launcher.ui.theme.AccentSets
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.windows.ApkInstallPrompt
import app.lumen.launcher.ui.windows.LocalSendState
import app.lumen.launcher.ui.windows.LocalSendWindow
import app.lumen.launcher.ui.windows.Transfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Ziel im Android-Teilen-Menü ("LocalSend · Lumen"): Dateien, Fotos, Links oder Text aus jeder App
 * landen vorausgewählt im LocalSend-Fenster – Gerät antippen, fertig.
 * Läuft als eigenes kleines Fenster über der teilenden App, der Home-Bildschirm bleibt unberührt.
 */
class ShareActivity : ComponentActivity() {

    private val state = LocalSendState()

    /** Ohne diese Activity verfällt der Zugriff auf die geteilten Dateien – also sauber abbrechen. */
    override fun onDestroy() {
        state.handle?.cancel()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val app = application as LumenApp
        val accent = AccentSets.byId(app.settings.accent.value)
        val shared = intent // Berechtigungen für die geteilten Uris gelten für diese Activity

        LumenMotion.update(this, Feature.OWN_MOTION in app.settings.features.value)
        setLumenContent {
            ApkInstallPrompt()

            // Geteilte Inhalte einlesen (Name/Größe abfragen → Hintergrund-Thread)
            LaunchedEffect(Unit) {
                state.items = withContext(Dispatchers.IO) { readShared(shared) }
            }
            // Nach erfolgreichem Senden kurz "Gesendet" zeigen, dann zurück zur teilenden App.
            LaunchedEffect(state.transfer) {
                val t = state.transfer
                if (t is Transfer.Finished && t.ok) {
                    delay(1_400)
                    // Kommt gerade etwas an, bleibt das Fenster offen.
                    if (LsServer.state.value == Receive.Idle) finish()
                }
            }

            CompositionLocalProvider(LocalAccent provides accent) {
                Box(Modifier.fillMaxSize().background(SlabColors.Night)) {
                    LocalSendWindow(
                        state = state,
                        onClose = { finish() },
                    )
                }
            }
        }
    }

    private fun readShared(intent: Intent): List<SendItem> {
        val uris = buildList<Uri> {
            when (intent.action) {
                Intent.ACTION_SEND ->
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { add(it) }
                Intent.ACTION_SEND_MULTIPLE ->
                    IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { addAll(it) }
            }
            // Manche Apps liefern die Dateien nur über ClipData
            if (isEmpty()) {
                intent.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { add(it) }
                }
            }
        }
        val files = uris.mapNotNull { runCatching { LocalSend.describe(this, it) }.getOrNull() } // null = nicht lesbar
        if (files.isNotEmpty()) return files

        // Kein Anhang → geteilter Text oder Link (z. B. aus dem Browser)
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
        val combined = listOfNotNull(subject?.takeIf { it.isNotEmpty() && text?.contains(it) != true }, text)
            .joinToString("\n")
        return if (combined.isNotBlank()) listOf(LocalSend.text(combined)) else emptyList()
    }
}
