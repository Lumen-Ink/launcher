package app.lumen.launcher.ui.windows

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lumen.launcher.data.Habit
import app.lumen.launcher.system.Haptics
import app.lumen.launcher.ui.theme.LocalAccent
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private const val WEEKS = 53
private const val LEVELS = 4

/** So viele Spalten sind ungefähr zu sehen. Nur für die Welle beim Öffnen wichtig. */
private const val VISIBLE_WEEKS = 18

private val Cell = 15.dp
private val Gap = 4.dp
private val MonthRow = 20.dp
private val Ink = SlabColors.Cream

/** 0 = nichts geschafft, [LEVELS] = alles. Schon ein einziges Ziel ist immer sichtbar. */
internal fun activityLevel(done: Int, total: Int): Int =
    if (done <= 0 || total <= 0) 0 else ((done * LEVELS + total - 1) / total).coerceIn(1, LEVELS)

/** Der Montag ganz links, sodass die laufende Woche ganz rechts steht. */
internal fun activityStart(today: LocalDate): LocalDate =
    today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(WEEKS - 1L)

/** Das letzte Jahr auf einen Blick: eine Spalte je Woche, oben Montag. Antippen zeigt den Tag. */
@Composable
internal fun HabitActivity(habits: List<Habit>, today: LocalDate, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current.bottom
    val view = LocalView.current
    val start = remember(today) { activityStart(today) }
    val counts = remember(habits) {
        HashMap<Long, Int>().apply { habits.forEach { h -> h.days.forEach { merge(it, 1, Int::plus) } } }
    }
    val activeDays = remember(counts, start, today) { counts.keys.count { it in start.toEpochDay()..today.toEpochDay() } }
    val streak = remember(counts, today) { Habit(0, "", counts.keys).streak(today) }
    var picked by remember(today) { mutableStateOf(today) }
    val colors = remember(accent) { List(LEVELS + 1) { if (it == 0) Ink.copy(alpha = 0.09f) else lerp(SlabColors.Night, accent, 0.28f + 0.72f * it / LEVELS) } }

    val wave = remember { Animatable(0f) }
    LaunchedEffect(Unit) { wave.animateTo(1f, tween(1_100, easing = LinearEasing)) }
    // Wer heute etwas abhakt, sieht das Kästchen kurz aufspringen.
    val pop = remember { Animatable(0f) }
    val todayCount = counts[today.toEpochDay()] ?: 0
    val lastCount = remember { intArrayOf(todayCount) }
    LaunchedEffect(todayCount) {
        if (todayCount > lastCount[0]) {
            pop.snapTo(1f)
            pop.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 260f))
        }
        lastCount[0] = todayCount
    }

    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Ink.copy(alpha = 0.06f)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                BasicText("AKTIVITÄT", style = SlabType.Label.copy(color = Ink))
                BasicText(
                    if (activeDays == 1) "1 aktiver Tag" else "$activeDays aktive Tage",
                    style = SlabType.Title.copy(color = Ink),
                )
            }
            if (streak > 1) BasicText("$streak Tage in Folge", style = SlabType.SmallBold.copy(color = accent))
        }
        Spacer(Modifier.height(12.dp))

        val measurer = rememberTextMeasurer()
        val months = remember(start, measurer) {
            (0 until WEEKS).mapNotNull { week ->
                val monday = start.plusWeeks(week.toLong())
                // Beschriftet wird die Woche, in der ein Monat beginnt. Ganz links wäre dafür oft kein Platz.
                val first = (0L..6L).map(monday::plusDays).firstOrNull { it.dayOfMonth == 1 }
                if (first == null || week > WEEKS - 2) null
                else week to measurer.measure(
                    first.month.getDisplayName(TextStyle.SHORT, Locale.GERMAN).removeSuffix("."),
                    SlabType.Small.copy(color = Ink.copy(alpha = 0.6f)),
                )
            }
        }
        val pick by rememberUpdatedState { day: LocalDate ->
            if (!day.isAfter(today) && !day.isBefore(start)) {
                Haptics.tick(view)
                picked = day
            }
        }
        // Beginnt ganz rechts bei heute. Compose begrenzt den Startwert selbst auf das Ende.
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).horizontalScroll(rememberScrollState(Int.MAX_VALUE))) {
            Canvas(
                Modifier
                    .size(width = (Cell + Gap) * WEEKS + Gap, height = MonthRow + (Cell + Gap) * 7 + Gap)
                    .semantics { contentDescription = "Aktivität im letzten Jahr, $activeDays aktive Tage" }
                    .pointerInput(start) {
                        detectTapGestures { at ->
                            val step = (Cell + Gap).toPx()
                            val week = ((at.x - Gap.toPx() / 2) / step).toInt()
                            val row = (at.y - MonthRow.toPx() - Gap.toPx() / 2) / step
                            if (week in 0 until WEEKS && row >= 0f && row < 7f) pick(start.plusDays(week * 7L + row.toInt()))
                        }
                    }
            ) {
                val cell = Cell.toPx()
                val gap = Gap.toPx()
                val top = MonthRow.toPx()
                val radius = CornerRadius(4.5.dp.toPx())
                months.forEach { (week, text) -> drawText(text, topLeft = Offset(gap + week * (cell + gap), 0f)) }

                val t = wave.value * (VISIBLE_WEEKS + 13f)
                val last = ChronoUnit.DAYS.between(start, today).toInt()
                val chosen = ChronoUnit.DAYS.between(start, picked).toInt()
                val first = start.toEpochDay()
                fun draw(index: Int, extra: Float) {
                    val week = index / 7
                    val row = index % 7
                    val from = (week - (WEEKS - VISIBLE_WEEKS)).coerceAtLeast(0) + row * 0.8f
                    val scale = ((t - from) / 6f).coerceIn(0f, 1f) * (1f + extra)
                    if (scale <= 0f) return
                    val side = cell * scale
                    val shift = (cell - side) / 2f
                    val at = Offset(gap + week * (cell + gap) + shift, top + gap + row * (cell + gap) + shift)
                    drawRoundRect(colors[activityLevel(counts[first + index] ?: 0, habits.size)], at, Size(side, side), radius)
                    if (index == chosen) drawRoundRect(Ink, at, Size(side, side), radius, style = Stroke(2.dp.toPx()))
                }
                for (index in 0 until last) draw(index, 0f)
                draw(last, pop.value * 0.5f) // heute zuletzt, damit es beim Aufspringen oben liegt
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val done = habits.filter { it.doneOn(picked) }
            Column(Modifier.weight(1f)) {
                BasicText(
                    (if (picked == today) "Heute" else picked.format(DayFormat)) + ": ${done.size} von ${habits.size}",
                    style = SlabType.SmallBold.copy(color = Ink), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    if (done.isEmpty()) "Nichts abgehakt" else done.joinToString { it.name },
                    style = SlabType.Small.copy(color = Ink.copy(alpha = 0.65f)), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Legend(colors)
        }
    }
}

private val DayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d. MMM", Locale.GERMAN)

@Composable
private fun Legend(colors: List<Color>) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        colors.forEach { Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(it)) }
    }
}
