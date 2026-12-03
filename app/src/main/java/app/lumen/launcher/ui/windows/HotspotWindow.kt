package app.lumen.launcher.ui.windows

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.R
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.system.Hotspot
import app.lumen.launcher.system.HotspotInfo
import app.lumen.launcher.system.HotspotResult
import app.lumen.launcher.system.HotspotState
import app.lumen.launcher.system.WifiCredentials
import app.lumen.launcher.system.WifiSecurity
import app.lumen.launcher.ui.components.LoadPhase
import app.lumen.launcher.ui.components.LoadingMessage
import app.lumen.launcher.ui.components.SegmentedToggle
import app.lumen.launcher.ui.components.WaveCard
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = SlabColors.Cream

/** Was gerade im Fenster aufgeklappt ist. Höchstens eins, damit Passwort und QR nie nebenbei offen liegen. */
private enum class HotspotPanel { NONE, PASSWORD, QR, EDIT_NAME, EDIT_PASSWORD }

/**
 * Hotspot: an/aus, Name/Passwort ändern, Band anzeigen, Passwort zeigen und teilen (Text oder QR-Code).
 *
 * Das Passwort holt das Fenster nur auf ausdrücklichen Tipp und hält es nur in diesem Fenster.
 * Beim Schließen verschwindet es mit ihm – nichts wird gespeichert oder protokolliert.
 *
 * @param canControl Shizuku läuft; ohne geht nur der Hinweis mit [onShizuku] (Einrichtung).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HotspotWindow(canControl: Boolean, onShizuku: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val accent = LocalAccent.current.bottom
    val state by Hotspot.state.collectAsStateWithLifecycle()
    val info by Hotspot.info.collectAsStateWithLifecycle()
    var readFailed by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<HotspotResult?>(null) }
    var panel by remember { mutableStateOf(HotspotPanel.NONE) }
    var password by remember { mutableStateOf<String?>(null) } // nur hier, nur nach Tipp
    var draft by remember { mutableStateOf("") }

    LaunchedEffect(canControl) { if (canControl) readFailed = !Hotspot.refresh() }

    /** Passwort erst jetzt holen, dann [then] ausführen. */
    fun withPassword(then: (String?) -> Unit) {
        val current = info ?: return
        if (!current.hasPassword || password != null) return then(password)
        scope.launch {
            password = Hotspot.password()
            if (password == null) toast(context, R.string.hotspot_password_failed) else then(password)
        }
    }

    val on = state == HotspotState.ON || state == HotspotState.TURNING_ON
    Column(Modifier.fillMaxSize().imePadding()) {
        SystemHeader(stringResource(R.string.hotspot), stringResource(stateText(state)), accent, onClose)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(listPadding()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!canControl) {
                Message(stringResource(R.string.hotspot_needs_shizuku), stringResource(R.string.hotspot_setup), onShizuku)
            } else {
            SegmentedToggle(
                listOf(stringResource(R.string.hotspot_on), stringResource(R.string.hotspot_off)),
                if (on) 0 else 1,
                { i ->
                    result = null
                    scope.launch {
                        val r = Hotspot.setEnabled(i == 0)
                        result = r.takeIf { it != HotspotResult.OK }
                        if (r == HotspotResult.OK) Haptics.tick(view)
                    }
                },
                Ink,
            )
            when {
                state == HotspotState.TURNING_ON -> WaveCard(LoadPhase.BUSY, stringResource(R.string.hotspot_starting), stringResource(R.string.hotspot_starting_hint))
                state == HotspotState.TURNING_OFF -> WaveCard(LoadPhase.BUSY, stringResource(R.string.hotspot_stopping), "")
                result == HotspotResult.NEEDS_SHIZUKU ->
                    Message(stringResource(R.string.hotspot_needs_shizuku), stringResource(R.string.hotspot_setup), onShizuku)
                result == HotspotResult.NOT_ALLOWED -> Message(stringResource(R.string.hotspot_not_allowed))
                result == HotspotResult.FAILED || state == HotspotState.FAILED -> Message(stringResource(R.string.hotspot_failed))
            }

            WindowLabel(stringResource(R.string.hotspot_network), Ink, Modifier.padding(top = 10.dp))
            val current = info
            when {
                current == null && readFailed -> Message(stringResource(R.string.hotspot_read_failed))
                current == null -> LoadingMessage(stringResource(R.string.hotspot_reading), Ink)
                else -> {
                    InfoRow(stringResource(R.string.hotspot_name), current.ssid ?: "–")
                    InfoRow(stringResource(R.string.hotspot_security), stringResource(securityText(current.security)))
                    InfoRow(
                        stringResource(R.string.hotspot_band),
                        current.bands.takeIf { it.isNotEmpty() }?.joinToString(" + ") { it.label }
                            ?: stringResource(R.string.hotspot_band_auto),
                    )

                    WindowLabel(stringResource(R.string.hotspot_share), Ink, Modifier.padding(top = 10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (current.hasPassword) {
                            HotButton(stringResource(if (panel == HotspotPanel.PASSWORD) R.string.hotspot_hide else R.string.hotspot_show)) {
                                if (panel == HotspotPanel.PASSWORD) panel = HotspotPanel.NONE
                                else withPassword { panel = HotspotPanel.PASSWORD }
                            }
                        }
                        HotButton(stringResource(R.string.hotspot_share_text)) {
                            withPassword { pw -> shareText(context, current, pw) }
                        }
                        HotButton(stringResource(R.string.hotspot_qr), filled = panel == HotspotPanel.QR) {
                            if (panel == HotspotPanel.QR) panel = HotspotPanel.NONE
                            else withPassword { panel = HotspotPanel.QR }
                        }
                    }
                    when (panel) {
                        HotspotPanel.PASSWORD -> InfoRow(stringResource(R.string.hotspot_password), password ?: "")
                        HotspotPanel.QR -> {
                            val text = Hotspot.qrText(current, password)
                            if (text == null) Message(stringResource(R.string.hotspot_qr_unavailable)) else QrCard(text, current.ssid.orEmpty())
                        }
                        else -> Unit
                    }

                    WindowLabel(stringResource(R.string.hotspot_manage), Ink, Modifier.padding(top = 10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HotButton(stringResource(R.string.hotspot_edit_name), filled = panel == HotspotPanel.EDIT_NAME) {
                            draft = current.ssid.orEmpty()
                            panel = if (panel == HotspotPanel.EDIT_NAME) HotspotPanel.NONE else HotspotPanel.EDIT_NAME
                        }
                        if (WifiCredentials.needsPassword(current.security)) {
                            HotButton(stringResource(R.string.hotspot_edit_password), filled = panel == HotspotPanel.EDIT_PASSWORD) {
                                draft = ""
                                panel = if (panel == HotspotPanel.EDIT_PASSWORD) HotspotPanel.NONE else HotspotPanel.EDIT_PASSWORD
                            }
                        }
                    }
                    if (panel == HotspotPanel.EDIT_NAME || panel == HotspotPanel.EDIT_PASSWORD) {
                        val isName = panel == HotspotPanel.EDIT_NAME
                        val valid = if (isName) WifiCredentials.validSsid(draft) else WifiCredentials.validPassword(draft)
                        Editor(
                            value = draft,
                            onChange = { draft = it },
                            hint = stringResource(if (isName) R.string.hotspot_name_rule else R.string.hotspot_password_rule),
                            valid = valid,
                            password = !isName,
                            onSave = {
                                scope.launch {
                                    val ok = if (isName) Hotspot.configure(ssid = draft) else Hotspot.configure(password = draft)
                                    toast(context, if (ok) R.string.hotspot_saved else R.string.hotspot_save_failed)
                                    if (ok) {
                                        // Ein angezeigtes altes Passwort stimmt nicht mehr.
                                        if (!isName) password = null
                                        draft = ""
                                        panel = HotspotPanel.NONE
                                    }
                                }
                            },
                        )
                    }
                }
            }
            }
        }
    }
}

