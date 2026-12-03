package app.lumen.launcher.ui.theme

import app.lumen.launcher.data.HolidayMode
import java.time.LocalDate

/**
 * Weihnachten und Skiurlaub gehören zusammen. Mit "Auto" geht der Winter von selbst durch:
 * ab dem 1. Advent Weihnachten, ab dem 27. Dezember bis Ende Februar Skiurlaub.
 */
object Winter {
    fun includes(set: AccentSet) = set.id == Seasons.christmas.set.id || set.id == Seasons.ski.set.id

    fun isSkiTime(date: LocalDate) = date.monthValue <= 2 || !date.isBefore(LocalDate.of(date.year, 12, 27))

    /**
     * Welches Theme an diesem Tag gilt. "Weihnachten" zeigt in der Weihnachtszeit die Stufe des Tages,
     * sonst den klassischen Look. Wer selbst ein Saison-Theme wie Silvester gewählt hat, behält es
     * in der Skizeit, nur die Weihnachtszeit geht vor.
     */
    fun resolve(mode: HolidayMode, date: LocalDate, chosen: AccentSet): AccentSet {
        val stage = ChristmasStage.on(date)?.set
        return when (mode) {
            HolidayMode.ON -> stage ?: Seasons.christmas.set
            HolidayMode.SKI -> Seasons.ski.set
            HolidayMode.AUTO -> stage ?: if (isSkiTime(date) && Seasons.selectable.none { it.set.id == chosen.id }) Seasons.ski.set else chosen
            HolidayMode.OFF -> chosen
        }
    }
}
