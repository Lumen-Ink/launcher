package app.lumen.launcher.routines

import java.time.DayOfWeek
import java.time.LocalDateTime

/*
 * Datenmodell der Routinen (F1): Wenn <ein Auslöser> und nur wenn <alle Bedingungen> → <Aktionen nacheinander>.
 * Bewusst ohne Android: Liste und Editor (UI) und die Ausführung (system/Routines.kt) bauen beide darauf auf,
 * und alles hier ist mit einfachen Unit-Tests prüfbar. Texte für die Anzeige gehören in die UI (strings.xml).
 */

/** Alle Wochentage – Standard, wenn nichts eingeschränkt ist. */
val EveryDay: Set<DayOfWeek> = DayOfWeek.entries.toSet()

/** Minuten seit Mitternacht, 0 bis 1439. */
private fun Int.isMinuteOfDay() = this in 0..1_439

data class Routine(
    val id: Long,
    /** Vom Nutzer vergeben; leer = die UI beschreibt die Routine aus Auslöser und Aktionen. */
    val name: String = "",
    val trigger: Trigger,
    /** Alle müssen zutreffen. Leer = keine Einschränkung. */
    val conditions: List<Condition> = emptyList(),
    /** Laufen in dieser Reihenfolge. */
    val actions: List<Action>,
    val enabled: Boolean = true,
)

/** Genau ein Auslöser pro Routine. */
sealed interface Trigger {
    /** Zu einer Uhrzeit an den gewählten Tagen. */
    data class Time(val minutes: Int, val days: Set<DayOfWeek> = EveryDay) : Trigger
    data object ChargeOn : Trigger
    data object ChargeOff : Trigger
    /** Akku fällt unter [percent] (Wechsel von „darüber“ nach „darunter“). */
    data class BatteryBelow(val percent: Int) : Trigger
    /** [ssid] = nur dieses Netz, null = irgendein WLAN. */
    data class WifiConnected(val ssid: String? = null) : Trigger
    data class WifiDisconnected(val ssid: String? = null) : Trigger
    /** [address] = nur dieses Gerät, null = irgendein Gerät. [name] nur zur Anzeige. */
    data class BluetoothConnected(val address: String? = null, val name: String? = null) : Trigger
}

/** Zusätzliche Bedingungen, geprüft im Moment des Auslösens. */
sealed interface Condition {
    /** Von–bis in Minuten seit Mitternacht; darf über Mitternacht gehen (22:00–06:00). Ende exklusiv. */
    data class TimeWindow(val from: Int, val to: Int) : Condition
    data class Weekdays(val days: Set<DayOfWeek>) : Condition
    /** [below] = true: Akku unter [percent], sonst mindestens [percent]. */
    data class Battery(val below: Boolean, val percent: Int) : Condition
    data class Charging(val charging: Boolean) : Condition
    data class Wifi(val connected: Boolean) : Condition
}

/** Was eine Routine tut. */
sealed interface Action {
    /** Systemschalter; braucht Shizuku. */
    data class Switch(val what: RoutineSwitch, val on: Boolean) : Action
    /** Medienlautstärke in Prozent, ohne Shizuku. */
    data class MediaVolume(val percent: Int) : Action
    /** [appKey] = AppEntry.key; [label] als Anzeige, falls die App inzwischen fehlt. */
    data class OpenApp(val appKey: String, val label: String) : Action
    /** Wecker in der Uhr-App stellen (AlarmClock.ACTION_SET_ALARM). */
    data class SetAlarm(val minutes: Int, val label: String? = null) : Action
}

/** Schalter, die eine Routine umlegen kann. Zuordnung zu SystemAction macht die Ausführung. */
enum class RoutineSwitch { WIFI, BLUETOOTH, DATA, DARK, DND, HOTSPOT }

val Action.needsShizuku: Boolean get() = this is Action.Switch

val Routine.needsShizuku: Boolean get() = actions.any { it.needsShizuku }

/** Ergebnis des letzten Laufs einer Routine (nur im Arbeitsspeicher). */
data class RunResult(val at: LocalDateTime, val outcome: RunOutcome)

