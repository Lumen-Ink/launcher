package app.lumen.launcher.ui.windows

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lumen.launcher.R
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.system.Note
import app.lumen.launcher.system.NoteAction
import app.lumen.launcher.system.NoteSendResult
import app.lumen.launcher.system.Notes
import app.lumen.launcher.system.ReplyGate
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Ink = SlabColors.Cream

/** So lange bleiben die Knöpfe nach dem Senden gesperrt – die App aktualisiert ihre Mitteilung selbst. */
private const val SENT_LOCK_MS = 4_000L

/**
 * Was beim Antworten gerade offen ist. Antworttexte bleiben nur hier im Arbeitsspeicher und
 * verschwinden mit dem Fenster; nichts wird gespeichert oder protokolliert.
 */
@Stable
class NoteReplyState(private val scope: CoroutineScope) {
    /** Mitteilung und Beschriftung des Knopfs, dessen Eingabefeld offen ist. */
    var open by mutableStateOf<Pair<String, String>?>(null)
        private set
    private val gate = ReplyGate()
    val drafts = mutableStateMapOf<String, String>()
    /** Gerade unterwegs oder eben gesendet: kein zweites Mal auslösen. */
    val busy = mutableStateMapOf<String, Boolean>()
    val status = mutableStateMapOf<String, Int>()

    /** Öffnet das Feld. [locked] = die App ist gesperrt, der Aufrufer hat gerade entsperrt. */
    fun openField(key: String, title: String, locked: Boolean) {
        gate.revoke()
        if (locked) gate.grant(key)
        status.remove(key)
        open = key to title
    }

    fun close() {
        gate.revoke()
        open = null
    }

    fun needsUnlock(locked: Boolean, key: String) = gate.needsUnlock(locked, key)

    /** Lumen verlassen, Bildschirm aus oder Fenster zu: Feld schließen, Entwürfe gesperrter Apps verwerfen. */
    fun leave(unlockedNotes: Set<String>) {
        close()
        val kept = ReplyGate.keptDrafts(drafts, unlockedNotes)
        drafts.keys.retainAll(kept.keys)
    }

    fun send(context: android.content.Context, note: Note, index: Int, action: NoteAction, text: String?, onSent: () -> Unit) {
        val key = note.key
        if (busy[key] == true) return
        busy[key] = true
        status.remove(key)
        scope.launch {
            try {
                when (Notes.send(context, key, index, text, action.title)) {
                    NoteSendResult.OK -> {
                        onSent()
                        if (text != null) {
                            drafts.remove(key)
                            if (open?.first == key) close()
                        }
                        status[key] = if (text != null) R.string.note_sent else R.string.note_done
                        delay(SENT_LOCK_MS)
                        status.remove(key)
                    }
                    // Die Mitteilung ist weg und mit ihr die Zeile – deshalb als Hinweis.
                    NoteSendResult.GONE -> {
                        if (open?.first == key) close()
                        Toast.makeText(context, R.string.note_gone, Toast.LENGTH_SHORT).show()
                    }
                    NoteSendResult.CHANGED -> {
                        close() // die neuen Knöpfe stehen schon da, der Entwurf bleibt
                        status[key] = R.string.note_changed
                    }
                    NoteSendResult.TEXT_REQUIRED -> status[key] = R.string.note_text_required
                    NoteSendResult.FAILED -> status[key] = R.string.note_failed
                }
            } finally {
                busy.remove(key)
            }
        }
    }
}