/**
 * Tipp auf die Kachel: Hotspot umschalten. Den Fortschritt zeigt die Kachel über [Hotspot.state];
 * hier nur Rückmeldung, wenn es nicht geht. Ohne Shizuku → [onNeedsShizuku] (Einrichtung).
 */
fun CoroutineScope.toggleHotspot(context: Context, onNeedsShizuku: () -> Unit) = launch {
    val on = Hotspot.state.value == HotspotState.ON || Hotspot.state.value == HotspotState.TURNING_ON
    when (Hotspot.setEnabled(!on)) {
        HotspotResult.OK -> Unit
        HotspotResult.NEEDS_SHIZUKU -> {
            toast(context, R.string.hotspot_needs_shizuku)
            onNeedsShizuku()
        }
        HotspotResult.NOT_ALLOWED -> toast(context, R.string.hotspot_not_allowed)
        HotspotResult.FAILED -> toast(context, R.string.hotspot_failed)
    }
}

private fun toast(context: Context, text: Int) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

private fun stateText(state: HotspotState) = when (state) {
    HotspotState.OFF -> R.string.hotspot_state_off
    HotspotState.TURNING_ON -> R.string.hotspot_starting
    HotspotState.ON -> R.string.hotspot_state_on
    HotspotState.TURNING_OFF -> R.string.hotspot_stopping
    HotspotState.FAILED -> R.string.hotspot_state_failed
    HotspotState.UNKNOWN -> R.string.hotspot_state_unknown
}

