package app.lumen.launcher.ui.windows

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.lumen.launcher.localsend.LocalSend
import app.lumen.launcher.localsend.LocalSendDevice
import app.lumen.launcher.localsend.LsServer
import app.lumen.launcher.localsend.Receive
import app.lumen.launcher.localsend.SendHandle
import app.lumen.launcher.localsend.SendItem
import app.lumen.launcher.localsend.SendResult
import app.lumen.launcher.ui.components.LoadingMessage
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Zustand des Sendevorgangs, unten als Platte angezeigt. */
sealed interface Transfer {
    data object Idle : Transfer
    class Waiting(val device: LocalSendDevice) : Transfer
    class Sending(val device: LocalSendDevice, val fraction: Float, val file: Int, val files: Int) : Transfer
    class NeedsPin(val device: LocalSendDevice) : Transfer
    class Finished(val text: String, val ok: Boolean) : Transfer
}

/** Bleibt erhalten, solange der Launcher läuft (Auswahl geht beim Schließen nicht verloren). */
@Stable
class LocalSendState {
    var items by mutableStateOf<List<SendItem>>(emptyList())
    var devices by mutableStateOf<Map<String, LocalSendDevice>>(emptyMap())
    var scanRound by mutableIntStateOf(0)
    var textDraft by mutableStateOf<String?>(null)
    var transfer by mutableStateOf<Transfer>(Transfer.Idle)
    var pin by mutableStateOf("")
    var handle: SendHandle? = null
    var job: Job? = null

