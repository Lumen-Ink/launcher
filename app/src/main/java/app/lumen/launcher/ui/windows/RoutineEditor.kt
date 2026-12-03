package app.lumen.launcher.ui.windows

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lumen.launcher.R
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.routines.Action
import app.lumen.launcher.routines.Condition
import app.lumen.launcher.routines.Routine
import app.lumen.launcher.routines.RoutineSwitch
import app.lumen.launcher.routines.RunResult
import app.lumen.launcher.routines.Trigger
import app.lumen.launcher.routines.needsShizuku
import app.lumen.launcher.routines.problems
import app.lumen.launcher.system.BtDevice
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.components.AppGlyph
import app.lumen.launcher.ui.components.SegmentedToggle
import app.lumen.launcher.ui.components.SlabSlider
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.launch

/** Auslöser-Arten zur Auswahl; jede mit sinnvollem Startwert. */
private enum class TriggerKind(val start: Trigger) {
    TIME(Trigger.Time(7 * 60)),
    CHARGE_ON(Trigger.ChargeOn),
    CHARGE_OFF(Trigger.ChargeOff),
    BATTERY(Trigger.BatteryBelow(20)),
    WIFI_ON(Trigger.WifiConnected()),
    WIFI_OFF(Trigger.WifiDisconnected()),
    BLUETOOTH(Trigger.BluetoothConnected()),
}

private val Trigger.kind: TriggerKind
    get() = when (this) {
        is Trigger.Time -> TriggerKind.TIME
        Trigger.ChargeOn -> TriggerKind.CHARGE_ON
        Trigger.ChargeOff -> TriggerKind.CHARGE_OFF
        is Trigger.BatteryBelow -> TriggerKind.BATTERY
        is Trigger.WifiConnected -> TriggerKind.WIFI_ON
        is Trigger.WifiDisconnected -> TriggerKind.WIFI_OFF
        is Trigger.BluetoothConnected -> TriggerKind.BLUETOOTH
    }

@Composable
private fun kindLabel(kind: TriggerKind) = stringResource(
    when (kind) {
        TriggerKind.TIME -> R.string.routine_k_time
        TriggerKind.CHARGE_ON -> R.string.routine_k_charge_on
        TriggerKind.CHARGE_OFF -> R.string.routine_k_charge_off
        TriggerKind.BATTERY -> R.string.routine_k_battery
        TriggerKind.WIFI_ON -> R.string.routine_k_wifi_on
        TriggerKind.WIFI_OFF -> R.string.routine_k_wifi_off
        TriggerKind.BLUETOOTH -> R.string.routine_k_bt
    }
)

/** Neue Bedingungen; jede Art höchstens einmal. */
private val ConditionStarts: List<Condition> = listOf(
    Condition.TimeWindow(22 * 60, 6 * 60),
    Condition.Weekdays(Workdays),
    Condition.Battery(below = true, percent = 30),
    Condition.Charging(true),
    Condition.Wifi(true),
)

@Composable
private fun conditionKindLabel(condition: Condition) = stringResource(
    when (condition) {
        is Condition.TimeWindow -> R.string.routine_ck_window
        is Condition.Weekdays -> R.string.routine_ck_days
        is Condition.Battery -> R.string.routine_ck_battery
        is Condition.Charging -> R.string.routine_ck_charging
        is Condition.Wifi -> R.string.routine_ck_wifi
    }
)

/** Was „Aktion hinzufügen“ anbietet. App öffnen geht über die App-Auswahl. */
private enum class ActionKind { SWITCH, VOLUME, APP, ALARM }

@Composable
private fun actionKindLabel(kind: ActionKind) = stringResource(
    when (kind) {
        ActionKind.SWITCH -> R.string.routine_ak_switch
        ActionKind.VOLUME -> R.string.routine_ak_volume
        ActionKind.APP -> R.string.routine_ak_app
        ActionKind.ALARM -> R.string.routine_ak_alarm
    }
)

/**
 * Editor einer Routine: WENN (ein Auslöser), NUR WENN (Bedingungen), DANN (Aktionen in Reihenfolge).
 * „Speichern“ geht nur ohne [problems]; die Gründe stehen darüber. „Jetzt testen“ führt die
 * gespeicherte Fassung aus – mit offenen Änderungen erst nach dem Speichern.
 * Zurück verwirft ungespeicherte Änderungen.
 *
 * @param isNew noch nicht gespeichert (neu oder aus einer Vorlage)
 * @param currentWifi aktuelles WLAN als Vorschlag, null = unbekannt
 */
