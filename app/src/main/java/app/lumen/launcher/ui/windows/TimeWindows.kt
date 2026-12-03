package app.lumen.launcher.ui.windows

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.lumen.launcher.search.Command
import app.lumen.launcher.system.CalEvent
import app.lumen.launcher.system.LumenTimer
import app.lumen.launcher.system.TimerState
import app.lumen.launcher.system.Timers
import app.lumen.launcher.system.calendarEvents
import app.lumen.launcher.system.formatTime
import app.lumen.launcher.ui.components.SegmentedToggle
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.LocalFormats
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Ink = SlabColors.Cream

/** Laufende Zeit, aber nur, solange etwas läuft ([active]) und Lumen sichtbar ist. */
@Composable
fun rememberTick(active: Boolean, periodMs: Long): Long {
    val lifecycleOwner = LocalLifecycleOwner.current
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(active, periodMs) {
        now = SystemClock.elapsedRealtime()
        if (!active) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = SystemClock.elapsedRealtime()
                delay(periodMs)
            }
        }
    }
    return now
}

/** 0:05, 12:30 oder 1:02:03. Aufgerundet, damit ein Timer erst wirklich am Ende 0:00 zeigt. */
fun countdown(millis: Long): String {
    val s = (millis + 999) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private fun stopwatchText(millis: Long): String {
    val s = millis / 1000
    val tenth = millis % 1000 / 100
    return if (s >= 3600) "%d:%02d:%02d,%d".format(s / 3600, s % 3600 / 60, s % 60, tenth)
    else "%02d:%02d,%d".format(s / 60, s % 60, tenth)
}

// ---------- Timer & Stoppuhr ----------

@Composable
fun TimerWindow(onStart: (Long) -> Unit, canNotify: Boolean, onAllowNotify: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    val timers by Timers.timers.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(0) }
    var draft by remember { mutableStateOf("") }
    val now = rememberTick(active = tab == 0 && timers.any { it.state == TimerState.RUNNING }, periodMs = 250)

    fun startDraft() {
        val millis = Command.duration(draft)
        if (millis == null) {
            Toast.makeText(context, "Zum Beispiel: 10, 90 s, 1:30 oder 1 h 20 min", Toast.LENGTH_LONG).show()
        } else {
            onStart(millis)
            draft = ""
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        SystemHeader(if (tab == 0) "Timer" else "Stoppuhr", "Läuft auch weiter, wenn Lumen zu ist", accent.bottom, onClose)
        Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            SegmentedToggle(listOf("Timer", "Stoppuhr"), tab, { tab = it }, Ink)
        }
        if (tab == 1) {
            StopwatchPage(accent.top)
            return@Column
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = listPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!canNotify) {
                item(key = "#notify") {
                    Column {
                        BasicText(
                            "Ohne Benachrichtigungen kann ein Timer nicht klingeln.",
                            style = SlabType.Body.copy(color = Ink),
                        )
                        Spacer(Modifier.height(10.dp))
                        SlabButton("Erlauben", Ink, onClick = onAllowNotify)
                    }
                }
            }
            items(timers, key = { "t" + it.id }) { TimerCard(it, now, accent.middle, accent.top, Modifier.animateItem()) }
            item(key = "#quick") {
                Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    WindowLabel("Neuer Timer", Ink)
                    listOf(listOf(1, 3, 5), listOf(10, 15, 30)).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { minutes ->
                                val shape = RoundedCornerShape(18.dp)
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(64.dp)
                                        .pressable(onClick = { onStart(minutes * 60_000L) })
                                        .clip(shape)
                                        .border(1.6.dp, Ink, shape),
                                    contentAlignment = Alignment.Center,
                                ) { BasicText("$minutes min", style = SlabType.Title.copy(color = Ink)) }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val shape = RoundedCornerShape(14.dp)
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it.take(30) },
                            singleLine = true,
                            textStyle = SlabType.Body.copy(color = Ink),
                            cursorBrush = SolidColor(Ink),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { startDraft() }),
                            modifier = Modifier.weight(1f).clip(shape).border(1.5.dp, Ink.copy(alpha = 0.5f), shape).padding(14.dp),
                            decorationBox = { inner ->
                                Box {
                                    if (draft.isEmpty()) BasicText("z. B. 1 h 20 min", style = SlabType.Body.copy(color = Ink.copy(alpha = 0.4f)))
                                    inner()
                                }
                            },
                        )
                        Spacer(Modifier.width(10.dp))
                        SlabButton("Start", Ink, onClick = ::startDraft)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimerCard(timer: LumenTimer, now: Long, color: Color, doneColor: Color, modifier: Modifier) {
    val ink = SlabColors.Black
    val left = timer.left(now)
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(if (timer.state == TimerState.DONE) doneColor else color)
            .padding(18.dp)
    ) {
        WindowLabel(
            when (timer.state) {
                TimerState.RUNNING -> Command.describe(timer.total)
                TimerState.PAUSED -> "Pausiert"
                TimerState.DONE -> "Abgelaufen"
            },
            ink,
        )
        BasicText(countdown(left), style = SlabType.Display.copy(color = ink, fontSize = 60.sp, lineHeight = 66.sp), maxLines = 1)
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            val y = size.height / 2
            val r = size.height / 2
            val fraction = (left.toFloat() / timer.total.coerceAtLeast(1)).coerceIn(0f, 1f)
            drawLine(ink.copy(alpha = 0.2f), Offset(r, y), Offset(size.width - r, y), size.height, StrokeCap.Round)
            if (fraction > 0f) drawLine(ink, Offset(r, y), Offset(r + (size.width - 2 * r) * fraction, y), size.height, StrokeCap.Round)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (timer.state) {
                TimerState.RUNNING -> SlabButton("Pause", ink, filled = true) { Timers.pause(timer.id) }
                TimerState.PAUSED -> SlabButton("Weiter", ink, filled = true) { Timers.resume(timer.id) }
                TimerState.DONE -> Unit
            }
            SlabButton("+1 min", ink) { Timers.addMinute(timer.id) }
            SlabButton(if (timer.state == TimerState.DONE) "Stopp" else "Löschen", ink, filled = timer.state == TimerState.DONE) {
                Timers.remove(timer.id)
            }
        }
    }
}