    /** Unabhängig vom Fenster: Schließen unterbricht das Senden nicht und lässt die Anzeige nicht hängen. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
}

@Composable
fun LocalSendWindow(state: LocalSendState, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lan by remember(context) { LocalSend.lanNetworks(context.applicationContext) }.collectAsStateWithLifecycle(null)
    val receive by LsServer.state.collectAsStateWithLifecycle()
    // Das WLAN wird erst kurz nach dem Öffnen gemeldet – den Hinweis nicht im ersten Moment aufblitzen lassen.
    var noWifi by remember { mutableStateOf(false) }
    LaunchedEffect(lan == null) {
        if (lan == null) delay(700)
        noWifi = lan == null
    }
    val scope = rememberCoroutineScope()
    val color = LocalAccent.current.slabs?.make ?: SlabColors.Lime
    val ink = SlabColors.Cream

    val addFiles: (List<Uri>) -> Unit = { uris ->
        scope.launch {
            val added = withContext(Dispatchers.IO) { uris.mapNotNull { LocalSend.describe(context, it) } }
            state.items = state.items + added
            if (added.size < uris.size) {
                Toast.makeText(context, "${uris.size - added.size} nicht lesbar", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { addFiles(it) }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { addFiles(it) }

    // Empfangen und suchen, solange das Fenster wirklich sichtbar ist (neue Suche bei "Aktualisieren").
    LaunchedEffect(lan) {
        val net = lan ?: return@LaunchedEffect
        state.devices = emptyMap() // anderes Netz, andere Geräte
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // NonCancellable: Zu jedem acquire() gehört genau ein release().
            withContext(NonCancellable + Dispatchers.IO) { LsServer.acquire(context, net) }
            try {
                snapshotFlow { state.scanRound }.collectLatest {
                    LocalSend.discover(context, net).collect { d -> state.devices = state.devices + (d.ip to d) }
                }
            } finally {
                LsServer.release()
            }
        }
    }

    // Geht der Bildschirm aus, hält Android die Übertragung sonst womöglich an.
    val busy = receive is Receive.Request || receive is Receive.Receiving ||
        state.transfer is Transfer.Waiting || state.transfer is Transfer.Sending
    DisposableEffect(view, busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }

    fun send(device: LocalSendDevice, pin: String? = null) {
        if (state.items.isEmpty()) {
            Toast.makeText(context, "Erst Dateien, Fotos oder Text auswählen", Toast.LENGTH_SHORT).show()
            return
        }
        if (state.job?.isActive == true) return
        val items = state.items
        val handle = SendHandle()
        state.handle = handle
        state.transfer = Transfer.Waiting(device)
        state.job = state.scope.launch {
            val result = LocalSend.send(
                context = context,
                lan = lan,
                device = device,
                items = items,
                pin = pin,
                handle = handle,
                onProgress = { sent, total, index, files ->
                    state.transfer = Transfer.Sending(device, sent.toFloat() / total, index + 1, files)
                },
            )
            state.transfer = when (result) {
                SendResult.Done -> {
                    state.items = state.items - items.toSet() // inzwischen Hinzugefügtes behalten
                    Transfer.Finished("An ${device.alias} gesendet", ok = true)
                }
                SendResult.PinRequired -> Transfer.NeedsPin(device)
                SendResult.Rejected -> Transfer.Finished("${device.alias} hat abgelehnt", ok = false)
                SendResult.Busy -> Transfer.Finished("${device.alias} empfängt gerade etwas anderes", ok = false)
                SendResult.Cancelled -> Transfer.Finished("Abgebrochen", ok = false)
                is SendResult.Failed -> Transfer.Finished(result.message, ok = false)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // ---------- Kopf ----------
        Column(
            Modifier
                .fillMaxWidth()
                .background(color)
                .topBarPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp, bottom = 18.dp)
        ) {
            BackButton(SlabColors.Black, onClose)
            Spacer(Modifier.height(18.dp))
            BasicText("LocalSend", style = SlabType.Headline.copy(color = SlabColors.Black))
            BasicText("Dateien im WLAN teilen · ohne Cloud", style = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.7f)))
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickChip(Icons.Rounded.Description, "Dateien", Modifier.weight(1f)) { pickFiles.launch(arrayOf("*/*")) }
                PickChip(Icons.Rounded.Image, "Fotos", Modifier.weight(1f)) {
                    pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }
                PickChip(Icons.AutoMirrored.Rounded.Notes, "Text", Modifier.weight(1f)) { state.textDraft = state.textDraft ?: "" }
            }
        }

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // ---------- Text verfassen ----------
            state.textDraft?.let { draft ->
                item(key = "text") {
                    Box(Modifier.animateItem()) { TextComposer(
                        value = draft,
                        onChange = { state.textDraft = it },
                        onAdd = {
                            if (draft.isNotBlank()) state.items = state.items + LocalSend.text(draft)
                            state.textDraft = null
                        },
                        ink = ink,
                        accent = color,
                    ) }
                }
            }

            // ---------- Auswahl ----------
            item(key = "selLabel") {
                WindowLabel(
                    if (state.items.isEmpty()) "Auswahl" else "Auswahl · ${state.items.size} · ${formatBytes(state.items.sumOf { it.size.coerceAtLeast(0) })}",
                    ink,
                )
            }
            if (state.items.isEmpty()) {
                item(key = "selEmpty") {
                    BasicText(
                        "Oben auswählen, dann ein Gerät antippen.",
                        modifier = Modifier.animateItem(),
                        style = SlabType.Small.copy(color = ink.copy(alpha = 0.55f)),
                    )
                }
            }
            items(state.items, key = { "i" + it.id }) { item ->
                Box(Modifier.animateItem()) { SelectedRow(item, ink) { state.items = state.items - item } }
            }

            // ---------- Geräte ----------
            item(key = "devLabel") {
                Row(Modifier.animateItem().fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    WindowLabel("Geräte in der Nähe", ink, Modifier.weight(1f))
                    CircleButton(Icons.Rounded.Refresh, {
                        state.devices = emptyMap()
                        state.scanRound++
                    }, ink, size = 36.dp)
                }
            }
            if (noWifi) {
                item(key = "noWifi") { Box(Modifier.animateItem()) { CenterMessage("Mit einem WLAN verbinden – LocalSend funktioniert im lokalen Netz.", ink) } }
            } else if (state.devices.isEmpty()) {
                item(key = "searching") {
                    Box(Modifier.animateItem()) { LoadingMessage("Suche … Auf dem anderen Gerät LocalSend öffnen (gleiches WLAN).", ink) }
                }
            }
            items(state.devices.values.sortedBy { it.alias.lowercase() }, key = { "d" + it.ip }) { device ->
                Box(Modifier.animateItem()) { DeviceRow(device, ink, color) { send(device) } }
            }

            // ---------- Empfangen ----------
            item(key = "receive") {
                Box(Modifier.animateItem().padding(top = 10.dp)) { ReceiveRow(ink, ready = !noWifi) }
            }
        }

        // ---------- Übertragungs-Platte: eine Anfrage zum Empfangen geht vor ----------
        val transfer = state.transfer
        AnimatedSlab(
            panel = if (receive != Receive.Idle) receive else transfer.takeIf { it != Transfer.Idle },
            color = color,
        ) { panel ->
            when (panel) {
                is Receive -> ReceiveContent(panel)
                is Transfer -> TransferContent(
                    transfer = panel,
                    pin = state.pin,
                    onPinChange = { state.pin = it.filter(Char::isLetterOrDigit).take(12) },
                    onPinSubmit = { d -> send(d, state.pin); state.pin = "" },
                    onCancel = { state.handle?.cancel() }, // das Ergebnis "Abgebrochen" meldet send() selbst
                    onDismiss = { state.transfer = Transfer.Idle },
                )
            }
        }
    }
}

