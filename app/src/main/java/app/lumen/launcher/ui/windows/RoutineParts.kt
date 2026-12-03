package app.lumen.launcher.ui.windows

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.launcher.R
import app.lumen.launcher.data.AppEntry
import app.lumen.launcher.routines.Action
import app.lumen.launcher.routines.Condition
import app.lumen.launcher.routines.EveryDay
import app.lumen.launcher.routines.RoutineProblem
import app.lumen.launcher.routines.RoutineSwitch
import app.lumen.launcher.routines.RunOutcome
import app.lumen.launcher.routines.RunResult
import app.lumen.launcher.routines.Trigger
import app.lumen.launcher.system.formatTime
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.LocalFormats
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/*
 * Gemeinsames für Routinen-Liste und -Editor: Beschreibungen aus dem Datenmodell und kleine Bausteine
 * für den dunklen Fenstergrund. Die Texte stehen in strings.xml (<!-- Routinen -->).
 */

internal val RoutineInk = SlabColors.Cream

internal val Workdays: Set<DayOfWeek> = DayOfWeek.entries.take(5).toSet()
internal val Weekend: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

// ---------- Texte ----------

internal fun dayShort(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.GERMAN).trimEnd('.')

@Composable
internal fun daysText(days: Set<DayOfWeek>): String = when (days) {
    EveryDay -> stringResource(R.string.routine_days_every)
    Workdays -> stringResource(R.string.routine_days_workdays)
    Weekend -> stringResource(R.string.routine_days_weekend)
    else -> DayOfWeek.entries.filter { it in days }.joinToString(", ", transform = ::dayShort)
}

@Composable
internal fun timeText(minutes: Int): String = formatTime(minutes, LocalFormats.current.is24h)

@Composable
internal fun triggerText(trigger: Trigger): String = when (trigger) {
    is Trigger.Time -> stringResource(R.string.routine_t_time, timeText(trigger.minutes), daysText(trigger.days))
    Trigger.ChargeOn -> stringResource(R.string.routine_t_charge_on)
    Trigger.ChargeOff -> stringResource(R.string.routine_t_charge_off)
    is Trigger.BatteryBelow -> stringResource(R.string.routine_t_battery, trigger.percent)
    is Trigger.WifiConnected -> trigger.ssid?.let { stringResource(R.string.routine_t_wifi_on_named, it) }
        ?: stringResource(R.string.routine_t_wifi_on)
    is Trigger.WifiDisconnected -> trigger.ssid?.let { stringResource(R.string.routine_t_wifi_off_named, it) }
        ?: stringResource(R.string.routine_t_wifi_off)
    is Trigger.BluetoothConnected -> (trigger.name ?: trigger.address)?.let { stringResource(R.string.routine_t_bt_named, it) }
        ?: stringResource(R.string.routine_t_bt)
}

@Composable
internal fun conditionText(condition: Condition): String = when (condition) {
    is Condition.TimeWindow -> stringResource(R.string.routine_c_window, timeText(condition.from), timeText(condition.to))
    is Condition.Weekdays -> daysText(condition.days)
    is Condition.Battery -> stringResource(if (condition.below) R.string.routine_c_battery_below else R.string.routine_c_battery_min, condition.percent)
    is Condition.Charging -> stringResource(if (condition.charging) R.string.routine_c_charging else R.string.routine_c_not_charging)
    is Condition.Wifi -> stringResource(if (condition.connected) R.string.routine_c_wifi else R.string.routine_c_no_wifi)
}

@Composable
internal fun switchText(what: RoutineSwitch): String = stringResource(
    when (what) {
        RoutineSwitch.WIFI -> R.string.routine_s_wifi
        RoutineSwitch.BLUETOOTH -> R.string.routine_s_bluetooth
        RoutineSwitch.DATA -> R.string.routine_s_data
        RoutineSwitch.DARK -> R.string.routine_s_dark
        RoutineSwitch.DND -> R.string.routine_s_dnd
        RoutineSwitch.HOTSPOT -> R.string.routine_s_hotspot
    }
)

