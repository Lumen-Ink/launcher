package app.lumen.launcher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyGateTest {
    @Test
    fun lockedNeedsUnlockUntilGrantedForThatNote() {
        val gate = ReplyGate()
        assertTrue(gate.needsUnlock(locked = true, key = "a"))
        gate.grant("a")
        assertFalse(gate.needsUnlock(locked = true, key = "a"))
        assertTrue(gate.needsUnlock(locked = true, key = "b"))
    }

    @Test
    fun leavingRevokesTheUnlock() {
        val gate = ReplyGate()
        gate.grant("a")
        gate.revoke()
        assertTrue(gate.needsUnlock(locked = true, key = "a"))
    }

    @Test
    fun unlockedAppsNeverAsk() {
        assertFalse(ReplyGate().needsUnlock(locked = false, key = "a"))
    }

    @Test
    fun onlyDraftsOfUnlockedAppsSurviveLeaving() {
        val drafts = mapOf("open" to "x", "locked" to "geheim", "gone" to "y")
        assertEquals(mapOf("open" to "x"), ReplyGate.keptDrafts(drafts, setOf("open")))
    }
}
