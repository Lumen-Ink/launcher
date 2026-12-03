package app.lumen.launcher.ui.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdleGateTest {

    private val gate = IdleGate(30_000)

    @Test
    fun idleAfterTimeoutWithoutTouch() {
        gate.activity(100_000)
        assertFalse(gate.isIdle(129_999))
        assertTrue(gate.isIdle(130_000))
    }

    @Test
    fun touchRestartsTheTimeout() {
        gate.activity(100_000)
        gate.activity(120_000)
        assertFalse(gate.isIdle(149_999))
        assertTrue(gate.isIdle(150_000))
    }

    @Test
    fun wakesOnlyWhenLeavingIdle() {
        gate.activity(100_000)
        val first = gate.wakeups.value
        repeat(100) { gate.activity(100_000L + it * 16) } // Wischen weckt niemanden erneut
        assertEquals(first, gate.wakeups.value)
        gate.activity(200_000)
        assertEquals(first + 1, gate.wakeups.value)
    }
}