/**
 * Knöpfe einer Mitteilung und, wenn nötig, das Antwortfeld. Liegt unter der Karte und nicht darin:
 * Sonst würde das Markieren im Textfeld die Mitteilung zur Seite wischen.
 *
 * @param locked gesperrte App: vor jedem Auslösen erst [onUnlock].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteActionBar(note: Note, state: NoteReplyState, locked: Boolean, onUnlock: (() -> Unit) -> Unit) {
    if (note.actions.isEmpty()) return
    val context = LocalContext.current
    val view = LocalView.current
    val key = note.key
    val busy = state.busy[key] == true
    // Über die Beschriftung statt die Nummer: Die Knöpfe können sich unter dem Feld ändern.
    val openTitle = state.open?.takeIf { it.first == key }?.second
    val openIndex = note.actions.indexOfFirst { it.title == openTitle && it.needsText }
    // Fragt nur, wenn nicht gerade das Feld dieser Mitteilung entsperrt offen ist.
    fun guarded(then: () -> Unit) = if (state.needsUnlock(locked, key)) onUnlock(then) else then()

    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            note.actions.forEachIndexed { i, action ->
                Chip(action.title, selected = i == openIndex, enabled = !busy, opensApp = action.opensApp) {
                    when {
                        i == openIndex -> state.close()
                        action.needsText -> guarded { state.openField(key, action.title, locked) }
                        else -> guarded { state.send(context, note, i, action, null) { Haptics.tick(view) } }
                    }
                }
            }
        }
        if (openIndex >= 0) {
            val action = note.actions[openIndex]
            val draft = state.drafts[key].orEmpty()
            val valid = draft.isNotBlank() && (action.freeText || draft in action.choices)
            // Auch das Senden geht durch die Sperre: Senden-Knopf und Tastatur rufen dasselbe.
            val send = { if (valid) guarded { state.send(context, note, openIndex, action, draft) { Haptics.threshold(view) } } }
            // Vorschläge füllen nur das Feld; gesendet wird erst mit dem Senden-Knopf.
            if (action.choices.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    action.choices.forEach { choice -> Chip(choice, selected = choice == draft, enabled = !busy) { state.drafts[key] = choice } }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (action.freeText) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    val shape = RoundedCornerShape(14.dp)
                    BasicTextField(
                        value = draft,
                        onValueChange = { state.drafts[key] = it },
                        textStyle = SlabType.Body.copy(color = Ink),
                        cursorBrush = SolidColor(Ink),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send() }),
                        modifier = Modifier.weight(1f).focusRequester(focus).clip(shape).border(1.5.dp, Ink.copy(alpha = 0.5f), shape).padding(12.dp),
                        decorationBox = { inner ->
                            if (draft.isEmpty()) BasicText(action.hint ?: stringResource(R.string.note_reply_hint), style = SlabType.Body.copy(color = Ink.copy(alpha = 0.45f)))
                            inner()
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                } else {
                    Spacer(Modifier.weight(1f))
                }
                CircleButton(
                    Icons.AutoMirrored.Rounded.Send, { if (!busy) send() }, Ink,
                    filled = if (valid && !busy) Ink else null,
                    iconTint = if (valid && !busy) SlabColors.Black else Ink.copy(alpha = 0.4f),
                )
                Spacer(Modifier.width(8.dp))
                CircleButton(Icons.Rounded.Close, { state.close() }, Ink)
            }
        }
        state.status[key]?.let { BasicText(stringResource(it), style = SlabType.Small.copy(color = Ink.copy(alpha = 0.7f))) }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, enabled: Boolean, opensApp: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val ink = if (selected) SlabColors.Black else Ink.copy(alpha = if (enabled) 1f else 0.4f)
    Row(
        Modifier
            .pressable(onClick = { if (enabled) onClick() }, pressedScale = 0.95f)
            .clip(shape)
            .background(if (selected) Ink else Color.Transparent)
            .border(1.5.dp, Ink.copy(alpha = if (selected) 1f else 0.35f), shape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(text, style = SlabType.SmallBold.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (opensApp) {
            Spacer(Modifier.width(6.dp))
            SlabIcon(Icons.AutoMirrored.Rounded.OpenInNew, ink, size = 13.dp)
        }
    }
}

/** Zurück schließt zuerst das Antwortfeld (die Tastatur schließt Android davor selbst). */
@Composable
internal fun NoteReplyBack(state: NoteReplyState) {
    BackHandler(enabled = state.open != null) { state.close() }
}

/**
 * Beendet das Antworten, sobald Lumen nicht mehr zu sehen ist (andere App, Home, Bildschirm aus) oder
 * das Fenster zugeht. Der Geräte-PIN-Dialog stoppt Lumen ebenfalls; die Entsperrung kommt erst danach.
 */
@Composable
internal fun NoteReplyGuard(state: NoteReplyState, notes: List<Note>, isLocked: (Note) -> Boolean) {
    val unlocked by rememberUpdatedState { notes.filterNot(isLocked).mapTo(HashSet()) { it.key } as Set<String> }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, state) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) state.leave(unlocked()) }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            state.leave(unlocked())
        }
    }
    // Beim Zuschieben bleibt der Inhalt noch bis zum Ende der Bewegung bestehen.
    val windowOpen = LocalWindowOpen.current
    LaunchedEffect(windowOpen) { if (!windowOpen) state.leave(unlocked()) }
}

/**
 * Hält den Inhalt über der Tastatur. Anders als imePadding zählt nur, was die Tastatur wirklich
 * verdeckt: Die Platte von oben endet schon ein Stück über dem unteren Rand.
 */
@Composable
internal fun Modifier.aboveKeyboard(): Modifier {
    val view = LocalView.current
    val ime = WindowInsets.ime
    var gap by remember { mutableIntStateOf(0) }
    return onGloballyPositioned {
        gap = (view.rootView.height - (it.positionInWindow().y + it.size.height)).roundToInt().coerceAtLeast(0)
    }.layout { measurable, constraints ->
        val pad = (ime.getBottom(this) - gap).coerceIn(0, constraints.maxHeight)
        val placeable = measurable.measure(constraints.copy(minHeight = (constraints.minHeight - pad).coerceAtLeast(0), maxHeight = constraints.maxHeight - pad))
        layout(placeable.width, placeable.height + pad) { placeable.place(0, 0) }
    }
}

/**
 * Solange geantwortet wird, schiebt Scrollen am Ende der Liste die Platte nicht zu – der Entwurf wäre weg.
 * Zuschieben am Griff oder Kopf geht weiter.
 */
internal fun keepOpenWhileReplying(state: NoteReplyState) = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (state.open != null && available.y < 0f) Offset(0f, available.y) else Offset.Zero
}
