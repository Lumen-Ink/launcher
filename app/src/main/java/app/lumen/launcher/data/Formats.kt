package app.lumen.launcher.data

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

enum class TimeFormat { SYSTEM, H24, H12 }
enum class TempUnit { CELSIUS, FAHRENHEIT }
enum class UnitSystem { METRIC, IMPERIAL }
enum class DateOrder { DAY_FIRST, MONTH_FIRST }

/** Anzeige-Formate aus den Einstellungen. Alle Stellen im Launcher formatieren hierüber. */
@Immutable
data class Formats(
    val time: TimeFormat = TimeFormat.SYSTEM,
    val temp: TempUnit = TempUnit.CELSIUS,
    val units: UnitSystem = UnitSystem.METRIC,
    val dateOrder: DateOrder = DateOrder.DAY_FIRST,
    /** Systemeinstellung, gilt bei [TimeFormat.SYSTEM]. */
    val systemIs24h: Boolean = true,
) {
    val is24h: Boolean
        get() = when (time) {
            TimeFormat.SYSTEM -> systemIs24h
            TimeFormat.H24 -> true
            TimeFormat.H12 -> false
        }

    fun temperature(celsius: Int): String = when (temp) {
        TempUnit.CELSIUS -> "$celsius°"
        TempUnit.FAHRENHEIT -> "${(celsius * 9 / 5.0 + 32).roundToInt()}°F"
    }

    fun wind(kmh: Double): String = when (units) {
        UnitSystem.METRIC -> "${kmh.roundToInt()} km/h"
        UnitSystem.IMPERIAL -> "${(kmh * 0.621371).roundToInt()} mph"
    }

    /** "Sa 28 Nov" bzw. "Sa Nov 28". */
    fun shortDate(date: LocalDate): String = date.format(
        DateTimeFormatter.ofPattern(if (dateOrder == DateOrder.DAY_FIRST) "EEE d MMM" else "EEE MMM d", Locale.getDefault())
    ).replace(".", "")

    /** "Sa 28". */
    fun dayLabel(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())).replace(".", "")

    /** "28. Nov. 2026" bzw. "Nov. 28, 2026". */
    fun longDate(date: LocalDate): String = date.format(
        DateTimeFormatter.ofPattern(if (dateOrder == DateOrder.DAY_FIRST) "d. MMM yyyy" else "MMM d, yyyy", Locale.getDefault())
    )
}

/** Wie das Hintergrundbild aussieht und wohin es gesetzt wird. */
enum class WallpaperStyle { BANDS, STACK, LOGO }
enum class WallpaperTarget { LOCK, BOTH, HOME }

@Immutable
data class WallpaperPrefs(
    val style: WallpaperStyle = WallpaperStyle.BANDS,
    val target: WallpaperTarget = WallpaperTarget.LOCK,
    /** Beim Theme-Wechsel (auch Saison-Themes) automatisch neu setzen. */
    val followTheme: Boolean = false,
)