@Composable
private fun PickChip(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .pressable(onClick = onClick, pressedScale = 0.94f)
            .clip(shape)
            .border(1.6.dp, SlabColors.Black, shape)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SlabIcon(icon, SlabColors.Black)
        BasicText(label, style = SlabType.SmallBold.copy(color = SlabColors.Black))
    }
}

@Composable
private fun TextComposer(value: String, onChange: (String) -> Unit, onAdd: () -> Unit, ink: Color, accent: Color) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).border(1.5.dp, ink.copy(alpha = 0.4f), shape).padding(14.dp)) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = SlabType.Body.copy(color = ink),
            cursorBrush = SolidColor(accent),
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) BasicText("Text oder Link …", style = SlabType.Body.copy(color = ink.copy(alpha = 0.4f)))
                    inner()
                }
            },
        )
        Spacer(Modifier.height(10.dp))
        BasicText(
            "Zur Auswahl hinzufügen",
            style = SlabType.SmallBold.copy(color = SlabColors.Black),
            modifier = Modifier
                .align(Alignment.End)
                .pressable(onClick = onAdd, pressedScale = 0.94f)
                .clip(RoundedCornerShape(12.dp))
                .background(accent)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun SelectedRow(item: SendItem, ink: Color, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SlabIcon(
            when {
                item is SendItem.Text -> Icons.AutoMirrored.Rounded.Notes
                item.mime.startsWith("image") || item.mime.startsWith("video") -> Icons.Rounded.Image
                else -> Icons.Rounded.Description
            },
            ink.copy(alpha = 0.8f),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                if (item is SendItem.Text) item.text.lineSequence().first() else item.name,
                style = SlabType.Body.copy(color = ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                if (item is SendItem.Text) "Text" else formatBytes(item.size),
                style = SlabType.Small.copy(color = ink.copy(alpha = 0.5f), fontSize = 11.sp),
            )
        }
        SlabIcon(Icons.Rounded.Close, ink.copy(alpha = 0.7f), Modifier.pressable(onClick = onRemove, pressedScale = 0.85f).padding(4.dp))
    }
}

@Composable
private fun DeviceRow(device: LocalSendDevice, ink: Color, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = onClick, pressedScale = 0.97f)
            .clip(shape)
            .background(ink.copy(alpha = 0.06f))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
            SlabIcon(
                when (device.deviceType) {
                    "mobile" -> Icons.Rounded.Smartphone
                    "web" -> Icons.Rounded.Language
                    "server" -> Icons.Rounded.Dns
                    "headless" -> Icons.Rounded.Terminal
                    else -> Icons.Rounded.Computer
                },
                SlabColors.Black,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            BasicText(device.alias, style = SlabType.Body.copy(color = ink, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                listOfNotNull(device.deviceModel, device.ip, if (device.https) null else "unverschlüsselt").joinToString(" · "),
                style = SlabType.Small.copy(color = ink.copy(alpha = 0.55f), fontSize = 11.sp),
            )
        }
        BasicText("Senden", style = SlabType.SmallBold.copy(color = accent))
    }
}

@Composable
private fun ReceiveRow(ink: Color, ready: Boolean) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.5.dp, ink.copy(alpha = 0.3f), shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SlabIcon(Icons.Rounded.Download, ink)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            BasicText(if (ready) "Empfangsbereit" else "Empfangen nicht möglich", style = SlabType.Body.copy(color = ink, fontWeight = FontWeight.Bold))
            BasicText(if (ready) "Sichtbar als „${LocalSend.alias}“, solange dieses Fenster offen ist" else "Kein WLAN verbunden", style = SlabType.Small.copy(color = ink.copy(alpha = 0.55f), fontSize = 11.sp))
        }
    }
}

