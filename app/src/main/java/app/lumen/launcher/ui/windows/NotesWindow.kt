package app.lumen.launcher.ui.windows

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.data.Memo
import app.lumen.launcher.data.MemoItem
import app.lumen.launcher.data.MemoStore
import app.lumen.launcher.data.SearchIndex
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.components.topBarPadding
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.delay

private val Ink = SlabColors.Cream

@Composable
fun NotesWindow(onClose: () -> Unit, openId: Long? = null, onOpened: () -> Unit = {}) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { MemoStore.load(context) }
    val memos by MemoStore.memos.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<Memo?>(null) }
    var query by remember { mutableStateOf("") }
    val lastOpen = rememberLast(open)
    // Aus der Suche: die gefundene Notiz gleich öffnen, sobald sie geladen ist.
    LaunchedEffect(openId, memos) {
        val list = memos ?: return@LaunchedEffect
        if (openId == null) return@LaunchedEffect
        list.firstOrNull { it.id == openId }?.let { open = it }
        onOpened()
    }
    BackHandler(enabled = open != null) { open = null }

    AnimatedContent(
        targetState = open != null,
        transitionSpec = { pageTransition(forward = targetState) },
        label = "notes",
    ) { editing ->
        Box(Modifier.fillMaxSize().background(SlabColors.Night)) {
            if (editing && lastOpen != null) {
                MemoEditor(lastOpen, onBack = { open = null })
            } else {
                MemoList(memos, query, { query = it }, onOpen = { open = it }, onClose = onClose)
            }
        }
    }
}

@Composable
private fun MemoList(memos: List<Memo>?, query: String, onQuery: (String) -> Unit, onOpen: (Memo) -> Unit, onClose: () -> Unit) {
    val accent = LocalAccent.current
    val shown = remember(memos, query) {
        val q = SearchIndex.normalize(query)
        memos.orEmpty()
            .filter { m ->
                q.isEmpty() || SearchIndex.normalize(m.title + " " + m.text + " " + m.items.joinToString(" ") { it.text }).contains(q)
            }
            .sortedByDescending { it.updated }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        SystemHeader("Notizen", "Nur auf diesem Handy gespeichert", accent.middle, onClose)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = listPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "#new") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SlabButton("Neue Notiz", Ink) { onOpen(Memo(MemoStore.newId(), "")) }
                    SlabButton("Neue Liste", Ink) { onOpen(Memo(MemoStore.newId(), "", isList = true)) }
                }
            }
            if (!memos.isNullOrEmpty()) {
                item(key = "#search") {
                    WindowSearchField(query, onQuery, "Notizen durchsuchen", onGo = {}, onClear = { onQuery("") })
                }
            }
            if (memos != null && shown.isEmpty()) {
                item(key = "#empty") { CenterMessage(if (query.isBlank()) "Noch nichts notiert." else "Nichts gefunden.", Ink) }
            }
            items(shown, key = { it.id }) { memo ->
                MemoCard(memo, if (memo.isList) accent.bottom else accent.top, Modifier.animateItem()) { onOpen(memo) }
            }
        }
    }
}

