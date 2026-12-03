package app.lumen.launcher.ui.theme

import androidx.compose.ui.graphics.Color
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

private val Red = Color(0xFFE5483F)
private val Gold = Color(0xFFF5C24C)
private val Fir = Color(0xFF8FD19E)

/**
 * Das Weihnachts-Theme steigert sich vom 1. Advent bis zum 26. Dezember: erst wird der Schnee
 * dichter, an Heiligabend und den Feiertagen wechseln auch die Bänder die Farbe.
 * Jede Stufe gilt, bis die nächste beginnt. Fällt der 4. Advent auf den 24., gewinnt Heiligabend.
 *
 * @param snow Schneemenge, 1 = normal.
 */
enum class ChristmasStage(
    val label: String,
    private val wordmark: String,
    private val snow: Float,
    private val top: Color = Seasons.christmas.set.top,
    private val middle: Color = Seasons.christmas.set.middle,
    private val bottom: Color = Seasons.christmas.set.bottom,
) {
    ADVENT_1("1. Advent", "1. advent", snow = 0.3f),
    ADVENT_2("2. Advent", "2. advent", snow = 0.55f),
    ADVENT_3("3. Advent", "3. advent", snow = 0.8f),
    ADVENT_4("4. Advent", "4. advent", snow = 1.1f),
    EVE("Heiligabend", "heiligabend", snow = 1.4f, top = Gold, middle = Red, bottom = Fir),
    DAYS("Feiertage", "frohes fest", snow = 1.7f, top = Fir, middle = Gold, bottom = Red);

    val set: AccentSet = Seasons.christmas.set.copy(
        name = label, top = top, middle = middle, bottom = bottom,
        wordmark = wordmark, stage = name, effectAmount = snow,
    )

    /** Erster Tag dieser Stufe. */
    fun start(year: Int): LocalDate = when (this) {
        ADVENT_1, ADVENT_2, ADVENT_3, ADVENT_4 -> firstAdvent(year).plusWeeks(ordinal.toLong())
        EVE -> LocalDate.of(year, 12, 24)
        DAYS -> LocalDate.of(year, 12, 25)
    }

    companion object {
        /** Der 4. Advent ist der letzte Sonntag vor dem 25. Dezember, der 1. Advent liegt drei Wochen davor. */
        fun firstAdvent(year: Int): LocalDate =
            LocalDate.of(year, 12, 25).with(TemporalAdjusters.previous(DayOfWeek.SUNDAY)).minusWeeks(3)

        /** Stufe an diesem Tag, null außerhalb der Weihnachtszeit. */
        fun on(date: LocalDate): ChristmasStage? =
            if (date.isAfter(LocalDate.of(date.year, 12, 26))) null
            else entries.lastOrNull { !date.isBefore(it.start(date.year)) }
    }
}
