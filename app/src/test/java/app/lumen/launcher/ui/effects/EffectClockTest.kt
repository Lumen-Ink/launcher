package app.lumen.launcher.ui.effects

import org.junit.Assert.assertEquals
import org.junit.Test

class EffectClockTest {

    private val step = 33_333_333L

    @Test
    fun waitsUntilNextBoundary() {
        assertEquals(34L, effectWaitMillis(0, step))
        assertEquals(24L, effectWaitMillis(10_000_000, step))
        assertEquals("nie vor der Grenze aufwachen", 1L, effectWaitMillis(step - 1, step))
    }

    @Test
    fun layersStartedAtDifferentTimesWakeTogether() {
        fun wake(now: Long) = (now + effectWaitMillis(now, step) * 1_000_000) / 1_000_000
        // Beide wachen kurz nach derselben Grenze auf.
        assertEquals(true, kotlin.math.abs(wake(40_000_000) - wake(55_000_000)) <= 1)
    }
}
