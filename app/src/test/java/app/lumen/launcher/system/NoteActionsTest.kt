package app.lumen.launcher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoteActionsTest {

    private val reply = NoteAction("Antworten", freeText = true)
    private val quick = NoteAction("Schnell", choices = listOf("Ja", "Nein"))
    private val read = NoteAction("Gelesen")
    private val all = listOf(reply, quick, read)

    @Test
    fun plainButtonNeedsNoText() {
        assertNull(checkNoteSend(all, 2, null, "Gelesen"))
    }

    @Test
    fun replyNeedsText() {
        assertEquals(NoteSendResult.TEXT_REQUIRED, checkNoteSend(all, 0, null, null))
        assertEquals(NoteSendResult.TEXT_REQUIRED, checkNoteSend(all, 0, "   ", null))
        assertNull(checkNoteSend(all, 0, "Bin gleich da", "Antworten"))
    }

    @Test
    fun choicesOnlyAcceptsOfferedAnswers() {
        assertNull(checkNoteSend(all, 1, "Ja", null))
        assertEquals(NoteSendResult.TEXT_REQUIRED, checkNoteSend(all, 1, "Vielleicht", null))
    }

    @Test
    fun staleNotification() {
        assertEquals(NoteSendResult.GONE, checkNoteSend(null, 0, "x", null))
        assertEquals(NoteSendResult.CHANGED, checkNoteSend(all, 3, null, null))
        assertEquals(NoteSendResult.CHANGED, checkNoteSend(all, 2, null, "Löschen"))
    }
}