@Composable
private fun MemoCard(memo: Memo, color: Color, modifier: Modifier, onClick: () -> Unit) {
    val ink = SlabColors.Black
    val title = memo.title.ifBlank { if (memo.isList) "Liste" else memo.text.lineSequence().firstOrNull { it.isNotBlank() } ?: "Notiz" }
    val body = if (memo.isList) {
        val open = memo.items.count { !it.done }
        if (memo.items.isEmpty()) "Leer" else if (open == 0) "Alles erledigt" else "$open von ${memo.items.size} offen"
    } else {
        memo.text.takeIf { memo.title.isNotBlank() } ?: memo.text.lineSequence().dropWhile { it.isBlank() }.drop(1).joinToString("\n")
    }
    Column(
        modifier
            .fillMaxWidth()
            .pressable(onClick = onClick, pressedScale = 0.97f)
            .clip(RoundedCornerShape(22.dp))
            .background(color)
            .padding(18.dp)
    ) {
        BasicText(title, style = SlabType.Title.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (body.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            BasicText(body.trim(), style = SlabType.Small.copy(color = ink.copy(alpha = 0.75f)), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Speichert kurz nach jeder Änderung und beim Verlassen. Leer gelassene Notizen verschwinden wieder. */
@Composable
private fun MemoEditor(initial: Memo, onBack: () -> Unit) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    var memo by remember(initial.id) { mutableStateOf(initial) }
    var deleted by remember(initial.id) { mutableStateOf(false) }
    var confirm by remember(initial.id) { mutableStateOf(false) }
    val current by rememberUpdatedState(memo)

    LaunchedEffect(memo) {
        if (memo != initial) {
            delay(400)
            if (!memo.isEmpty && !deleted) MemoStore.save(context, memo)
        }
    }
    LaunchedEffect(confirm) {
        if (confirm) {
            delay(3_500)
            confirm = false
        }
    }
    DisposableEffect(initial.id) {
        onDispose {
            when {
                deleted -> Unit
                current.isEmpty -> MemoStore.delete(context, current.id)
                current != initial -> MemoStore.save(context, current)
            }
        }
    }

    val color = if (memo.isList) accent.bottom else accent.top
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.fillMaxWidth().background(color).topBarPadding().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BackButton(SlabColors.Black, onBack)
                Spacer(Modifier.weight(1f))
                SlabButton(if (confirm) "Wirklich löschen?" else "Löschen", SlabColors.Black, filled = confirm) {
                    if (confirm) {
                        deleted = true
                        MemoStore.delete(context, memo.id)
                        onBack()
                    } else {
                        confirm = true
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            PlainField(
                memo.title, { memo = memo.copy(title = it.take(120)) }, if (memo.isList) "Name der Liste" else "Titel",
                SlabType.Headline.copy(color = SlabColors.Black), singleLine = true,
            )
        }
        if (memo.isList) {
            Checklist(memo.items, accent.bottom) { memo = memo.copy(items = it) }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp)) {
                PlainField(
                    memo.text, { memo = memo.copy(text = it.take(50_000)) }, "Schreib los …",
                    SlabType.Body.copy(color = Ink), Modifier.fillMaxWidth().padding(bottom = 240.dp),
                )
            }
        }
    }
}

@Composable
private fun Checklist(items: List<MemoItem>, accent: Color, onChange: (List<MemoItem>) -> Unit) {
    var draft by remember { mutableStateOf("") }
    fun add() {
        if (draft.isNotBlank()) onChange(items + MemoItem(MemoStore.newId(), draft.trim(), false))
        draft = ""
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "#add") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val shape = RoundedCornerShape(14.dp)
                PlainField(
                    draft, { draft = it.take(300) }, "Neuer Eintrag", SlabType.Body.copy(color = Ink),
                    Modifier.weight(1f).clip(shape).border(1.5.dp, Ink.copy(alpha = 0.5f), shape).padding(14.dp),
                    singleLine = true, onDone = ::add,
                )
                Spacer(Modifier.width(10.dp))
                SlabButton("Dazu", Ink, onClick = ::add)
            }
        }
        items(items.sortedBy { it.done }, key = { it.id }) { item ->
            val shape = RoundedCornerShape(8.dp)
            Row(Modifier.animateItem().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f)
                        .pressable(
                            onClick = { onChange(items.map { if (it.id == item.id) it.copy(done = !it.done) else it }) },
                            pressedScale = 0.98f,
                        )
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(26.dp).clip(shape)
                            .background(if (item.done) accent else Color.Transparent)
                            .border(2.dp, if (item.done) accent else Ink.copy(alpha = 0.6f), shape),
                        contentAlignment = Alignment.Center,
                    ) { if (item.done) SlabIcon(Icons.Rounded.Check, SlabColors.Black, size = 18.dp) }
                    Spacer(Modifier.width(14.dp))
                    BasicText(
                        item.text,
                        style = SlabType.Body.copy(
                            color = Ink.copy(alpha = if (item.done) 0.45f else 1f),
                            fontWeight = FontWeight.Medium,
                            textDecoration = if (item.done) TextDecoration.LineThrough else null,
                        ),
                    )
                }
                SlabIcon(
                    Icons.Rounded.Close, Ink.copy(alpha = 0.5f),
                    Modifier.pressable(onClick = { onChange(items.filterNot { it.id == item.id }) }, pressedScale = 0.85f).padding(10.dp),
                )
            }
        }
    }
}

@Composable
private fun PlainField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    style: TextStyle,
    modifier: Modifier = Modifier.fillMaxWidth(),
    singleLine: Boolean = false,
    onDone: (() -> Unit)? = null,
) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = singleLine,
        textStyle = style,
        cursorBrush = SolidColor(style.color),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default,
        ),
        keyboardActions = if (onDone != null) KeyboardActions(onDone = { onDone() }) else KeyboardActions.Default,
        modifier = modifier,
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) BasicText(hint, style = style.copy(color = style.color.copy(alpha = 0.4f)), maxLines = 1)
                inner()
            }
        },
    )
}
