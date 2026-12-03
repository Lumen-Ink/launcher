package app.lumen.launcher.ui.windows

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.shizuku.ShizukuBridge
import app.lumen.launcher.system.BtDevice
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.system.Note
import app.lumen.launcher.system.Notes
import app.lumen.launcher.ui.components.AppGlyph
import app.lumen.launcher.ui.components.BusyBars
import app.lumen.launcher.ui.components.LoadPhase
import app.lumen.launcher.ui.components.LoadingMessage
import app.lumen.launcher.ui.components.SegmentedToggle
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.WaveCard
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private val Ink = SlabColors.Cream

@Composable
internal fun SystemHeader(
    title: String,
    subtitle: String,
    color: Color,
    onClose: () -> Unit,
    action: @Composable () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(color)
            .topBarPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 10.dp, bottom = 18.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackButton(SlabColors.Black, onClose)
            Spacer(Modifier.weight(1f))
            action()
        }
        Spacer(Modifier.height(18.dp))
        BasicText(title, style = SlabType.Headline.copy(color = SlabColors.Black), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(subtitle, style = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun listPadding() = PaddingValues(
    start = 16.dp, end = 16.dp, top = 16.dp,
    bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
)

@Composable
private fun SystemRow(
    icon: ImageVector,
    title: String,
    detail: String?,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: ImageVector? = null,
    busy: Boolean = false,
    expanded: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Ink.copy(alpha = 0.06f))
    ) {
        Row(
            Modifier.fillMaxWidth().pressable(onClick = onClick, pressedScale = 0.98f).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(if (active) accent else Ink.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center,
            ) { SlabIcon(icon, if (active) SlabColors.Black else Ink) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                BasicText(title, style = SlabType.Body.copy(color = Ink, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) {
                    BasicText(detail, style = SlabType.Small.copy(color = Ink.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (busy) BusyBars(Ink) else if (trailing != null) SlabIcon(trailing, Ink.copy(alpha = 0.7f), size = 18.dp)
        }
        if (expanded != null) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), content = expanded)
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    BasicText(
        text,
        style = SlabType.SmallBold.copy(color = Ink.copy(alpha = 0.8f)),
        modifier = modifier.pressable(onClick = onClick, pressedScale = 0.96f).padding(vertical = 12.dp, horizontal = 4.dp),
    )
}

// ---------- WLAN ----------

private class WifiNetwork(val ssid: String, val level: Int, val security: String, val savedId: Int)
private class WifiScan(val current: String?, val networks: List<WifiNetwork>)

private fun parseScan(json: String): WifiScan? = runCatching {
    val root = JSONObject(json)
    val list = root.getJSONArray("networks")
    WifiScan(
        current = if (root.isNull("current")) null else root.getString("current"),
        networks = (0 until list.length()).map { i ->
            val o = list.getJSONObject(i)
            WifiNetwork(o.getString("ssid"), o.getInt("level"), o.getString("security"), o.getInt("savedId"))
        },
    )
}.getOrNull()

@Composable
fun WifiWindow(enabled: Boolean, onToggle: (Boolean) -> Unit, onSystem: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val accent = LocalAccent.current.bottom
    var scan by remember { mutableStateOf<WifiScan?>(null) }
    var failed by remember { mutableStateOf(false) }
    var round by remember { mutableStateOf(0) }
    var asking by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    // Letzter Verbindungsversuch: Netzname und Stand
    var progress by remember { mutableStateOf<Pair<String, LoadPhase>?>(null) }
    LaunchedEffect(progress) {
        if (progress == null || progress?.second == LoadPhase.BUSY) return@LaunchedEffect
        delay(3_500)
        progress = null
    }

    LaunchedEffect(enabled, round) {
        if (!enabled) {
            scan = null
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (busy == null) {
                    // Beim ersten Mal gleich zeigen, was Android schon kennt, und dann neu suchen.
                    if (scan == null) {
                        ShizukuBridge.call { it.scanWifi(false) }?.let(::parseScan)
                            ?.takeIf { it.networks.isNotEmpty() && busy == null }?.let { scan = it }
                    }
                    val result = ShizukuBridge.call { it.scanWifi(true) }?.let(::parseScan)
                    // Wurde währenddessen ein Netz gewählt, ist dieses Ergebnis schon veraltet.
                    if (busy == null) {
                        failed = result == null
                        if (result != null) scan = result
                    }
                }
                delay(15_000)
            }
        }
    }

    fun connect(network: WifiNetwork, secret: String?) {
        if (busy != null) return
        busy = network.ssid
        progress = network.ssid to LoadPhase.BUSY
        asking = null
        password = ""
        scope.launch {
            val ok = ShizukuBridge.call {
                if (network.savedId >= 0) it.connectSavedWifi(network.savedId)
                else it.connectNewWifi(network.ssid, network.security, secret)
            } == true
            // Sofort anzeigen. Die neue Suche dauert einige Sekunden und bestätigt es danach nur noch.
            if (ok) scan = scan?.let { WifiScan(network.ssid, it.networks) }
            progress = network.ssid to if (ok) LoadPhase.DONE else LoadPhase.FAILED
            Haptics.threshold(view)
            busy = null
            round++
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        SystemHeader(
            "WLAN",
            when {
                !enabled -> "Ausgeschaltet"
                busy != null -> "Verbinde mit $busy …"
                else -> scan?.current ?: "Nicht verbunden"
            },
            accent, onClose,
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = listPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "#toggle") {
                SegmentedToggle(listOf("An", "Aus"), if (enabled) 0 else 1, { onToggle(it == 0) }, Ink)
            }
            progress?.takeIf { enabled }?.let { (name, phase) ->
                item(key = "#progress") {
                    WaveCard(
                        phase,
                        title = when (phase) {
                            LoadPhase.BUSY -> "Verbinde …"
                            LoadPhase.DONE -> "Verbunden"
                            LoadPhase.FAILED -> "Nicht verbunden"
                        },
                        text = if (phase == LoadPhase.FAILED) "$name: Passwort oder Signal prüfen" else name,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (enabled) {
                val current = scan
                item(key = "#label") { WindowLabel("Netzwerke", Ink, Modifier.padding(top = 10.dp)) }
                if (current == null || current.networks.isEmpty()) {
                    item(key = "#empty") {
                        when {
                            failed -> CenterMessage("Die Suche hat nicht geklappt. Ist Shizuku noch aktiv?", Ink)
                            current == null -> LoadingMessage("Suche Netzwerke …", Ink)
                            else -> CenterMessage("Keine Netzwerke gefunden.", Ink)
                        }
                    }
                } else {
                    val sorted = current.networks.sortedWith(
                        compareByDescending<WifiNetwork> { it.ssid == current.current }
                            .thenByDescending { it.savedId >= 0 }
                            .thenByDescending { it.level }
                    )
                    items(sorted, key = { "wifi:" + it.ssid }) { n ->
                        val connected = n.ssid == current.current
                        val secured = n.security == "wpa2" || n.security == "wpa3"
                        SystemRow(
                            icon = Icons.Rounded.Wifi,
                            title = n.ssid,
                            detail = when {
                                busy == n.ssid -> "Verbinde …"
                                connected -> "Verbunden"
                                n.savedId >= 0 -> "Gespeichert · " + strength(n.level)
                                n.security == "open" -> "Offen, nicht verschlüsselt · " + strength(n.level)
                                else -> strength(n.level)
                            },
                            active = connected,
                            accent = accent,
                            busy = busy == n.ssid,
                            trailing = if (connected) Icons.Rounded.Check else if (secured) Icons.Rounded.Lock else null,
                            modifier = Modifier.animateItem(),
                            onClick = {
                                when {
                                    connected || busy != null -> Unit
                                    n.savedId >= 0 -> connect(n, null)
                                    n.security == "other" -> onSystem()
                                    secured -> { password = ""; asking = n.ssid.takeIf { it != asking } }
                                    else -> connect(n, null)
                                }
                            },
                            expanded = if (asking != n.ssid) null else ({
                                PasswordField(password, { password = it }) {
                                    if (password.length in 8..63) connect(n, password)
                                    else Toast.makeText(context, "Das Passwort hat 8 bis 63 Zeichen", Toast.LENGTH_SHORT).show()
                                }
                            }),
                        )
                    }
                }
            }
            item(key = "#system") { TextLink("Weitere Optionen in Android", onSystem) }
        }
    }
}

private fun strength(level: Int) = when {
    level >= -60 -> "starkes Signal"
    level >= -72 -> "gutes Signal"
    else -> "schwaches Signal"
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, onSubmit: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(63)) },
            singleLine = true,
            textStyle = SlabType.Body.copy(color = Ink),
            cursorBrush = SolidColor(Ink),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.weight(1f).clip(shape).border(1.5.dp, Ink.copy(alpha = 0.5f), shape).padding(14.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) BasicText("Passwort", style = SlabType.Body.copy(color = Ink.copy(alpha = 0.4f)))
                    inner()
                }
            },
        )
        Spacer(Modifier.width(10.dp))
        SlabButton("Verbinden", Ink, onClick = onSubmit)
    }
}