@Composable
internal fun RoutineEditor(
    initial: Routine,
    isNew: Boolean,
    apps: List<AppEntry>,
    devices: List<BtDevice>,
    currentWifi: String?,
    shizukuReady: Boolean,
    onSave: (Routine) -> Boolean,
    onTest: suspend (Long) -> RunResult,
    onShizuku: () -> Unit,
    onDone: () -> Unit,
) {
    val accent = LocalAccent.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var routine by remember(initial) { mutableStateOf(initial) }
    var saved by remember(initial) { mutableStateOf(if (isNew) null else initial) }
    var testResult by remember { mutableStateOf<RunResult?>(null) }
    var testing by remember { mutableStateOf(false) }
    var pickingApp by remember { mutableStateOf(false) }
    val problems = routine.problems()
    val unsaved = routine != saved
    // Nur echte Änderungen zählen: Eine unberührte Vorlage darf man ohne Nachfrage verlassen.
    val changed = routine != (saved ?: initial)
    var confirmLeave by remember { mutableStateOf(false) }
    val leave = { if (changed) confirmLeave = true else onDone() }

    BackHandler { if (confirmLeave) confirmLeave = false else leave() }

    Column(Modifier.fillMaxSize().imePadding()) {
        SystemHeader(
            stringResource(if (isNew && saved == null) R.string.routine_new else R.string.routine_edit),
            routine.name.ifBlank { triggerText(routine.trigger) },
            accent.middle,
            leave,
        )
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextInput(routine.name, { routine = routine.copy(name = it.take(60)) }, stringResource(R.string.routine_name_hint))

            // ---------- WENN
            WindowLabel(stringResource(R.string.routine_when), RoutineInk, Modifier.padding(top = 8.dp))
            RoutineChips(TriggerKind.entries, { it == routine.trigger.kind }, { kindLabel(it) }, accent.middle) { kind ->
                if (kind != routine.trigger.kind) routine = routine.copy(trigger = kind.start)
            }
            TriggerSettings(routine.trigger, devices, currentWifi, shizukuReady, accent.middle) { routine = routine.copy(trigger = it) }

            // ---------- NUR WENN
            WindowLabel(stringResource(R.string.routine_only_if), RoutineInk, Modifier.padding(top = 12.dp))
            routine.conditions.forEachIndexed { i, condition ->
                RoutineCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(conditionKindLabel(condition), style = SlabType.Body.copy(color = RoutineInk, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                            RemoveIcon { routine = routine.copy(conditions = routine.conditions.filterIndexed { j, _ -> j != i }) }
                        }
                        ConditionSettings(condition, accent.bottom) { changed ->
                            routine = routine.copy(conditions = routine.conditions.mapIndexed { j, c -> if (j == i) changed else c })
                        }
                    }
                }
            }
            val missing = ConditionStarts.filter { start -> routine.conditions.none { it::class == start::class } }
            if (missing.isNotEmpty()) {
                RoutineChips(missing, { false }, { "+ " + conditionKindLabel(it) }, accent.bottom) {
                    routine = routine.copy(conditions = routine.conditions + it)
                }
            }

            // ---------- DANN
            WindowLabel(stringResource(R.string.routine_then), RoutineInk, Modifier.padding(top = 12.dp))
            routine.actions.forEachIndexed { i, action ->
                RoutineCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(
                                actionText(action, apps),
                                style = SlabType.Body.copy(color = RoutineInk, fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (i > 0) MoveIcon(Icons.Rounded.ArrowUpward) { routine = routine.copy(actions = routine.actions.swap(i, i - 1)) }
                            if (i < routine.actions.lastIndex) MoveIcon(Icons.Rounded.ArrowDownward) { routine = routine.copy(actions = routine.actions.swap(i, i + 1)) }
                            RemoveIcon { routine = routine.copy(actions = routine.actions.filterIndexed { j, _ -> j != i }) }
                        }
                        ActionSettings(action, accent.top) { changed ->
                            routine = routine.copy(actions = routine.actions.mapIndexed { j, a -> if (j == i) changed else a })
                        }
                    }
                }
            }
            RoutineChips(ActionKind.entries, { it == ActionKind.APP && pickingApp }, { "+ " + actionKindLabel(it) }, accent.top) { kind ->
                when (kind) {
                    ActionKind.SWITCH -> routine = routine.copy(actions = routine.actions + Action.Switch(RoutineSwitch.DND, true))
                    ActionKind.VOLUME -> routine = routine.copy(actions = routine.actions + Action.MediaVolume(30))
                    ActionKind.ALARM -> routine = routine.copy(actions = routine.actions + Action.SetAlarm(7 * 60))
                    ActionKind.APP -> pickingApp = !pickingApp
                }
            }
            if (pickingApp) {
                AppPicker(apps) { app ->
                    routine = routine.copy(actions = routine.actions + Action.OpenApp(app.key, app.label))
                    pickingApp = false
                }
            }

            if (routine.needsShizuku && !shizukuReady) {
                RoutineCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BasicText(stringResource(R.string.routine_needs_shizuku), style = SlabType.Small.copy(color = RoutineInk))
                        RoutineButton(stringResource(R.string.routine_shizuku_setup), onClick = onShizuku)
                    }
                }
            }
        }

        // ---------- Unten: Gründe, Speichern, Testen
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 12.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (confirmLeave) {
                RoutineCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BasicText(stringResource(R.string.routine_discard_question), style = SlabType.Body.copy(color = RoutineInk, fontWeight = FontWeight.Bold))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RoutineButton(stringResource(R.string.routine_discard), filled = true, onClick = onDone)
                            RoutineButton(stringResource(R.string.routine_keep_editing)) { confirmLeave = false }
                        }
                    }
                }
            }
            problems.forEach { BasicText("• " + problemText(it), style = SlabType.Small.copy(color = accent.top)) }
            testResult?.let { BasicText(resultText(it), style = SlabType.Small.copy(color = RoutineInk.copy(alpha = 0.7f))) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoutineButton(stringResource(R.string.routine_save), filled = true, enabled = problems.isEmpty() && unsaved) {
                    if (onSave(routine)) {
                        saved = routine
                        Haptics.tick(view)
                    }
                }
                RoutineButton(
                    stringResource(if (unsaved) R.string.routine_test_save_first else if (testing) R.string.routine_testing else R.string.routine_test),
                    enabled = !unsaved && !testing,
                ) {
                    testing = true
                    scope.launch {
                        try { testResult = onTest(routine.id) } finally { testing = false }
                    }
                }
            }
        }
    }
}