@Composable
private fun StopwatchPage(accent: Color) {
    val watch by Timers.stopwatch.collectAsStateWithLifecycle()
    val now = rememberTick(active = watch.running, periodMs = 100)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "#time") {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(accent).padding(18.dp)) {
                BasicText(
                    stopwatchText(watch.elapsed(now)),
                    style = SlabType.Display.copy(color = SlabColors.Black, fontSize = 56.sp, lineHeight = 70.sp),
                    maxLines = 1,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SlabButton(if (watch.running) "Stopp" else "Start", SlabColors.Black, filled = true) { Timers.toggleStopwatch() }
                    if (watch.running) SlabButton("Runde", SlabColors.Black) { Timers.lap() }
                    else if (watch.before > 0) SlabButton("Zurücksetzen", SlabColors.Black) { Timers.resetStopwatch() }
                }
            }
        }
        itemsIndexed(watch.laps.asReversed(), key = { i, _ -> watch.laps.size - i }) { i, total ->
            val number = watch.laps.size - i
            val before = if (number >= 2) watch.laps[number - 2] else 0
            Row(Modifier.animateItem().fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
                BasicText("Runde $number", style = SlabType.Body.copy(color = Ink), modifier = Modifier.weight(1f))
                BasicText(stopwatchText(total - before), style = SlabType.Body.copy(color = Ink, fontWeight = FontWeight.Bold))
                Spacer(Modifier.width(16.dp))
                BasicText(stopwatchText(total), style = SlabType.Body.copy(color = Ink.copy(alpha = 0.55f)))
            }
        }
    }
}

// ---------- Kalender ----------

