package app.lumen.launcher.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.lumen.launcher.R
import app.lumen.launcher.data.Slab

/** Flache, satte Farbplatten + Tintenschwarz. Keine Verläufe, keine Schatten. */
object SlabColors {
    val Black = Color(0xFF111111)
    val Night = Color(0xFF161616)
    val Cream = Color(0xFFF3EEE3)
    val Orange = Color(0xFFFF6A2B)
    val Lavender = Color(0xFFC9B8FF)
    val Lime = Color(0xFFE1FF52)
    val Sky = Color(0xFF86D3FF)
}

/** Archivo Black (SIL Open Font License) – für alles, was groß ist. */
val HeavyFont = FontFamily(Font(R.font.archivo_black))

object SlabType {
    val Giant = TextStyle(fontFamily = HeavyFont, letterSpacing = (-0.04).sp, color = SlabColors.Black)
    val Display = TextStyle(fontFamily = HeavyFont, fontSize = 78.sp, lineHeight = 78.sp, letterSpacing = (-3).sp)
    val Headline = TextStyle(fontFamily = HeavyFont, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-1.6).sp)
    val Title = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-0.3).sp)
    val Body = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp)
    val Small = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
    val SmallBold = Small.copy(fontWeight = FontWeight.Bold)
    val Label = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.3.sp)
}

/** Animierte Deko über den Uhr-Bändern (nur bei Saison-Themes). */
enum class SeasonEffect { NONE, SNOW, SKI, BATS, EGGS, CONFETTI }

/** Plattenfarben im App-Stapel: Sehen, Reden, Machen, Spielen, System. */
@Immutable
data class SlabPalette(val watch: Color, val talk: Color, val make: Color, val play: Color, val system: Color)

/**
 * Ein Theme: die drei Bänder des Uhr-Bildschirms (oben, Mitte, Tür-Platte) – und bei
 * Saison-Themes zusätzlich eigene Plattenfarben, eine animierte Deko und ein eigenes Wortlogo.
 */
@Immutable
data class AccentSet(
    val id: String,
    val name: String,
    val top: Color,
    val middle: Color,
    val bottom: Color,
    val slabs: SlabPalette? = null,
    val effect: SeasonEffect = SeasonEffect.NONE,
    val wordmark: String = "lumen",
    /** Stufe innerhalb des Themes (nur Weihnachten). */
    val stage: String? = null,
    /** Menge der Deko, 1 = normal. */
    val effectAmount: Float = 1f,
) {
    /** Eindeutig pro sichtbarem Look – anders als [id], die alle Stufen eines Themes teilen. */
    val look: String get() = if (stage == null) id else "$id:$stage"

    /**
     * Dasselbe Theme ohne Schneeflocken; andere Saison-Deko bleibt. [look] ändert sich dabei nicht:
     * Der Schalter löst also weder das Intro noch "Hintergrund folgt dem Theme" aus.
     */
    fun withoutSnow(): AccentSet =
        if (effect == SeasonEffect.SNOW || effect == SeasonEffect.SKI) copy(effect = SeasonEffect.NONE) else this
}

object AccentSets {
    val all = listOf(
        AccentSet("sunset", "Abendrot", SlabColors.Orange, SlabColors.Lavender, SlabColors.Lime),
        AccentSet("lagoon", "Lagune", SlabColors.Sky, SlabColors.Cream, SlabColors.Orange),
        AccentSet("citrus", "Zitrus", SlabColors.Lime, SlabColors.Sky, SlabColors.Lavender),
        AccentSet("pastel", "Pastell", SlabColors.Lavender, SlabColors.Cream, SlabColors.Sky),
        AccentSet("papaya", "Papaya", SlabColors.Cream, SlabColors.Orange, SlabColors.Lavender),
        AccentSet("meadow", "Wiese", SlabColors.Lime, SlabColors.Lavender, SlabColors.Orange),
    )
    fun byId(id: String?): AccentSet =
        all.firstOrNull { it.id == id } ?: Seasons.all.firstOrNull { it.set.id == id }?.set ?: all.first()
}

/** Das aktive Theme – Platten, Steuerung und Deko lesen daraus. */
val LocalAccent = staticCompositionLocalOf { AccentSets.all.first() }

/** Zeit-, Temperatur-, Einheiten- und Datumsformat aus den Einstellungen. */
val LocalFormats = staticCompositionLocalOf { app.lumen.launcher.data.Formats() }

/** Hintergrund des App-Stapels. */
@Immutable
data class Palette(val bg: Color, val onBg: Color, val onBgSoft: Color, val isDark: Boolean)

object Palettes {
    val Dark = Palette(SlabColors.Night, SlabColors.Cream, SlabColors.Cream.copy(alpha = 0.55f), isDark = true)
    val Light = Palette(Color(0xFFE6E1D4), SlabColors.Black, SlabColors.Black.copy(alpha = 0.55f), isDark = false)
}

val LocalPalette = staticCompositionLocalOf { Palettes.Dark }

@Composable
fun slabColor(slab: Slab): Color {
    val p = LocalAccent.current.slabs
    return when (slab) {
        Slab.SEHEN -> p?.watch ?: SlabColors.Orange
        Slab.REDEN -> p?.talk ?: SlabColors.Lavender
        Slab.MACHEN -> p?.make ?: SlabColors.Lime
        Slab.SPIELEN -> p?.play ?: SlabColors.Sky
        Slab.SYSTEM -> p?.system ?: SlabColors.Cream
    }
}

@Composable
fun slabTitle(slab: Slab): String = stringResource(
    when (slab) {
        Slab.SEHEN -> R.string.slab_watch
        Slab.REDEN -> R.string.slab_talk
        Slab.MACHEN -> R.string.slab_make
        Slab.SPIELEN -> R.string.slab_play
        Slab.SYSTEM -> R.string.slab_system
    }
)