private fun securityText(security: WifiSecurity) = when (security) {
    WifiSecurity.OPEN -> R.string.hotspot_sec_open
    WifiSecurity.WPA2 -> R.string.hotspot_sec_wpa2
    WifiSecurity.WPA3 -> R.string.hotspot_sec_wpa3
    WifiSecurity.WPA3_TRANSITION -> R.string.hotspot_sec_wpa3_transition
    WifiSecurity.OWE -> R.string.hotspot_sec_owe
    WifiSecurity.OTHER -> R.string.hotspot_sec_other
}

/** Über Androids Teilen-Menü, nur nach Tipp. Offene Netze ohne Passwortzeile. */
private fun shareText(context: Context, info: HotspotInfo, password: String?) {
    val name = info.ssid ?: return
    val text = if (password.isNullOrEmpty()) context.getString(R.string.hotspot_share_open, name)
    else context.getString(R.string.hotspot_share_body, name, password)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.hotspot_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = 0.06f)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = SlabType.Small.copy(color = Ink.copy(alpha = 0.6f)))
        Spacer(Modifier.width(12.dp))
        BasicText(
            value,
            style = SlabType.Body.copy(color = Ink, fontWeight = FontWeight.Bold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Message(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = 0.06f)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BasicText(text, style = SlabType.Body.copy(color = Ink))
        if (action != null) HotButton(action, filled = true, onClick = onAction)
    }
}

/** Großer QR-Code auf hellem Grund mit Ruhezone – so lesen ihn Kameras auch aus etwas Abstand. */
@Composable
private fun QrCard(text: String, ssid: String) {
    // Result: null = wird noch erzeugt; Fehler = Text passt nicht in einen QR-Code.
    val matrix by produceState<Result<BitMatrix>?>(null, text) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                QRCodeWriter().encode(
                    text, BarcodeFormat.QR_CODE, 0, 0,
                    // Ruhezone von 4 Modulen (ISO 18004) steckt in der Matrix selbst, unabhängig von der Kartengröße.
                    mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 4),
                )
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(SlabColors.Cream).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            matrix?.onFailure {
                BasicText(
                    stringResource(R.string.hotspot_qr_unavailable),
                    style = SlabType.Body.copy(color = SlabColors.Black),
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                )
            }
            matrix?.getOrNull()?.let { m ->
                Canvas(Modifier.fillMaxSize()) {
                    val cell = size.width / m.width
                    for (y in 0 until m.height) for (x in 0 until m.width) {
                        if (m[x, y]) drawRect(SlabColors.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        BasicText(ssid, style = SlabType.Title.copy(color = SlabColors.Black), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(stringResource(R.string.hotspot_qr_hint), style = SlabType.Small.copy(color = SlabColors.Black.copy(alpha = 0.6f)))
    }
}

@Composable
private fun Editor(value: String, onChange: (String) -> Unit, hint: String, valid: Boolean, password: Boolean, onSave: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    // Neues Passwort verdeckt eingeben; auf Wunsch sichtbar, um Tippfehler zu sehen.
    var reveal by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(64)) },
            singleLine = true,
            textStyle = SlabType.Body.copy(color = Ink),
            cursorBrush = SolidColor(Ink),
            visualTransformation = if (password && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
                autoCorrectEnabled = false,
            ),
            modifier = Modifier.fillMaxWidth().clip(shape).border(1.5.dp, Ink.copy(alpha = 0.5f), shape).padding(14.dp),
        )
        BasicText(hint, style = SlabType.Small.copy(color = if (valid || value.isEmpty()) Ink.copy(alpha = 0.6f) else LocalAccent.current.top))
        if (password) HotButton(stringResource(if (reveal) R.string.hotspot_hide else R.string.hotspot_show)) { reveal = !reveal }
        if (valid) HotButton(stringResource(R.string.hotspot_save), filled = true, onClick = onSave)
    }
}

/** Wie [SlabButton], aber für den dunklen Fenstergrund: gefüllt = Creme mit Tinte. */
@Composable
private fun HotButton(label: String, filled: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    BasicText(
        label,
        style = SlabType.SmallBold.copy(color = if (filled) SlabColors.Black else Ink),
        modifier = Modifier
            .pressable(onClick = onClick, pressedScale = 0.94f)
            .clip(shape)
            .background(if (filled) Ink else Color.Transparent)
            .border(1.6.dp, Ink, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}