@Composable
fun CalendarWindow(
    granted: Boolean,
    today: LocalDate,
    onGrant: () -> Unit,
    onOpen: (CalEvent) -> Unit,
    onNew: (LocalDate) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accent = LocalAccent.current
    val is24h = LocalFormats.current.is24h
    var day by remember { mutableStateOf(today) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var events by remember { mutableStateOf<List<CalEvent>>(emptyList()) }

    // Lädt auch neu, wenn man aus der Kalender-App zurückkommt.
    LaunchedEffect(granted, month) {
        if (!granted) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            events = context.calendarEvents(month.atDay(1).minusDays(7), month.atEndOfMonth().plusDays(7))
        }
    }
    fun show(next: YearMonth) {
        month = next
        day = if (next == YearMonth.from(today)) today else next.atDay(1)
    }

    Column(Modifier.fillMaxSize()) {
        SystemHeader(
            month.format(DateTimeFormatter.ofPattern("LLLL", Locale.GERMAN)), month.year.toString(), accent.top, onClose,
        )
        if (!granted) {
            Column(Modifier.padding(16.dp)) {
                SetupText(
                    "Erlaube Lumen, deinen Kalender zu lesen. Die Termine bleiben auf dem Handy, geändert wird nur in deiner Kalender-App.",
                    "Erlauben", onGrant,
                )
            }
            return@Column
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = listPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "#nav") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, { show(month.minusMonths(1)) }, Ink, size = 40.dp)
                    Spacer(Modifier.width(10.dp))
                    CircleButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, { show(month.plusMonths(1)) }, Ink, size = 40.dp)
                    Spacer(Modifier.weight(1f))
                    SlabButton("Heute", Ink) { show(YearMonth.from(today)) }
                }
            }
            item(key = "#month") { MonthGrid(month, day, today, events, accent.bottom) { day = it } }
            item(key = "#day") {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    WindowLabel(day.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)), Ink, Modifier.weight(1f))
                    SlabButton("Neuer Termin", Ink) { onNew(day) }
                }
            }
            val ofDay = events.filter { it.isOn(day) }
            if (ofDay.isEmpty()) item(key = "#empty") { CenterMessage("Keine Termine.", Ink) }
            items(ofDay, key = { "${it.id}-${it.begin}" }) { e ->
                Row(
                    Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .pressable(onClick = { onOpen(e) }, pressedScale = 0.98f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Ink.copy(alpha = 0.06f))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(width = 5.dp, height = 36.dp).clip(CircleShape).background(Color(e.color).copy(alpha = 1f)))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        BasicText(e.title, style = SlabType.Body.copy(color = Ink, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val time = if (e.allDay) "Ganztägig" else if (e.firstDay < day) "Seit ${e.firstDay.dayOfMonth}.${e.firstDay.monthValue}."
                        else formatTime(e.time.hour * 60 + e.time.minute, is24h)
                        BasicText(
                            listOfNotNull(time, e.location).joinToString(" · "),
                            style = SlabType.Small.copy(color = Ink.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth, selected: LocalDate, today: LocalDate, events: List<CalEvent>, accent: Color, onSelect: (LocalDate) -> Unit,
) {
    val first = month.atDay(1).let { it.minusDays((it.dayOfWeek.value - 1).toLong()) } // Woche beginnt am Montag
    val weeks = ((month.atEndOfMonth().toEpochDay() - first.toEpochDay()) / 7 + 1).toInt()
    val busy = remember(events, first, weeks) {
        (0L until weeks * 7L).map { first.plusDays(it) }.filterTo(HashSet()) { d -> events.any { it.isOn(d) } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEach {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    BasicText(it, style = SlabType.Small.copy(color = Ink.copy(alpha = 0.5f)))
                }
            }
        }
        repeat(weeks) { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { weekday ->
                    val date = first.plusDays(week * 7L + weekday)
                    val isSelected = date == selected
                    val ink = if (isSelected) SlabColors.Black else Ink.copy(alpha = if (YearMonth.from(date) == month) 1f else 0.3f)
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .pressable(onClick = { onSelect(date) }, pressedScale = 0.9f)
                            .clip(shape)
                            .background(if (isSelected) accent else Color.Transparent)
                            .border(1.6.dp, if (date == today && !isSelected) Ink else Color.Transparent, shape),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        BasicText(date.dayOfMonth.toString(), style = SlabType.Body.copy(color = ink, fontWeight = FontWeight.Bold))
                        Box(Modifier.size(5.dp).clip(CircleShape).background(if (date in busy) ink else Color.Transparent))
                    }
                }
            }
        }
    }
}
