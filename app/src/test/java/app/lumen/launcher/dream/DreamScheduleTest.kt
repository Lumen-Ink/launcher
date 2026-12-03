package app.lumen.launcher.dream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DreamScheduleTest {

    @Test
    fun nightFrom22To7() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 22, 23), (0..23).filter(::isNight))
    }

    @Test
    fun positionStaysInsideAndMovesEveryMinute() {
        var last = dreamPosition(29_000_000L)
        for (m in 29_000_001L..29_000_600L) {
            val p = dreamPosition(m)
            assertTrue(p.first in 0f..1f && p.second in 0f..1f)
            assertTrue("gleiche Stelle in Minute $m", abs(p.first - last.first) + abs(p.second - last.second) > 0.1f)
            last = p
        }
    }
}