/** [apps] für den aktuellen Namen einer App; fehlt sie, steht der gespeicherte da. */
@Composable
internal fun actionText(action: Action, apps: List<AppEntry>): String = when (action) {
    is Action.Switch -> stringResource(if (action.on) R.string.routine_a_on else R.string.routine_a_off, switchText(action.what))
    is Action.MediaVolume -> stringResource(R.string.routine_a_volume, action.percent)
    is Action.OpenApp -> stringResource(R.string.routine_a_open, apps.firstOrNull { it.key == action.appKey }?.label ?: action.label)
    is Action.SetAlarm -> stringResource(R.string.routine_a_alarm, timeText(action.minutes)) +
        (action.label?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
}

@Composable
internal fun resultText(result: RunResult): String {
    val at = if (result.at.toLocalDate() == LocalDate.now()) timeText(result.at.hour * 60 + result.at.minute)
    else result.at.format(DateTimeFormatter.ofPattern("dd.MM."))
    val what = stringResource(
        when (result.outcome) {
            RunOutcome.OK -> R.string.routine_r_ok
            RunOutcome.NO_SHIZUKU -> R.string.routine_r_no_shizuku
            RunOutcome.APP_MISSING -> R.string.routine_r_app_missing
            RunOutcome.CONDITIONS_NOT_MET -> R.string.routine_r_conditions
            RunOutcome.FAILED -> R.string.routine_r_failed
            RunOutcome.NOT_DEFAULT_LAUNCHER -> R.string.routine_r_not_launcher
        }
    )
    return stringResource(R.string.routine_r_last, at, what)
}

@Composable
internal fun problemText(problem: RoutineProblem): String = stringResource(
    when (problem) {
        RoutineProblem.NO_ACTIONS -> R.string.routine_p_no_actions
        RoutineProblem.INVALID_TIME -> R.string.routine_p_time
        RoutineProblem.INVALID_PERCENT -> R.string.routine_p_percent
        RoutineProblem.NO_DAYS -> R.string.routine_p_days
        RoutineProblem.TRIGGERS_ITSELF -> R.string.routine_p_itself
    }
)

// ---------- Bausteine ----------

/** Karte auf dunklem Grund, wie die Zeilen der anderen Fenster. */
@Composable
internal fun RoutineCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(onClick = onClick, pressedScale = 0.98f) else Modifier)
            .clip(RoundedCornerShape(18.dp))
            .background(RoutineInk.copy(alpha = 0.06f))
            .padding(14.dp)
    ) { content() }
}

/** Knopf für den dunklen Grund: gefüllt = Creme mit Tinte. */
@Composable
internal fun RoutineButton(label: String, modifier: Modifier = Modifier, filled: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val ink = if (enabled) RoutineInk else RoutineInk.copy(alpha = 0.35f)
    BasicText(
        label,
        style = SlabType.SmallBold.copy(color = if (filled && enabled) SlabColors.Black else ink),
        modifier = modifier
            .then(if (enabled) Modifier.pressable(onClick = onClick, pressedScale = 0.94f) else Modifier)
            .clip(shape)
            .background(if (filled && enabled) RoutineInk else Color.Transparent)
            .border(1.6.dp, ink, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

/** Auswahl als Chips, umbrechend. [color] füllt die gewählten. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> RoutineChips(
    options: List<T>,
    selected: (T) -> Boolean,
    label: @Composable (T) -> String,
    color: Color,
    onSelect: (T) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val on = selected(option)
            val shape = RoundedCornerShape(14.dp)
            BasicText(
                label(option),
                style = SlabType.SmallBold.copy(color = if (on) SlabColors.Black else RoutineInk),
                modifier = Modifier
                    .pressable(onClick = { onSelect(option) }, pressedScale = 0.95f)
                    .clip(shape)
                    .background(if (on) color else Color.Transparent)
                    .border(1.5.dp, if (on) color else RoutineInk.copy(alpha = 0.4f), shape)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, onStep: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(label, style = SlabType.Small.copy(color = RoutineInk.copy(alpha = 0.6f)))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleButton(Icons.Rounded.Remove, { onStep(-1) }, RoutineInk, size = 40.dp)
            BasicText(value, style = SlabType.Headline.copy(color = RoutineInk), modifier = Modifier.padding(horizontal = 10.dp))
            CircleButton(Icons.Rounded.Add, { onStep(1) }, RoutineInk, size = 40.dp)
        }
    }
}

/** Uhrzeit mit Stunde (±1) und Minute (±5). Immer 24-h-Ziffern: so bleibt es eindeutig. */
@Composable
internal fun TimeStepper(minutes: Int, onChange: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Stepper(stringResource(R.string.routine_hour), "%02d".format(minutes / 60)) { onChange(Math.floorMod(minutes + it * 60, 1_440)) }
        Stepper(stringResource(R.string.routine_minute), "%02d".format(minutes % 60)) {
            onChange(minutes / 60 * 60 + Math.floorMod(minutes % 60 + it * 5, 60))
        }
    }
}

/** Prozent in Schritten von [step], begrenzt auf [range]. */
@Composable
internal fun PercentStepper(percent: Int, range: IntRange, step: Int = 5, onChange: (Int) -> Unit) {
    Stepper(stringResource(R.string.routine_percent), "$percent %") { onChange((percent + it * step).coerceIn(range)) }
}

/** Wochentage einzeln an/aus, dazu Kurzwahl täglich / werktags / Wochenende. */
@Composable
internal fun DayPicker(days: Set<DayOfWeek>, color: Color, onChange: (Set<DayOfWeek>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RoutineChips(DayOfWeek.entries, { it in days }, { dayShort(it) }, color) { day ->
            onChange(if (day in days) days - day else days + day)
        }
        RoutineChips(listOf(EveryDay, Workdays, Weekend), { it == days }, { daysText(it) }, color) { onChange(it) }
    }
}