/** Untere Platte: warten auf Bestätigung → Fortschritt → fertig / Fehler / PIN. */
@Composable
private fun ColumnScope.TransferContent(
    transfer: Transfer,
    pin: String,
    onPinChange: (String) -> Unit,
    onPinSubmit: (LocalSendDevice) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ink = SlabColors.Black
        when (transfer) {
            is Transfer.Waiting -> {
                WindowLabel("Warte auf Bestätigung", ink)
                Spacer(Modifier.height(4.dp))
                BasicText("${transfer.device.alias} muss annehmen …", style = SlabType.Title.copy(color = ink))
                Spacer(Modifier.height(12.dp))
                SlabButton("Abbrechen", ink, onClick = onCancel)
            }
            is Transfer.Sending -> {
                WindowLabel("Sende ${transfer.file}/${transfer.files} an ${transfer.device.alias}", ink)
                TransferProgress(transfer.fraction, ink)
                SlabButton("Abbrechen", ink, onClick = onCancel)
            }
            is Transfer.NeedsPin -> {
                WindowLabel("PIN erforderlich", ink)
                Spacer(Modifier.height(4.dp))
                BasicText("${transfer.device.alias} verlangt eine PIN", style = SlabType.Title.copy(color = ink))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = pin,
                        onValueChange = onPinChange,
                        singleLine = true,
                        textStyle = SlabType.Title.copy(color = ink),
                        cursorBrush = SolidColor(ink),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.6.dp, ink, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    SlabButton("Senden", ink) { onPinSubmit(transfer.device) }
                }
                Spacer(Modifier.height(8.dp))
                SlabButton("Abbrechen", ink, onClick = onDismiss)
            }
            is Transfer.Finished -> {
                WindowLabel(if (transfer.ok) "Fertig" else "Nicht gesendet", ink)
                Spacer(Modifier.height(4.dp))
                BasicText(transfer.text, style = SlabType.Title.copy(color = ink))
                Spacer(Modifier.height(12.dp))
                SlabButton("OK", ink, onClick = onDismiss)
            }
            Transfer.Idle -> Unit
        }
}

/**
 * Platte am unteren Rand, gemeinsam für Senden und Empfangen: fährt federnd hoch, geht zwischen
 * den Schritten weich über (Höhe und Inhalt) und fährt wieder hinunter. [panel] = null → zu.
 */
@Composable
private fun AnimatedSlab(panel: Any?, color: Color, content: @Composable ColumnScope.(Any) -> Unit) {
    // Nur ein neuer Schritt löst eine Animation aus, nicht jede Änderung des Fortschritts.
    fun step(p: Any): Any = if (p is Receive.Request) p.id else p::class
    val shown = rememberLast(panel)
    val seen = remember { HashMap<Any, Any>() }
    if (shown != null) seen[step(shown)] = shown

    AnimatedVisibility(
        visible = panel != null,
        enter = expandVertically(
            spring(dampingRatio = 0.82f, stiffness = 360f, visibilityThreshold = IntSize.VisibilityThreshold),
            expandFrom = Alignment.Top,
        ),
        exit = shrinkVertically(
            spring(stiffness = 420f, visibilityThreshold = IntSize.VisibilityThreshold),
            shrinkTowards = Alignment.Top,
        ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(color)
                .navigationBarsPadding()
        ) {
            if (shown != null) {
                AnimatedContent(
                    targetState = step(shown),
                    transitionSpec = {
                        val move = spring(stiffness = 420f, visibilityThreshold = IntOffset.VisibilityThreshold)
                        (fadeIn(tween(220, delayMillis = 70)) + slideInVertically(move) { it / 5 }) togetherWith
                            fadeOut(tween(110)) using SizeTransform(clip = false) { _, _ ->
                                spring(dampingRatio = 0.86f, stiffness = 380f, visibilityThreshold = IntSize.VisibilityThreshold)
                            }
                    },
                    contentAlignment = Alignment.TopStart,
                    label = "slab-step",
                ) { key ->
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        (if (key == step(shown)) shown else seen[key])?.let { content(it) }
                    }
                }
            }
        }
    }
}

/** Große Prozentzahl mit Balken. */
@Composable
internal fun TransferProgress(fraction: Float, ink: Color) {
    // Der Fortschritt kommt in Sprüngen an – Zahl und Balken laufen weich hinterher.
    val smooth = animateFloatAsState(fraction.coerceIn(0f, 1f), spring(dampingRatio = 1f, stiffness = 180f), label = "progress")
    val percent by remember { derivedStateOf { (smooth.value * 100).roundToInt() } }
    Spacer(Modifier.height(6.dp))
    BasicText("$percent %", style = SlabType.Display.copy(color = ink, fontSize = 56.sp, lineHeight = 56.sp))
    Spacer(Modifier.height(8.dp))
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        val y = size.height / 2
        drawLine(ink.copy(alpha = 0.2f), Offset(0f, y), Offset(size.width, y), size.height, StrokeCap.Round)
        drawLine(ink, Offset(0f, y), Offset(size.width * smooth.value, y), size.height, StrokeCap.Round)
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
internal fun SlabButton(label: String, ink: Color, filled: Boolean = false, onClick: () -> Unit) {
    BasicText(
        label,
        style = SlabType.SmallBold.copy(color = if (filled) SlabColors.Cream else ink),
        modifier = Modifier
            .pressable(onClick = onClick, pressedScale = 0.94f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (filled) ink else Color.Transparent)
            .border(1.6.dp, ink, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

internal fun formatBytes(bytes: Long): String = when {
    bytes < 0 -> "?"
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%d KB".format(bytes / (1L shl 10))
    else -> "$bytes B"
}
