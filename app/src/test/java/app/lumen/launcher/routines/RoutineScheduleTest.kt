package app.lumen.launcher.routines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class RoutineScheduleTest {

    // Donnerstag
    private val now = LocalDateTime.of(2026, 12, 31, 22, 0, 30)

    @Test
    fun nextTimeEveryDay() {
        assertNull(nextRoutineTime(emptyList(), now))
        assertEquals(LocalDateTime.of(2026, 12, 31, 23, 15), nextRoutineTime(listOf(Trigger.Time(7 * 60), Trigger.Time(23 * 60 + 15)), now))
        assertEquals("gerade vorbei ist erst morgen dran", LocalDateTime.of(2027, 1, 1, 22, 0), nextRoutineTime(listOf(Trigger.Time(22 * 60)), now))
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 0), nextRoutineTime(listOf(Trigger.Time(0), Trigger.Time(22 * 60)), now))
    }

    @Test
    fun nextTimeRespectsWeekdays() {
        val monday = Trigger.Time(7 * 60, setOf(DayOfWeek.MONDAY))
        assertEquals(LocalDateTime.of(2027, 1, 4, 7, 0), nextRoutineTime(listOf(monday), now))
        // Heute Donnerstag, aber schon vorbei → nächster Donnerstag
        val thursday = Trigger.Time(21 * 60, setOf(DayOfWeek.THURSDAY))
        assertEquals(LocalDateTime.of(2027, 1, 7, 21, 0), nextRoutineTime(listOf(thursday), now))
    }

    @Test
    fun nextTimeIgnoresBrokenTriggers() {
        assertNull(nextRoutineTime(listOf(Trigger.Time(8 * 60, emptySet()), Trigger.Time(2_000)), now))
    }

    @Test
    fun firesOnlyOnMatchingMinuteAndDay() {
        val t = Trigger.Time(22 * 60, setOf(DayOfWeek.THURSDAY))
        assertTrue(t.firesAt(LocalDateTime.of(2026, 12, 31, 22, 0)))
        assertFalse(t.firesAt(LocalDateTime.of(2026, 12, 31, 22, 1)))
        assertFalse(t.firesAt(LocalDateTime.of(2027, 1, 1, 22, 0)))
    }

    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun timeInSpringGapRunsShiftedButStillMatches() {
        // 28.03.2027: 02:00 → 03:00, 02:30 gibt es nicht.
        val planned = LocalDateTime.of(2027, 3, 28, 2, 30)
        assertEquals(ZonedDateTime.of(2027, 3, 28, 3, 30, 0, 0, berlin).toInstant(), alarmInstant(planned, berlin))
        // Beim Wecken zählt die geplante Ortszeit → die Routine läuft (um 03:30).
        assertTrue(Trigger.Time(2 * 60 + 30).firesAt(planned))
        // Danach ist der nächste Termin erst am Folgetag.
        assertEquals(LocalDateTime.of(2027, 3, 29, 2, 30), nextRoutineTime(listOf(Trigger.Time(2 * 60 + 30)), LocalDateTime.of(2027, 3, 28, 3, 30)))
    }

    @Test
    fun repeatedHourInAutumnRunsOnce() {
        // 25.10.2026: 03:00 → 02:00, 02:30 gibt es zweimal.
        val planned = LocalDateTime.of(2026, 10, 25, 2, 30)
        val first = ZonedDateTime.ofLocal(planned, berlin, ZoneOffset.ofHours(2)).toInstant()
        assertEquals("das erste 02:30 (Sommerzeit)", first, alarmInstant(planned, berlin))
        // Nach dem Lauf (Ortszeit 02:30:01) liegt der nächste Termin am Folgetag – kein zweites Mal um 02:30 Winterzeit.
        assertEquals(LocalDateTime.of(2026, 10, 26, 2, 30), nextRoutineTime(listOf(Trigger.Time(2 * 60 + 30)), planned.plusSeconds(1)))
    }

    @Test
    fun batteryFiresOnlyWhenCrossingDown() {
        assertTrue(crossedBelow(20, 19, 20))
        assertFalse("erste Messung zählt nicht", crossedBelow(null, 10, 20))
        assertFalse("bleibt darunter", crossedBelow(19, 18, 20))
        assertFalse("lädt wieder", crossedBelow(19, 20, 20))
        assertFalse("noch darüber", crossedBelow(25, 21, 20))
        assertTrue("großer Sprung", crossedBelow(40, 5, 20))
    }
}