private fun <T> List<T>.swap(a: Int, b: Int): List<T> = toMutableList().also { val x = it[a]; it[a] = it[b]; it[b] = x }

@Composable
private fun TriggerSettings(trigger: Trigger, devices: List<BtDevice>, currentWifi: String?, shizukuReady: Boolean, color: Color, onChange: (Trigger) -> Unit) {
    when (trigger) {
        is Trigger.Time -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TimeStepper(trigger.minutes) { onChange(trigger.copy(minutes = it)) }
            DayPicker(trigger.days, color) { onChange(trigger.copy(days = it)) }
        }
        is Trigger.BatteryBelow -> PercentStepper(trigger.percent, 5..95) { onChange(trigger.copy(percent = it)) }
        is Trigger.WifiConnected -> SsidPicker(trigger.ssid, currentWifi, shizukuReady, color) { onChange(trigger.copy(ssid = it)) }
        is Trigger.WifiDisconnected -> SsidPicker(trigger.ssid, currentWifi, shizukuReady, color) { onChange(trigger.copy(ssid = it)) }
        is Trigger.BluetoothConnected -> {
            val any = BtDevice("", "", connected = false, battery = null, audio = false)
            RoutineChips(
                listOf(any) + devices,
                { if (it === any) trigger.address == null else it.address == trigger.address },
                { if (it === any) stringResource(R.string.routine_bt_any) else it.name },
                color,
            ) { onChange(if (it === any) Trigger.BluetoothConnected() else Trigger.BluetoothConnected(it.address, it.name)) }
            Hint(stringResource(if (devices.isEmpty()) R.string.routine_bt_none else R.string.routine_bt_permission))
        }
        Trigger.ChargeOn, Trigger.ChargeOff -> Unit
    }
}

/** Jedes WLAN, das aktuelle (falls bekannt) oder ein eingegebener Name. */
@Composable
private fun SsidPicker(ssid: String?, currentWifi: String?, shizukuReady: Boolean, color: Color, onChange: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val options: List<String?> = listOf(null) + listOfNotNull(currentWifi)
        RoutineChips(options, { it == ssid }, { it ?: stringResource(R.string.routine_wifi_any) }, color) { onChange(it) }
        TextInput(ssid.orEmpty(), { onChange(it.take(32).ifEmpty { null }) }, stringResource(R.string.routine_wifi_name_hint))
        // Lumen hat kein genaues Standortrecht: den WLAN-Namen liest die Ausführung über Shizuku.
        if (ssid != null) Hint(stringResource(if (shizukuReady) R.string.routine_wifi_named_shizuku else R.string.routine_wifi_named_no_shizuku))
    }
}