// ---------- Bluetooth ----------

@Composable
fun BluetoothWindow(
    enabled: Boolean,
    granted: Boolean,
    canControl: Boolean,
    devices: List<BtDevice>,
    onToggle: (Boolean) -> Unit,
    onGrant: () -> Unit,
    onSystem: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = LocalAccent.current.bottom
    var busy by remember { mutableStateOf<String?>(null) }
    val connected = devices.count { it.connected }

    Column(Modifier.fillMaxSize()) {
        SystemHeader(
            "Bluetooth",
            when {
                !enabled -> "Ausgeschaltet"
                connected == 0 -> "Kein Gerät verbunden"
                connected == 1 -> "1 Gerät verbunden"
                else -> "$connected Geräte verbunden"
            },
            accent, onClose,
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = listPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "#toggle") {
                SegmentedToggle(listOf("An", "Aus"), if (enabled) 0 else 1, { onToggle(it == 0) }, Ink)
            }
            when {
                !enabled -> Unit
                !granted -> item(key = "#grant") {
                    Column(Modifier.padding(top = 20.dp)) {
                        BasicText(
                            "Erlaube „Geräte in der Nähe“, damit Lumen deine gekoppelten Geräte anzeigen kann.",
                            style = SlabType.Body.copy(color = Ink),
                        )
                        Spacer(Modifier.height(14.dp))
                        SlabButton("Erlauben", Ink, onClick = onGrant)
                    }
                }
                else -> {
                    item(key = "#label") { WindowLabel("Gekoppelte Geräte", Ink, Modifier.padding(top = 10.dp)) }
                    if (devices.isEmpty()) item(key = "#empty") { CenterMessage("Noch keine Geräte gekoppelt.", Ink) }
                    devices.firstOrNull { it.address == busy }?.let { d ->
                        item(key = "#progress") {
                            WaveCard(LoadPhase.BUSY, if (d.connected) "Trenne …" else "Verbinde …", d.name, Modifier.animateItem())
                        }
                    }
                    items(devices, key = { it.address }) { d ->
                        SystemRow(
                            icon = if (d.audio) Icons.Rounded.Headphones else Icons.Rounded.Bluetooth,
                            title = d.name,
                            detail = when {
                                busy == d.address -> if (d.connected) "Trenne …" else "Verbinde …"
                                d.connected -> "Verbunden" + (d.battery?.let { " · $it %" } ?: "")
                                canControl -> "Antippen zum Verbinden"
                                else -> "Gekoppelt"
                            },
                            active = d.connected,
                            accent = accent,
                            busy = busy == d.address,
                            modifier = Modifier.animateItem(),
                            onClick = {
                                if (!canControl) {
                                    onSystem()
                                } else if (busy == null) {
                                    busy = d.address
                                    scope.launch {
                                        val ok = ShizukuBridge.call { it.connectBluetooth(d.address, !d.connected) } == true
                                        if (ok) delay(2_500) // angenommen; den echten Stand meldet Android kurz danach
                                        else Toast.makeText(context, "Das hat nicht geklappt. In Android versuchen?", Toast.LENGTH_LONG).show()
                                        busy = null
                                    }
                                }
                            },
                        )
                    }
                }
            }
            item(key = "#system") { TextLink("Neues Gerät koppeln (in Android)", onSystem) }
        }
    }
}

