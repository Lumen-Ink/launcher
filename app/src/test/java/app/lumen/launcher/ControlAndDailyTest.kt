package app.lumen.launcher

import app.lumen.launcher.data.Habit
import app.lumen.launcher.data.HolidayMode
import app.lumen.launcher.shizuku.PowerKeyState
import app.lumen.launcher.shizuku.PowerKeyStep
import app.lumen.launcher.ui.components.running
import app.lumen.launcher.ui.components.status
import app.lumen.launcher.ui.control.CloseRules
import app.lumen.launcher.ui.control.ControlTile
import app.lumen.launcher.ui.control.TileArea
import app.lumen.launcher.ui.control.TileLayout
import app.lumen.launcher.ui.nextShown
import app.lumen.launcher.ui.theme.AccentSet
import app.lumen.launcher.ui.theme.AccentSets
import app.lumen.launcher.ui.theme.Seasons
import app.lumen.launcher.ui.theme.Winter
import app.lumen.launcher.ui.windows.WindowPull
import app.lumen.launcher.ui.windows.activityLevel
import app.lumen.launcher.ui.windows.activityStart
import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlAndDailyTest {
    private val all: (ControlTile) -> Boolean = { true }

    private fun TileLayout.assertComplete() {
        val tiles = TileArea.entries.flatMap { this[it] }
        assertEquals("keine Kachel doppelt", tiles.size, tiles.toSet().size)
        assertEquals("keine Kachel verloren", ControlTile.entries.toSet(), tiles.toSet())
    }

    @Test fun layoutSurvivesSaving() {
        val moved = TileLayout.Default.move(ControlTile.NOTES, TileArea.TOP, 0, all).move(ControlTile.TORCH, TileArea.HIDDEN, 0, all)
        assertEquals(moved, TileLayout.decode(moved.encode()))
        assertEquals(ControlTile.NOTES, moved[TileArea.TOP].first())
        assertEquals(listOf(ControlTile.TORCH), moved[TileArea.HIDDEN])
    }

    @Test fun brokenOrOldLayoutIsRepaired() {
        TileLayout.decode(null).assertComplete()
        TileLayout.decode("").assertComplete()
        val odd = TileLayout.decode("TOP:WIFI,GIBTESNICHT,WIFI;QUATSCH:TORCH;MORE:WIFI,NOTES")
        odd.assertComplete()
        assertEquals(ControlTile.WIFI, odd[TileArea.TOP].first())
        assertEquals(ControlTile.NOTES, odd[TileArea.MORE].first())
    }

    @Test fun randomMovesNeverLoseTiles() {
        val random = Random(7)
        var layout = TileLayout.Default
        repeat(3_000) {
            val off = ControlTile.entries.filterTo(HashSet()) { random.nextInt(4) == 0 }
            layout = layout.move(ControlTile.entries.random(random), TileArea.entries.random(random), random.nextInt(-2, 30)) { it !in off }
            layout.assertComplete()
            assertTrue(layout == TileLayout.decode(layout.encode()))
        }
    }

    @Test fun moveUsesVisiblePositions() {
        // NOTES ist ausgeblendet (Funktion aus): Stelle 1 meint die zweite sichtbare Kachel.
        val visible: (ControlTile) -> Boolean = { it != ControlTile.NOTES }
        val more = TileLayout.Default[TileArea.MORE].filter(visible)
        val moved = TileLayout.Default.move(ControlTile.MONITOR, TileArea.MORE, 1, visible)
        assertEquals(ControlTile.MONITOR, moved[TileArea.MORE].filter(visible)[1])
        assertEquals(more[0], moved[TileArea.MORE].filter(visible)[0])
        moved.assertComplete()
    }

    @Test fun topHasALimit() {
        var layout = TileLayout.Default
        ControlTile.entries.filterNot { it.isSwitch }.forEach { layout = layout.move(it, TileArea.TOP, 99, all) }
        assertEquals(TileLayout.MAX_TOP, layout[TileArea.TOP].size)
        assertSame(layout, layout.move(layout[TileArea.MORE].first(), TileArea.TOP, 0, all))
        // Innerhalb des vollen Bereichs lässt sich weiter sortieren.
        val last = layout[TileArea.TOP].last()
        assertEquals(last, layout.move(last, TileArea.TOP, 0, all)[TileArea.TOP].first())
    }

    @Test fun streaks() {
        val today = LocalDate.of(2026, 3, 1)
        fun habit(vararg back: Long) = Habit(1, "x", back.map { today.toEpochDay() - it }.toSet())
        assertEquals(0, habit().streak(today))
        assertEquals(1, habit(0).streak(today))
        assertEquals("heute noch offen bricht nichts", 2, habit(1, 2).streak(today))
        assertEquals("über den Monatswechsel", 4, habit(0, 1, 2, 3).streak(today))
        assertEquals("Lücke gestern", 1, habit(0, 2, 3).streak(today))
        assertEquals("vorgestern ist zu lange her", 0, habit(2, 3).streak(today))
    }

    @Test fun scrollingDoesNotCloseTheControls() {
        assertFalse("normaler Wisch", CloseRules.strong(-2_600f, -300f))
        assertFalse("schnell, aber kurz", CloseRules.strong(-7_000f, -150f))
        assertFalse("lang, aber langsam", CloseRules.strong(-1_500f, -500f))
        assertFalse("nach unten", CloseRules.strong(7_000f, 0f))
        assertTrue("lang und sehr schnell", CloseRules.strong(-5_500f, -400f))
        assertFalse("nur etwas geschoben", CloseRules.pushed(-600f, 0.85f))
        assertTrue("weit geschoben", CloseRules.pushed(0f, 0.7f))
        assertTrue("mit Schwung geschoben", CloseRules.pushed(-3_000f, 0.85f))
    }

    @Test fun winterRunsThroughByItself() {
        val own = AccentSets.all.first()
        fun auto(y: Int, m: Int, d: Int, chosen: AccentSet = own) = Winter.resolve(HolidayMode.AUTO, LocalDate.of(y, m, d), chosen).look
        assertEquals("vor dem 1. Advent", own.look, auto(2026, 11, 28))
        assertEquals("christmas:ADVENT_1", auto(2026, 11, 29))
        assertEquals("christmas:DAYS", auto(2026, 12, 26))
        assertEquals("ski", auto(2026, 12, 27))
        assertEquals("ski", auto(2027, 1, 1))
        assertEquals("ski", auto(2028, 2, 29))
        assertEquals(own.look, auto(2027, 3, 1))
        assertEquals("selbst gewähltes Silvester bleibt", "newyear", auto(2026, 12, 31, Seasons.newYear.set))
        assertEquals("ski", Winter.resolve(HolidayMode.SKI, LocalDate.of(2026, 12, 24), own).look)
        assertEquals("christmas", Winter.resolve(HolidayMode.ON, LocalDate.of(2027, 7, 1), own).look)
        assertEquals(own.look, Winter.resolve(HolidayMode.OFF, LocalDate.of(2026, 12, 24), own).look)
    }

    @Test fun pagesSwipeAway() {
        assertTrue("schnell zurück", WindowPull.closes(-1_200f, 0.9f))
        assertTrue("weit zurück", WindowPull.closes(0f, 0.6f))
        assertFalse("nur angetippt", WindowPull.closes(-50f, 0.97f))
        assertFalse("wieder aufgeschoben", WindowPull.closes(900f, 0.6f))
        assertTrue(WindowPull.opens(800f, 0.05f))
        assertTrue(WindowPull.opens(0f, 0.3f))
        assertFalse(WindowPull.opens(0f, 0.1f))
        assertFalse("zurückgezogen", WindowPull.opens(-800f, 0.5f))
    }

    @Test fun standbyCardShowsEveryStepButNeverTooEarly() {
        fun start(step: PowerKeyStep, attempt: Int = 1) = PowerKeyState.Starting(step, attempt)
        // Sofort fertig: trotzdem alle Schritte der Reihe nach
        var shown: PowerKeyState = start(PowerKeyStep.HELPER)
        val seen = mutableListOf(shown)
        while (shown != PowerKeyState.On) { shown = nextShown(shown, PowerKeyState.On, true); seen += shown }
        assertEquals(PowerKeyStep.entries.map { start(it) } + PowerKeyState.On, seen)
        // Noch nicht fertig: bleibt stehen, auch wenn vom letzten Mal noch "Aus" gilt
        val first = start(PowerKeyStep.HELPER)
        assertEquals(first, nextShown(first, first, true))
        assertEquals(first, nextShown(first, PowerKeyState.Off, true))
        assertEquals(start(PowerKeyStep.HELPER, 2), nextShown(start(PowerKeyStep.ARM), start(PowerKeyStep.CHECK, 2), true))
        val failed = PowerKeyState.Failed("x")
        assertEquals(failed, nextShown(first, failed, true))
        assertEquals(PowerKeyState.Stopping, nextShown(PowerKeyState.Stopping, PowerKeyState.On, false))
        assertEquals(PowerKeyState.Off, nextShown(PowerKeyState.Stopping, PowerKeyState.Off, false))
    }

    @Test fun lockAnimationShowsWhatReallyHappens() {
        assertTrue(PowerKeyState.On.running)
        assertTrue(PowerKeyState.Starting(PowerKeyStep.HELPER).running)
        for (state in listOf(PowerKeyState.Off, PowerKeyState.Waiting, PowerKeyState.Stopping, PowerKeyState.Failed("Kein Helfer"))) {
            assertFalse(state.running)
        }
        assertTrue(PowerKeyState.Waiting.status().startsWith("Deaktiviert"))
        assertTrue(PowerKeyState.Failed("Kein Helfer").status().contains("Kein Helfer"))
    }

    @Test fun activityCalendar() {
        assertEquals(0, activityLevel(0, 3))
        assertEquals(0, activityLevel(0, 0))
        assertEquals("ein Ziel von vielen ist sichtbar", 1, activityLevel(1, 20))
        assertEquals(2, activityLevel(1, 2))
        assertEquals(4, activityLevel(3, 3))
        // An jedem Wochentag: links ein Montag, und heute steht in der letzten der 53 Spalten
        for (i in 0L..400L) {
            val today = LocalDate.of(2027, 12, 25).plusDays(i)
            val start = activityStart(today)
            assertEquals(java.time.DayOfWeek.MONDAY, start.dayOfWeek)
            assertEquals(52L, (today.toEpochDay() - start.toEpochDay()) / 7)
        }
    }
}