@Composable
private fun ConditionSettings(condition: Condition, color: Color, onChange: (Condition) -> Unit) {
    val ink = RoutineInk
    when (condition) {
        is Condition.TimeWindow -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText(stringResource(R.string.routine_from), style = SlabType.Small.copy(color = ink.copy(alpha = 0.6f)))
            TimeStepper(condition.from) { onChange(condition.copy(from = it)) }
            BasicText(stringResource(R.string.routine_to), style = SlabType.Small.copy(color = ink.copy(alpha = 0.6f)))
            TimeStepper(condition.to) { onChange(condition.copy(to = it)) }
        }
        is Condition.Weekdays -> DayPicker(condition.days, color) { onChange(condition.copy(days = it)) }
        is Condition.Battery -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SegmentedToggle(
                listOf(stringResource(R.string.routine_below), stringResource(R.string.routine_at_least)),
                if (condition.below) 0 else 1, { onChange(condition.copy(below = it == 0)) }, ink,
            )
            PercentStepper(condition.percent, 5..95) { onChange(condition.copy(percent = it)) }
        }
        is Condition.Charging -> SegmentedToggle(
            listOf(stringResource(R.string.routine_c_charging), stringResource(R.string.routine_c_not_charging)),
            if (condition.charging) 0 else 1, { onChange(Condition.Charging(it == 0)) }, ink,
        )
        is Condition.Wifi -> SegmentedToggle(
            listOf(stringResource(R.string.routine_c_wifi), stringResource(R.string.routine_c_no_wifi)),
            if (condition.connected) 0 else 1, { onChange(Condition.Wifi(it == 0)) }, ink,
        )
    }
}

@Composable
private fun ActionSettings(action: Action, color: Color, onChange: (Action) -> Unit) {
    when (action) {
        is Action.Switch -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RoutineChips(RoutineSwitch.entries, { it == action.what }, { switchText(it) }, color) { onChange(action.copy(what = it)) }
            SegmentedToggle(
                listOf(stringResource(R.string.routine_on), stringResource(R.string.routine_off)),
                if (action.on) 0 else 1, { onChange(action.copy(on = it == 0)) }, RoutineInk,
            )
        }
        is Action.MediaVolume -> SlabSlider(
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            label = stringResource(R.string.routine_ak_volume),
            value = action.percent / 100f,
            onValueChange = { onChange(action.copy(percent = Math.round(it * 100))) },
            ink = RoutineInk,
            onInk = SlabColors.Black,
        )
        is Action.SetAlarm -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TimeStepper(action.minutes) { onChange(action.copy(minutes = it)) }
            TextInput(action.label.orEmpty(), { onChange(action.copy(label = it.take(40).ifEmpty { null })) }, stringResource(R.string.routine_alarm_label_hint))
            Hint(stringResource(R.string.routine_needs_launcher))
        }
        // Android lässt Apps aus dem Hintergrund nur vom Standard-Launcher starten.
        is Action.OpenApp -> Hint(stringResource(R.string.routine_needs_launcher))
    }
}

/** Apps zum Öffnen, mit Suche. Zeigt höchstens 40 Treffer – dafür ist die Suche da. */
@Composable
private fun AppPicker(apps: List<AppEntry>, onPick: (AppEntry) -> Unit) {
    var query by remember { mutableStateOf("") }
    RoutineCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WindowSearchField(query, { query = it }, stringResource(R.string.routine_app_search), onGo = {})
            val shown = remember(apps, query) {
                apps.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }.sortedBy { it.label.lowercase() }.take(40)
            }
            if (shown.isEmpty()) CenterMessage(stringResource(R.string.routine_app_none), RoutineInk)
            shown.forEach { app ->
                Row(
                    Modifier.fillMaxWidth().pressable(onClick = { onPick(app) }, pressedScale = 0.98f).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppGlyph(app, 26.dp, RoutineInk)
                    Spacer(Modifier.width(12.dp))
                    BasicText(app.label, style = SlabType.Body.copy(color = RoutineInk), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun TextInput(value: String, onChange: (String) -> Unit, hint: String) {
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = SlabType.Body.copy(color = RoutineInk),
        cursorBrush = SolidColor(RoutineInk),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().clip(shape).border(1.5.dp, RoutineInk.copy(alpha = 0.5f), shape).padding(14.dp),
        decorationBox = { inner ->
            if (value.isEmpty()) BasicText(hint, style = SlabType.Body.copy(color = RoutineInk.copy(alpha = 0.45f)))
            inner()
        },
    )
}

@Composable
private fun Hint(text: String) {
    BasicText(text, style = SlabType.Small.copy(color = RoutineInk.copy(alpha = 0.6f)))
}

@Composable
private fun RemoveIcon(onClick: () -> Unit) {
    SlabIcon(Icons.Rounded.Close, RoutineInk.copy(alpha = 0.6f), Modifier.pressable(onClick = onClick, pressedScale = 0.85f).padding(6.dp))
}

@Composable
private fun MoveIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    SlabIcon(icon, RoutineInk.copy(alpha = 0.6f), Modifier.pressable(onClick = onClick, pressedScale = 0.85f).padding(6.dp), size = 18.dp)
}