// ---------- Mitteilungen ----------

private const val LEAVE_MS = 300
private const val LEAVE_STAGGER_MS = 55
private val LeaveEasing = CubicBezierEasing(0.5f, -0.25f, 0.85f, 0.4f)

@Composable
fun NotificationsWindow(
    enabled: Boolean,
    granted: Boolean,
    apps: List<AppEntry>,
    notes: List<Note>,
    isLocked: (Note) -> Boolean,
    panel: Boolean,
    onOpen: (Note) -> Unit,
    onEnable: () -> Unit,
    onGrant: () -> Unit,
    onClose: () -> Unit,
    onUnlock: (() -> Unit) -> Unit,
) {
    val accent = LocalAccent.current.middle
    val replyScope = rememberCoroutineScope()
    val replies = remember { NoteReplyState(replyScope) }
    val ready = enabled && granted
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    // "Alle löschen": Reihenfolge je Mitteilung beim Hinausfliegen. Leer = es wird gerade nichts gelöscht.
    var leaving by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    val clock = remember { Animatable(0f) }
    val clearAll: () -> Unit = {
        if (leaving.isEmpty() && notes.isNotEmpty()) {
            // Nur was jetzt da ist. Neue Mitteilungen, die währenddessen ankommen, bleiben.
            val targets = notes
            val first = list.firstVisibleItemIndex
            val shown = list.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
            leaving = targets.withIndex().associate { (i, note) -> note.key to (i - first).coerceIn(0, shown) }
            Haptics.threshold(view)
            scope.launch {
                try {
                    clock.snapTo(0f)
                    val total = LEAVE_MS + LEAVE_STAGGER_MS * minOf(shown, targets.size)
                    clock.animateTo(total.toFloat(), tween(total, easing = LinearEasing))
                } finally {
                    Notes.dismissAll(targets) // auch, wenn das Fenster währenddessen geschlossen wird
                }
                // Was sich nicht löschen ließ, erscheint danach wieder, statt unsichtbar zu bleiben.
                delay(1_200)
                leaving = emptyMap()
            }
        }
    }

    NoteReplyBack(replies)
    NoteReplyGuard(replies, notes, isLocked)
    // Das Feld soll beim Öffnen sichtbar sein, auch wenn die Tastatur die Liste verkürzt.
    val replyingTo = replies.open?.first
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(replyingTo, keyboard) {
        val index = notes.indexOfFirst { it.key == replyingTo }
        if (index >= 0) list.animateScrollToItem(index)
    }
    // Mitteilung weg → ihr Feld zählt nicht mehr (sonst bliebe Zurück daran hängen).
    LaunchedEffect(notes) { if (replyingTo != null && notes.none { it.key == replyingTo }) replies.close() }

    Column(Modifier.fillMaxSize()) {
        SystemHeader(
            "Mitteilungen",
            if (!ready) "Nicht eingerichtet" else if (notes.isEmpty()) "Alles erledigt" else "${notes.size} neu",
            accent, onClose,
        )
        // Als Platte von oben reicht die Seite gar nicht bis zur Navigationsleiste.
        val navBottom = if (panel) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(Modifier.weight(1f).fillMaxWidth().aboveKeyboard()) {
        LazyColumn(
            Modifier.fillMaxSize().nestedScroll(remember(replies) { keepOpenWhileReplying(replies) }),
            state = list,
            // Unten Platz für den Knopf, damit er die letzte Mitteilung nicht verdeckt
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = navBottom + if (ready && notes.isNotEmpty()) 100.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                !enabled -> item(key = "#enable") {
                    SetupText(
                        "Lumen kann deine Mitteilungen hier und als Punkte an den Apps zeigen. " +
                            "Sie werden nicht gespeichert und verlassen dein Handy nicht.",
                        "Einschalten", onEnable,
                    )
                }
                !granted -> item(key = "#grant") {
                    SetupText("Erlaube Lumen in Android noch den Zugriff auf Benachrichtigungen.", "Zu den Einstellungen", onGrant)
                }
                notes.isEmpty() -> item(key = "#empty") { CenterMessage("Keine neuen Mitteilungen.", Ink) }
                else -> {
                    items(notes, key = { it.key }) { note ->
                        Column(
                            Modifier.animateItem().graphicsLayer {
                                val order = leaving[note.key] ?: return@graphicsLayer
                                // Kurz ausholen, dann beschleunigt nach rechts hinaus.
                                val t = ((clock.value - order * LEAVE_STAGGER_MS) / LEAVE_MS).coerceIn(0f, 1f)
                                val x = LeaveEasing.transform(t)
                                translationX = x * size.width * 1.15f
                                rotationZ = x.coerceAtLeast(0f) * 7f
                                alpha = 1f - ((t - 0.55f) / 0.45f).coerceIn(0f, 1f)
                            },
                        ) {
                        NoteRow(
                            note = note,
                            app = remember(note.key, apps) {
                                apps.firstOrNull { it.component.packageName == note.packageName && it.user == note.user }
                            },
                            locked = isLocked(note),
                            onOpen = { if (note.key !in leaving) onOpen(note) },
                            onDismiss = { if (note.key !in leaving) Notes.dismiss(note) },
                            modifier = Modifier,
                        )
                        if (note.key !in leaving) NoteActionBar(note, replies, isLocked(note), onUnlock)
                        }
                    }
                }
            }
        }
        // Unten, damit der Daumen gut drankommt
        androidx.compose.animation.AnimatedVisibility(
            visible = ready && notes.isNotEmpty() && leaving.isEmpty() && replies.open == null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(dampingRatio = 0.7f, stiffness = 360f)) { it } + fadeIn(),
            exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 420f)) { it } + fadeOut(),
        ) {
            Row(
                Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = navBottom + 14.dp)
                    .fillMaxWidth()
                    .height(62.dp)
                    .pressable(onClick = clearAll, pressedScale = 0.96f)
                    .clip(RoundedCornerShape(31.dp))
                    .background(accent)
                    .border(2.dp, SlabColors.Black, RoundedCornerShape(31.dp)),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlabIcon(Icons.Rounded.DeleteSweep, SlabColors.Black, size = 26.dp)
                Spacer(Modifier.width(10.dp))
                BasicText("Alle löschen", style = SlabType.Title.copy(color = SlabColors.Black))
            }
        }
        }
    }
}

