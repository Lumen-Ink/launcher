package app.lumen.launcher.ui.windows

import app.lumen.launcher.ui.components.WeatherCredit
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.data.Habit
import app.lumen.launcher.data.HabitStore
import app.lumen.launcher.data.Task
import app.lumen.launcher.data.TaskStore
import app.lumen.launcher.system.CalEvent
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.system.calendarEvents
import app.lumen.launcher.system.formatTime
import app.lumen.launcher.ui.components.LoadingMessage
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.LocalFormats
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay

private val Ink = SlabColors.Cream

/** Kreis zum Abhaken, füllt sich federnd. */
@Composable
private fun CheckCircle(done: Boolean, color: Color, onClick: () -> Unit) {
    val view = LocalView.current
    val fill by animateColorAsState(if (done) color else Color.Transparent, spring(stiffness = 700f), label = "check")
    val pop by animateFloatAsState(if (done) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "pop")
    Box(
        Modifier
            .size(34.dp)
            .pressable(onClick = { Haptics.tick(view); onClick() }, pressedScale = 0.85f)
            .clip(CircleShape)
            .background(fill)
            .border(2.dp, if (done) color else Ink.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        SlabIcon(Icons.Rounded.Check, SlabColors.Black, Modifier.graphicsLayer { scaleX = pop; scaleY = pop })
    }
}

/** Erster Tipp fragt nach, der zweite löscht. Nach kurzer Zeit gilt die Frage nicht mehr. */
@Composable
internal fun DeleteIcon(onDelete: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed) {
            delay(3_000)
            armed = false
        }
    }
    if (armed) SlabButton("Löschen?", LocalAccent.current.top, onClick = onDelete)
    else SlabIcon(Icons.Rounded.Close, Ink.copy(alpha = 0.6f), Modifier.pressable(onClick = { armed = true }, pressedScale = 0.85f).padding(6.dp))
}

@Composable
private fun RowCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = 0.06f)).padding(14.dp)) { content() }
}

// ---------- Heute ----------

/** Alles für den Tag auf einer Seite. Liest nur, was Lumen ohnehin lesen darf. */
@Composable
fun TodayWindow(
    today: LocalDate,
    weather: String?,
    alarm: String?,
    calendarGranted: Boolean,
    showTasks: Boolean,
    showHabits: Boolean,
    onEvent: (CalEvent) -> Unit,
    onGrant: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    val is24h = LocalFormats.current.is24h
    LaunchedEffect(Unit) {
        TaskStore.load(context)
        HabitStore.load(context)
    }
    val tasks by TaskStore.tasks.collectAsStateWithLifecycle()
    val habits by HabitStore.habits.collectAsStateWithLifecycle()
    val events by produceState<List<CalEvent>?>(null, today, calendarGranted) {
        value = if (calendarGranted) context.calendarEvents(today, today).filter { it.isOn(today) } else emptyList()
    }
    val open = remember(tasks) { tasks.orEmpty().filterNot { it.done } }

    Column(Modifier.fillMaxSize()) {
        SystemHeader(
            today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.GERMAN),
            today.format(DateTimeFormatter.ofPattern("d. MMMM", Locale.GERMAN)),
            accent.bottom, onClose,
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "#top") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Fact("Wetter", weather ?: "Nicht aktiv", accent.middle, Modifier.weight(1f))
                    Fact("Wecker", alarm ?: "Keiner", accent.top, Modifier.weight(1f))
                }
            }
            if (weather != null) item(key = "#credit") { WeatherCredit(Ink, text = "Wetterdaten: Open-Meteo.com (CC BY 4.0)") }
            item(key = "#e") { WindowLabel("Termine", Ink, Modifier.padding(top = 10.dp)) }
            val list = events
            when {
                !calendarGranted -> item(key = "#grant") { SlabButton("Kalender erlauben", Ink, onClick = onGrant) }
                list == null -> item(key = "#load") { LoadingMessage("Lädt …", Ink) }
                list.isEmpty() -> item(key = "#none") { Quiet("Heute steht nichts an.") }
                else -> items(list, key = { "e${it.id}-${it.begin}" }) { event ->
                    RowCard(Modifier.pressable(onClick = { onEvent(event) }, pressedScale = 0.98f)) {
                        Column {
                            BasicText(event.title, style = SlabType.Body.copy(color = Ink, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicText(
                                if (event.allDay) "Ganztägig" else formatTime(event.time.hour * 60 + event.time.minute, is24h),
                                style = SlabType.Small.copy(color = Ink.copy(alpha = 0.65f)),
                            )
                        }
                    }
                }
            }
            if (showTasks) {
                item(key = "#t") { WindowLabel("Aufgaben", Ink, Modifier.padding(top = 10.dp)) }
                if (open.isEmpty()) item(key = "#notask") { Quiet("Nichts offen.") }
                items(open, key = { "t${it.id}" }) { TaskRow(it, Modifier.animateItem(), deletable = false) }
            }
            if (showHabits && !habits.isNullOrEmpty()) {
                item(key = "#h") { WindowLabel("Ziele", Ink, Modifier.padding(top = 10.dp)) }
                items(habits.orEmpty(), key = { "h${it.id}" }) { HabitRow(it, today, Modifier.animateItem(), deletable = false) }
            }
        }
    }
}

@Composable
private fun Quiet(text: String) = BasicText(text, style = SlabType.Body.copy(color = Ink.copy(alpha = 0.6f)), modifier = Modifier.padding(vertical = 6.dp))

