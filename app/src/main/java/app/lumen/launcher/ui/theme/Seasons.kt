package app.lumen.launcher.ui.theme

import androidx.compose.ui.graphics.Color
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Easter-Egg-Themes: werden ab ihrem Datum automatisch freigeschaltet (und bleiben es).
 * In den Einstellungen lässt sich jedes vorab freischalten.
 */
class Season(
    val set: AccentSet,
    val tagline: String,
    /** Freischalt-Datum im angegebenen Jahr. */
    val unlockDate: (year: Int) -> LocalDate,
) {
    fun reached(today: LocalDate): Boolean = !today.isBefore(unlockDate(today.year))

    /** Nächstes Freischalt-Datum ab heute (für "ab 1. Dez."). */
    fun nextUnlock(today: LocalDate): LocalDate =
        unlockDate(today.year).let { if (it.isBefore(today)) unlockDate(today.year + 1) else it }

    fun unlockLabel(today: LocalDate): String =
        "ab " + nextUnlock(today).format(DateTimeFormatter.ofPattern("d. MMM", Locale.GERMAN))
}

object Seasons {
    private val Snow = Color(0xFFF6F8FA)

    val halloween = Season(
        AccentSet(
            id = "halloween", name = "Halloween",
            top = Color(0xFFFF7A1A), middle = Color(0xFFB99CFF), bottom = Color(0xFFC6F432),
            slabs = SlabPalette(Color(0xFFFF7A1A), Color(0xFFB99CFF), Color(0xFFC6F432), Color(0xFFE8E8E8), SlabColors.Cream),
            effect = SeasonEffect.BATS,
            wordmark = "buh!",
        ),
        tagline = "Fledermäuse über den Bändern.",
        unlockDate = { y -> LocalDate.of(y, 10, 1) },
    )

    val christmas = Season(
        AccentSet(
            id = "christmas", name = "Weihnachten",
            top = Color(0xFFE5483F), middle = Color(0xFFF6EFE2), bottom = Color(0xFF8FD19E),
            slabs = SlabPalette(Color(0xFFFF6B5E), Color(0xFFF5C24C), Color(0xFF8FD19E), Color(0xFFBFE3F2), Color(0xFFF6EFE2)),
            effect = SeasonEffect.SNOW,
            wordmark = "frohes fest",
        ),
        tagline = "Rot, Tanne, Gold – und es schneit.",
        // Lambda statt Funktionsreferenz: ChristmasStage braucht beim Laden das fertige Seasons-Objekt.
        unlockDate = { y -> ChristmasStage.firstAdvent(y) },
    )

    val ski = Season(
        AccentSet(
            id = "ski", name = "Skiurlaub",
            top = Color(0xFFA9DDF5), middle = Snow, bottom = Color(0xFFFF4B3E),
            // Pistenfarben: blau, rot, schwarz-ish, gelb (Skiroute)
            slabs = SlabPalette(Color(0xFF6FB6FF), Color(0xFFFF6B5E), Color(0xFFA9DDF5), Color(0xFFFFE45C), Snow),
            effect = SeasonEffect.SKI,
            wordmark = "ab auf die piste",
        ),
        tagline = "Pistenfarben und Schneetreiben.",
        unlockDate = { y -> LocalDate.of(y, 12, 27) },
    )

    val newYear = Season(
        AccentSet(
            id = "newyear", name = "Silvester",
            top = Color(0xFFF2C14E), middle = Color(0xFFFF6FB5), bottom = Color(0xFF8FA6FF),
            slabs = SlabPalette(Color(0xFFFF6FB5), Color(0xFF8FA6FF), Color(0xFFF2C14E), Color(0xFF7FE0C8), SlabColors.Cream),
            effect = SeasonEffect.CONFETTI,
            wordmark = "prosit",
        ),
        tagline = "Gold, Konfetti, Feuerwerk.",
        unlockDate = { y -> LocalDate.of(y, 12, 31) },
    )

    val easter = Season(
        AccentSet(
            id = "easter", name = "Ostern",
            top = Color(0xFFFFE680), middle = Color(0xFFFFC1DA), bottom = Color(0xFFA8E6C9),
            slabs = SlabPalette(Color(0xFFFFC7A8), Color(0xFFD9C2FF), Color(0xFFA8E6C9), Color(0xFFB8E1FF), SlabColors.Cream),
            effect = SeasonEffect.EGGS,
            wordmark = "frohe ostern",
        ),
        tagline = "Pastell und schwebende Eier.",
        // Zwei Wochen vor Ostersonntag
        unlockDate = { y -> easterSunday(y).minusDays(14) },
    )

    /** Reihenfolge im Kalender ab Herbst. */
    val all = listOf(halloween, christmas, ski, newYear, easter)

    /** Themes zum Freischalten und Auswählen. Weihnachten und Skiurlaub gehören stattdessen zum Winter. */
    val selectable = all - christmas - ski

    /** Ostersonntag nach der Gaußschen Osterformel (gregorianisch). */
    fun easterSunday(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }
}
