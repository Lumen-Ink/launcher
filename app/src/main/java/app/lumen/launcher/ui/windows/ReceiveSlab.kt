package app.lumen.launcher.ui.windows

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.lumen.launcher.localsend.LsServer
import app.lumen.launcher.localsend.Receive
import app.lumen.launcher.localsend.ReceivedFile
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first

/**
 * Öffnet für jede empfangene APK das Installationsfenster von Android – dort entscheidet der Nutzer.
 * Mehrere nacheinander: das nächste erst, wenn der Nutzer zu Lumen zurückkommt. Ist Lumen beim
 * Empfang nicht sichtbar, erscheint das Fenster bei der Rückkehr.
 */
@Composable
fun ApkInstallPrompt() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val apk = LsServer.apks.first { it.isNotEmpty() }.first()
            LsServer.installShown(apk)
            openReceived(context, apk)
            awaitCancellation()
        }
    }
}

/** Öffnet eine empfangene Datei; bei APKs ist das das Installationsfenster. */
private fun openReceived(context: Context, file: ReceivedFile) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(file.uri, file.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, "Keine App zum Öffnen gefunden", Toast.LENGTH_SHORT).show() }
}

/** Inhalt der unteren Platte beim Empfangen: Anfrage → Fortschritt → Ergebnis. */
@Composable
internal fun ReceiveContent(receive: Receive) {
    val context = LocalContext.current
    val ink = SlabColors.Black
        when (receive) {
            is Receive.Request -> {
                WindowLabel("${receive.alias} möchte senden", ink)
                Spacer(Modifier.height(4.dp))
                val count = receive.names.size
                BasicText(
                    (if (count == 1) "1 Datei" else "$count Dateien") + " · " + formatBytes(receive.bytes),
                    style = SlabType.Title.copy(color = ink),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    receive.names.take(3).joinToString("\n") + if (count > 3) "\n+ ${count - 3} weitere" else "",
                    style = SlabType.Small.copy(color = ink.copy(alpha = 0.75f)),
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SlabButton("Annehmen", ink, filled = true) { LsServer.answer(receive.id, true) }
                    SlabButton("Ablehnen", ink) { LsServer.answer(receive.id, false) }
                }
            }
            is Receive.Receiving -> {
                WindowLabel("Empfange ${(receive.done + 1).coerceAtMost(receive.files)}/${receive.files} von ${receive.alias}", ink)
                TransferProgress(receive.fraction, ink)
                SlabButton("Abbrechen", ink) { LsServer.cancel(context) }
            }
            is Receive.Done -> {
                WindowLabel("Empfangen von ${receive.alias}", ink)
                Spacer(Modifier.height(4.dp))
                BasicText("Gespeichert in Download/Lumen", style = SlabType.Title.copy(color = ink))
                if (receive.failed > 0) {
                    BasicText("${receive.failed} nicht empfangen", style = SlabType.SmallBold.copy(color = ink))
                }
                Spacer(Modifier.height(10.dp))
                Column(
                    Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    receive.files.forEach { file ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(
                                file.name,
                                style = SlabType.Body.copy(color = ink),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(10.dp))
                            SlabButton(if (file.isApk) "Installieren" else "Öffnen", ink) { openReceived(context, file) }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                SlabButton("OK", ink, filled = true) { LsServer.dismiss() }
            }
            is Receive.Message -> {
                WindowLabel("Nachricht von ${receive.alias}", ink)
                Spacer(Modifier.height(6.dp))
                BasicText(
                    receive.text,
                    style = SlabType.Body.copy(color = ink, lineHeight = 20.sp),
                    modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SlabButton("Kopieren", ink, filled = true) {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("LocalSend", receive.text))
                        LsServer.dismiss()
                    }
                    val link = receive.text.trim()
                    if ((link.startsWith("https://") || link.startsWith("http://")) && link.none(Char::isWhitespace)) {
                        SlabButton("Link öffnen", ink) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    }
                    SlabButton("OK", ink) { LsServer.dismiss() }
                }
            }
            is Receive.Failed -> {
                WindowLabel("Nicht empfangen", ink)
                Spacer(Modifier.height(4.dp))
                BasicText(receive.text, style = SlabType.Title.copy(color = ink))
                Spacer(Modifier.height(12.dp))
                SlabButton("OK", ink) { LsServer.dismiss() }
            }
            Receive.Idle -> Unit
        }
}