enum class RunOutcome {
    OK,
    /** Mindestens eine Aktion braucht Shizuku, und Shizuku lief nicht. */
    NO_SHIZUKU,
    /** Die zu öffnende App ist nicht mehr installiert. */
    APP_MISSING,
    /** Ausgelöst, aber eine Bedingung traf nicht zu – nichts getan. */
    CONDITIONS_NOT_MET,
    /** App/Wecker aus dem Hintergrund nur als Standard-Launcher. */
    NOT_DEFAULT_LAUNCHER,
    FAILED,
}

// ---------- Prüfen beim Speichern ----------

/** Gründe, warum eine Routine so nicht gespeichert werden kann. Leer = in Ordnung. */
enum class RoutineProblem {
    NO_ACTIONS,
    INVALID_TIME,
    INVALID_PERCENT,
    NO_DAYS,
    /** Die Routine schaltet genau das, was sie auslöst (z. B. „WLAN getrennt → WLAN aus“) – das kann sich endlos gegenseitig auslösen. */
    TRIGGERS_ITSELF,
}

fun Routine.problems(): Set<RoutineProblem> = buildSet {
    if (actions.isEmpty()) add(RoutineProblem.NO_ACTIONS)

    when (val t = trigger) {
        is Trigger.Time -> {
            if (!t.minutes.isMinuteOfDay()) add(RoutineProblem.INVALID_TIME)
            if (t.days.isEmpty()) add(RoutineProblem.NO_DAYS)
        }
        is Trigger.BatteryBelow -> if (t.percent !in 1..99) add(RoutineProblem.INVALID_PERCENT)
        else -> Unit
    }
    conditions.forEach { c ->
        when (c) {
            is Condition.TimeWindow -> if (!c.from.isMinuteOfDay() || !c.to.isMinuteOfDay()) add(RoutineProblem.INVALID_TIME)
            is Condition.Weekdays -> if (c.days.isEmpty()) add(RoutineProblem.NO_DAYS)
            is Condition.Battery -> if (c.percent !in 1..99) add(RoutineProblem.INVALID_PERCENT)
            is Condition.Charging, is Condition.Wifi -> Unit
        }
    }
    actions.forEach { a ->
        when (a) {
            is Action.MediaVolume -> if (a.percent !in 0..100) add(RoutineProblem.INVALID_PERCENT)
            is Action.SetAlarm -> if (!a.minutes.isMinuteOfDay()) add(RoutineProblem.INVALID_TIME)
            is Action.Switch, is Action.OpenApp -> Unit
        }
    }

    val switched = actions.filterIsInstance<Action.Switch>().mapTo(HashSet()) { it.what }
    val selfTriggering = when (trigger) {
        is Trigger.WifiConnected, is Trigger.WifiDisconnected -> RoutineSwitch.WIFI in switched
        is Trigger.BluetoothConnected -> RoutineSwitch.BLUETOOTH in switched
        else -> false
    }
    if (selfTriggering) add(RoutineProblem.TRIGGERS_ITSELF)
}

// ---------- Bedingungen auswerten ----------

/** Momentaufnahme des Geräts beim Auslösen. Die Ausführung füllt sie, Tests bauen sie direkt. */
data class DeviceSnapshot(
    val now: LocalDateTime,
    val batteryPercent: Int,
    val charging: Boolean,
    val wifiConnected: Boolean,
)

fun Condition.holds(device: DeviceSnapshot): Boolean = when (this) {
    is Condition.TimeWindow -> {
        val m = device.now.hour * 60 + device.now.minute
        when {
            from == to -> true // ganzer Tag
            from < to -> m in from until to
            else -> m >= from || m < to // über Mitternacht
        }
    }
    is Condition.Weekdays -> device.now.dayOfWeek in days
    is Condition.Battery -> if (below) device.batteryPercent < percent else device.batteryPercent >= percent
    is Condition.Charging -> device.charging == charging
    is Condition.Wifi -> device.wifiConnected == connected
}

/** true, wenn alle Bedingungen zutreffen (auch bei keiner). */
fun Routine.conditionsHold(device: DeviceSnapshot): Boolean = conditions.all { it.holds(device) }
