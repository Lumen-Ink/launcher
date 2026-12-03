package app.lumen.launcher.routines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

class RoutineCodecTest {

    private fun roundTrip(r: Routine) = RoutineCodec.decode(RoutineCodec.encode(r))

    @Test
    fun everyTriggerSurvivesRoundTrip() {
        val triggers = listOf(
            Trigger.Time(22 * 60, setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)),
            Trigger.Time(7 * 60),
            Trigger.ChargeOn,
            Trigger.ChargeOff,
            Trigger.BatteryBelow(20),
            Trigger.WifiConnected(),
            Trigger.WifiConnected("Zuhause; \"5G\""),
            Trigger.WifiDisconnected("Büro"),
            Trigger.BluetoothConnected(),
            Trigger.BluetoothConnected("AA:BB:CC:DD:EE:FF", "Kopfhörer"),
        )
        triggers.forEach { t ->
            val r = Routine(id = 1, trigger = t, actions = listOf(Action.MediaVolume(30)))
            assertEquals(r, roundTrip(r))
        }
    }

    @Test
    fun conditionsAndActionsSurviveRoundTripInOrder() {
        val r = Routine(
            id = 1_733_000_000_000L,
            name = "Abends",
            trigger = Trigger.ChargeOn,
            conditions = listOf(
                Condition.TimeWindow(22 * 60, 6 * 60),
                Condition.Weekdays(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)),
                Condition.Battery(below = true, percent = 30),
                Condition.Charging(true),
                Condition.Wifi(false),
            ),
            actions = listOf(
                Action.Switch(RoutineSwitch.DND, true),
                Action.Switch(RoutineSwitch.HOTSPOT, false),
                Action.MediaVolume(0),
                Action.OpenApp("com.example/.Main#0", "Beispiel"),
                Action.SetAlarm(6 * 60 + 30, "Aufstehen"),
                Action.SetAlarm(7 * 60),
            ),
            enabled = false,
        )
        assertEquals(r, roundTrip(r))
    }

    @Test
    fun encodesVersionAndIsoWeekdays() {
        val map = RoutineCodec.encode(Routine(1, trigger = Trigger.Time(60, setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY)), actions = listOf(Action.MediaVolume(1))))
        assertEquals(2, map["v"])
        @Suppress("UNCHECKED_CAST")
        assertEquals(listOf(1, 7), (map["trigger"] as Map<String, Any?>)["days"])
        assertFalse(RoutineCodec.isLegacy(map))
    }

    @Test
    fun acceptsLongAndIntNumbersFromJson() {
        // org.json liefert kleine Zahlen als Int, große als Long – beides muss gehen.
        val map = mapOf<String, Any?>(
            "v" to 2, "id" to 5, "name" to "", "enabled" to true,
            "trigger" to mapOf("type" to "battery_below", "percent" to 15L),
            "conditions" to emptyList<Any?>(),
            "actions" to listOf(mapOf("type" to "media_volume", "percent" to 50L)),
        )
        assertEquals(Routine(5, trigger = Trigger.BatteryBelow(15), actions = listOf(Action.MediaVolume(50))), RoutineCodec.decode(map))
    }

    @Test
    fun takesOverLegacyEntries() {
        val old = mapOf<String, Any?>("id" to 42L, "trigger" to "TIME", "minutes" to 1_320, "action" to "DND_ON", "enabled" to false)
        assertTrue(RoutineCodec.isLegacy(old))
        assertEquals(
            Routine(42, trigger = Trigger.Time(1_320), actions = listOf(Action.Switch(RoutineSwitch.DND, true)), enabled = false),
            RoutineCodec.decode(old),
        )
        val battery = mapOf<String, Any?>("id" to 1L, "trigger" to "BATTERY_LOW", "minutes" to 0, "action" to "MEDIA_HALF", "enabled" to true)
        assertEquals(Routine(1, trigger = Trigger.BatteryBelow(LEGACY_LOW_BATTERY), actions = listOf(Action.MediaVolume(50))), RoutineCodec.decode(battery))
    }

    @Test
    fun legacyEntryWrittenAgainIsNewFormat() {
        val old = mapOf<String, Any?>("id" to 7L, "trigger" to "WIFI_OFF", "minutes" to 0, "action" to "DATA_ON", "enabled" to true)
        val migrated = RoutineCodec.decode(old)!!
        val written = RoutineCodec.encode(migrated)
        assertFalse(RoutineCodec.isLegacy(written))
        assertEquals(migrated, RoutineCodec.decode(written))
    }

    @Test
    fun mixedFileKeepsUnreadableEntriesWhenEditing() {
        val valid = RoutineCodec.encode(Routine(1, trigger = Trigger.ChargeOn, actions = listOf(Action.MediaVolume(20))))
        val unknown = mapOf<String, Any?>("v" to 3, "id" to 2L, "trigger" to mapOf("type" to "geofence"), "actions" to emptyList<Any?>())
        val broken = mapOf<String, Any?>("v" to 2, "id" to "kaputt")
        val unknownLegacy = mapOf<String, Any?>("id" to 4L, "trigger" to "NFC", "minutes" to 0, "action" to "DND_ON", "enabled" to true)
        val file = listOf(valid to "{valid}", unknown to "{\"v\":3,\"geofence\"}", broken to "{\"id\":\"kaputt\"}", unknownLegacy to "{\"trigger\":\"NFC\"}")

        val entries = file.map { (map, raw) -> RoutineCodec.read(map, raw) }
        assertEquals(1, RoutineCodec.known(entries).size)

        // Bearbeiten (neue Routine dazu, vorhandene ausschalten) lässt die unlesbaren unverändert stehen.
        val added = Routine(5, trigger = Trigger.ChargeOff, actions = listOf(Action.MediaVolume(0)))
        val edited = RoutineCodec.editKnown(entries) { list -> list.map { it.copy(enabled = false) } + added }
        assertEquals(listOf("{\"v\":3,\"geofence\"}", "{\"id\":\"kaputt\"}", "{\"trigger\":\"NFC\"}"),
            edited.filterIsInstance<StoredRoutine.Unknown>().map { it.raw })

        // Schreiben und wieder lesen: lesbare im neuen Format, unlesbare roh – nichts geht verloren.
        val reread = edited.map { e -> RoutineCodec.write(e)?.let { RoutineCodec.read(it, "") } ?: e }
        assertEquals(edited, reread)
        assertEquals(listOf(Routine(1, trigger = Trigger.ChargeOn, actions = listOf(Action.MediaVolume(20)), enabled = false), added),
            RoutineCodec.known(reread))
    }

    @Test
    fun unknownOrBrokenEntriesAreSkipped() {
        assertNull(RoutineCodec.decode(mapOf("id" to 1L, "trigger" to "UNBEKANNT", "minutes" to 0, "action" to "DND_ON", "enabled" to true)))
        assertNull(RoutineCodec.decode(mapOf("v" to 2, "id" to 1L, "trigger" to mapOf("type" to "geofence"), "actions" to emptyList<Any?>())))
        assertNull(RoutineCodec.decode(mapOf("v" to 2, "id" to 1L, "trigger" to mapOf("type" to "charge_on"), "actions" to listOf(mapOf("type" to "teleport")))))
        assertNull(RoutineCodec.decode(mapOf("v" to 2)))
    }
}