@Composable
private fun Fact(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.height(96.dp).clip(RoundedCornerShape(22.dp)).background(color).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        BasicText(label.uppercase(), style = SlabType.Label.copy(color = SlabColors.Black))
        BasicText(value, style = SlabType.Title.copy(color = SlabColors.Black), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- Aufgaben ----------

@Composable
fun TasksWindow(onClose: () -> Unit) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    LaunchedEffect(Unit) { TaskStore.load(context) }
    val tasks by TaskStore.tasks.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    val add = {
        TaskStore.add(context, text)
        text = ""
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        val list = tasks
        val open = list.orEmpty().filterNot { it.done }
        val done = list.orEmpty().filter { it.done }
        SystemHeader(
            "Aufgaben",
            when {
                list.isNullOrEmpty() -> "Nur auf diesem Handy gespeichert"
                open.isEmpty() -> "Alles erledigt"
                else -> "${open.size} offen"
            },
            accent.top, onClose,
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "#add") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WindowSearchField(text, { text = it.take(300) }, "Neue Aufgabe", onGo = add, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    SlabButton("Dazu", Ink, onClick = add)
                }
            }
            when {
                list == null -> item(key = "#load") { LoadingMessage("Lädt …", Ink) }
                list.isEmpty() -> item(key = "#none") { CenterMessage("Keine Aufgaben. Genieß den Tag.", Ink) }
            }
            items(open, key = { it.id }) { TaskRow(it, Modifier.animateItem(), deletable = true) }
            if (done.isNotEmpty()) {
                item(key = "#done") {
                    Row(Modifier.animateItem().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        WindowLabel("Erledigt", Ink, Modifier.weight(1f))
                        SlabButton("Erledigte löschen", Ink, onClick = { TaskStore.clearDone(context) })
                    }
                }
                items(done, key = { it.id }) { TaskRow(it, Modifier.animateItem(), deletable = true) }
            }
        }
    }
}

@Composable
private fun TaskRow(task: Task, modifier: Modifier, deletable: Boolean) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    RowCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CheckCircle(task.done, accent.bottom) { TaskStore.toggle(context, task.id) }
            Spacer(Modifier.width(14.dp))
            BasicText(
                task.text,
                style = SlabType.Body.copy(
                    color = Ink.copy(alpha = if (task.done) 0.55f else 1f),
                    textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                ),
                maxLines = 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (deletable) DeleteIcon { TaskStore.delete(context, task.id) }
        }
    }
}

// ---------- Gewohnheiten ----------

@Composable
fun HabitsWindow(today: LocalDate, showActivity: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    LaunchedEffect(Unit) { HabitStore.load(context) }
    val habits by HabitStore.habits.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    val add = {
        HabitStore.add(context, name)
        name = ""
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        val list = habits
        SystemHeader(
            "Ziele",
            if (list.isNullOrEmpty()) "Nur auf diesem Handy gespeichert" else "Heute ${list.count { it.doneOn(today) }} von ${list.size}",
            accent.bottom, onClose,
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "#add") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WindowSearchField(name, { name = it.take(60) }, "Neues Ziel, z. B. Wasser trinken", onGo = add, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    SlabButton("Dazu", Ink, onClick = add)
                }
            }
            when {
                list == null -> item(key = "#load") { LoadingMessage("Lädt …", Ink) }
                list.isEmpty() -> item(key = "#none") { CenterMessage("Noch keine Ziele.", Ink) }
                else -> {
                    if (showActivity) item(key = "#activity") { HabitActivity(list, today, Modifier.animateItem()) }
                    items(list, key = { it.id }) { HabitRow(it, today, Modifier.animateItem(), deletable = true) }
                }
            }
        }
    }
}

@Composable
private fun HabitRow(habit: Habit, today: LocalDate, modifier: Modifier, deletable: Boolean) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    val done = habit.doneOn(today)
    val streak = habit.streak(today)
    RowCard(modifier) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CheckCircle(done, accent.bottom) { HabitStore.toggle(context, habit.id, today) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(
                        habit.name,
                        style = SlabType.Body.copy(
                            color = Ink, fontWeight = FontWeight.Bold,
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        when (streak) {
                            0 -> "Fang heute an"
                            1 -> "1 Tag geschafft"
                            else -> "$streak Tage am Stück"
                        },
                        style = SlabType.Small.copy(color = Ink.copy(alpha = 0.65f)),
                    )
                }
                if (deletable) DeleteIcon { HabitStore.delete(context, habit.id) }
            }
            Spacer(Modifier.height(12.dp))
            // Die letzten sieben Tage, heute rechts. Vergessenes lässt sich durch Antippen nachtragen.
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (back in 6 downTo 0) {
                    val day = today.minusDays(back.toLong())
                    val filled = habit.doneOn(day)
                    val color by animateColorAsState(if (filled) accent.bottom else Ink.copy(alpha = 0.1f), label = "day")
                    Box(
                        Modifier
                            .weight(1f)
                            .height(30.dp)
                            .pressable(onClick = { HabitStore.toggle(context, habit.id, day) }, pressedScale = 0.92f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(color),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN).take(2),
                            style = SlabType.Small.copy(color = if (filled) SlabColors.Black else Ink.copy(alpha = 0.6f)),
                        )
                    }
                }
            }
        }
    }
}