@Composable
internal fun SetupText(text: String, button: String, onClick: () -> Unit) {
    Column(Modifier.padding(top = 12.dp)) {
        BasicText(text, style = SlabType.Body.copy(color = Ink))
        Spacer(Modifier.height(16.dp))
        SlabButton(button, Ink, onClick = onClick)
    }
}

@Composable
private fun NoteRow(note: Note, app: AppEntry?, locked: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit, modifier: Modifier) {
    // Zur Seite wischen löscht. Lässt Android sie nicht löschen, gleitet sie wieder zurück.
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val width = remember { intArrayOf(1) }
    val fling = with(LocalDensity.current) { 900.dp.toPx() }
    Row(
        modifier
            .fillMaxWidth()
            .onSizeChanged { width[0] = it.width.coerceAtLeast(1) }
            .graphicsLayer {
                translationX = offset.value
                rotationZ = offset.value / size.width * 5f
                alpha = 1f - (abs(offset.value) / size.width).coerceIn(0f, 1f) * 0.7f
            }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta -> scope.launch { offset.snapTo(offset.value + delta) } },
                onDragStopped = { velocity ->
                    val x = offset.value
                    val away = abs(x) > width[0] * 0.35f || (abs(velocity) > fling && velocity * x > 0f)
                    scope.launch {
                        if (away) {
                            offset.animateTo(if (x > 0f) width[0] * 1.2f else -width[0] * 1.2f, tween(170))
                            onDismiss()
                            delay(1_500)
                        }
                        offset.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 380f))
                    }
                },
            )
            .pressable(onClick = onOpen, pressedScale = 0.98f)
            .clip(RoundedCornerShape(18.dp))
            .background(Ink.copy(alpha = 0.06f))
            .padding(14.dp),
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (app != null) AppGlyph(app, 22.dp, Ink) else SlabIcon(Icons.Rounded.Notifications, Ink)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            val time = DateUtils.getRelativeTimeSpanString(note.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            BasicText(
                listOfNotNull(app?.label, time.toString()).joinToString(" · "),
                style = SlabType.Small.copy(color = Ink.copy(alpha = 0.55f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val title = if (locked) "Inhalt verborgen" else note.title
            if (title.isNotEmpty()) {
                BasicText(title, style = SlabType.Body.copy(color = Ink, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!locked && note.text.isNotEmpty()) {
                BasicText(note.text, style = SlabType.Small.copy(color = Ink.copy(alpha = 0.8f)), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        SlabIcon(Icons.Rounded.Close, Ink.copy(alpha = 0.6f), Modifier.pressable(onClick = onDismiss, pressedScale = 0.85f))
    }
}
