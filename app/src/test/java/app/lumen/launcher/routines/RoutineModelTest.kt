package app.lumen.launcher.routines

import java.time.DayOfWeek
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineModelTest {
    private fun device(
        now: LocalDateTime = LocalDateTime.of(2026, 12, 1, 12, 0), // Dienstag
        battery: Int = 50,
        charging: Boolean = false,
        wifi: Boolean = true,
    ) = DeviceSnapshot(now, battery, charging, wifi)

    private fun routine(trigger: Trigger, vararg actions: Action, conditions: List<Condition> = emptyList()) =
        Routine(id = 1, trigger = trigger, conditions = conditions, actions = actions.toList())

    @Test fun validRoutineHasNoProblems() {
        val r = routine(Trigger.Time(7 * 60), Action.Switch(RoutineSwitch.DND, false), Action.MediaVolume(50))
        assertEquals(emptySet<RoutineProblem>(), r.problems())
    }

    @Test fun routineWithoutActionsIsRejected() {
        assertTrue(RoutineProblem.NO_ACTIONS in routine(Trigger.ChargeOn).problems())
    }

    @Test fun outOfRangeValuesAreRejected() {
        assertTrue(RoutineProblem.INVALID_TIME in routine(Trigger.Time(1_440), Action.MediaVolume(0)).problems())
        assertTrue(RoutineProblem.NO_DAYS in routine(Trigger.Time(60, emptySet()), Action.MediaVolume(0)).problems())
        assertTrue(RoutineProblem.INVALID_PERCENT in routine(Trigger.BatteryBelow(0), Action.MediaVolume(0)).problems())
        assertTrue(RoutineProblem.INVALID_PERCENT in routine(Trigger.ChargeOn, Action.MediaVolume(101)).problems())
        assertTrue(RoutineProblem.INVALID_TIME in routine(Trigger.ChargeOn, Action.SetAlarm(-1)).problems())
        assertTrue(
            RoutineProblem.INVALID_TIME in
                routine(Trigger.ChargeOn, Action.MediaVolume(0), conditions = listOf(Condition.TimeWindow(0, 2_000))).problems()
        )
    }

    @Test fun rulesThatTriggerThemselvesAreRejected() {
        val wifiLoop = routine(Trigger.WifiDisconnected(), Action.Switch(RoutineSwitch.WIFI, true))
        val btLoop = routine(Trigger.BluetoothConnected("AA:BB"), Action.Switch(RoutineSwitch.BLUETOOTH, false))
        val fine = routine(Trigger.WifiConnected(), Action.Switch(RoutineSwitch.HOTSPOT, false))
        assertTrue(RoutineProblem.TRIGGERS_ITSELF in wifiLoop.problems())
        assertTrue(RoutineProblem.TRIGGERS_ITSELF in btLoop.problems())
        assertFalse(RoutineProblem.TRIGGERS_ITSELF in fine.problems())
    }

    @Test fun timeWindowWorksAcrossMidnight() {
        val night = Condition.TimeWindow(22 * 60, 6 * 60)
        assertTrue(night.holds(device(now = LocalDateTime.of(2026, 12, 1, 23, 30))))
        assertTrue(night.holds(device(now = LocalDateTime.of(2026, 12, 1, 5, 59))))
        assertFalse(night.holds(device(now = LocalDateTime.of(2026, 12, 1, 6, 0))))
        assertFalse(night.holds(device(now = LocalDateTime.of(2026, 12, 1, 12, 0))))

        val day = Condition.TimeWindow(9 * 60, 17 * 60)
        assertTrue(day.holds(device(now = LocalDateTime.of(2026, 12, 1, 9, 0))))
        assertFalse(day.holds(device(now = LocalDateTime.of(2026, 12, 1, 17, 0))))
        assertTrue(Condition.TimeWindow(300, 300).holds(device()))
    }

    @Test fun allConditionsMustHold() {
        val r = routine(
            Trigger.ChargeOn, Action.Switch(RoutineSwitch.DARK, true),
            conditions = listOf(
                Condition.Weekdays(setOf(DayOfWeek.TUESDAY)),
                Condition.Battery(below = true, percent = 80),
                Condition.Wifi(connected = true),
            ),
        )
        assertTrue(r.conditionsHold(device()))
        assertFalse(r.conditionsHold(device(battery = 80)))
        assertFalse(r.conditionsHold(device(wifi = false)))
        assertFalse(r.conditionsHold(device(now = LocalDateTime.of(2026, 12, 2, 12, 0)))) // Mittwoch
        assertTrue(routine(Trigger.ChargeOn, Action.MediaVolume(0)).conditionsHold(device()))
        assertTrue(Condition.Charging(true).holds(device(charging = true)))
    }

    @Test fun shizukuIsOnlyNeededForSwitches() {
        assertTrue(routine(Trigger.ChargeOn, Action.MediaVolume(0), Action.Switch(RoutineSwitch.HOTSPOT, true)).needsShizuku)
        assertFalse(routine(Trigger.ChargeOn, Action.OpenApp("a/b#0", "App"), Action.SetAlarm(420)).needsShizuku)
    }

    @Test fun oldRulesAreTakenOver() {
        assertEquals(
            Routine(5, trigger = Trigger.Time(450), actions = listOf(Action.Switch(RoutineSwitch.DND, false)), enabled = false),
            legacyRoutine(5, "TIME", 450, "DND_OFF", enabled = false),
        )
        assertEquals(Trigger.BatteryBelow(LEGACY_LOW_BATTERY), legacyRoutine(1, "BATTERY_LOW", 0, "DARK_ON", true)?.trigger)
        assertEquals(listOf(Action.MediaVolume(50)), legacyRoutine(1, "CHARGE_ON", 0, "MEDIA_HALF", true)?.actions)
        assertEquals(listOf(Action.Switch(RoutineSwitch.DATA, true)), legacyRoutine(1, "WIFI_OFF", 0, "DATA_ON", true)?.actions)
        assertEquals(Trigger.Time(1_439), legacyRoutine(1, "TIME", 5_000, "DARK_ON", true)?.trigger)
    }

    @Test fun unknownOldRulesAreSkipped() {
        assertNull(legacyRoutine(1, "GIBTESNICHT", 0, "DARK_ON", true))
        assertNull(legacyRoutine(1, "CHARGE_ON", 0, "TORCH_ON", true))
        assertNull(legacyRoutine(1, "CHARGE_ON", 0, "DARK", true))
    }
}
