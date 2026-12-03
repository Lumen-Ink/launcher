package app.lumen.launcher.ui.control

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import app.lumen.launcher.data.Feature
import app.lumen.launcher.system.ControlState
import app.lumen.launcher.ui.windows.WindowKind

/** Alle Kacheln der Steuerung: Schalter und Werkzeuge. Der Name wird gespeichert, also nicht umbenennen. */
enum class ControlTile(
    val label: String,
    val icon: ImageVector,
    val feature: Feature? = null,
    val window: WindowKind? = null,
    val active: (ControlState) -> Boolean = { false },
) {
    WIFI("WLAN", Icons.Rounded.Wifi, active = { it.wifi }),
    BLUETOOTH("Bluetooth", Icons.Rounded.Bluetooth, active = { it.bluetooth }),
    DATA("Daten", Icons.Rounded.SwapVert, active = { it.data }),
    AIRPLANE("Flugmodus", Icons.Rounded.AirplanemodeActive, active = { it.airplane }),
    DARK("Dunkel", Icons.Rounded.DarkMode, active = { it.dark }),
    MUTE("Lautlos", Icons.AutoMirrored.Rounded.VolumeOff, active = { it.muted }),
    DND("Ruhe", Icons.Rounded.DoNotDisturbOn, active = { it.dnd }),
    TORCH("Licht", Icons.Rounded.FlashlightOn, active = { it.torch }),
    // An/aus über Shizuku. Der Zustand kommt aus Hotspot.state, nicht aus ControlState (siehe ControlPanel).
    HOTSPOT("Hotspot", Icons.Rounded.WifiTethering, Feature.HOTSPOT),

    TODAY("Heute", Icons.Rounded.Today, Feature.TODAY, WindowKind.TODAY),
    TASKS("Aufgaben", Icons.Rounded.Checklist, Feature.TASKS, WindowKind.TASKS),
    NOTES("Notizen", Icons.Rounded.EditNote, Feature.NOTES, WindowKind.NOTES),
    TIMER("Timer", Icons.Rounded.Timer, Feature.TIMER, WindowKind.TIMER),
    CALENDAR("Kalender", Icons.Rounded.Event, Feature.CALENDAR, WindowKind.CALENDAR),
    CALCULATOR("Rechner", Icons.Rounded.Calculate, Feature.CALCULATOR, WindowKind.CALCULATOR),
    QR("QR-Code", Icons.Rounded.QrCodeScanner, Feature.QR, WindowKind.QR),
    VOICE("Aufnahme", Icons.Rounded.Mic, Feature.VOICE, WindowKind.VOICE),
    HABITS("Ziele", Icons.Rounded.TaskAlt, Feature.HABITS, WindowKind.HABITS),
    LOCALSEND("LocalSend", Icons.Rounded.SwapHoriz, Feature.LOCALSEND, WindowKind.LOCALSEND),
    ROUTINES("Routinen", Icons.Rounded.AutoAwesome, Feature.ROUTINES, WindowKind.ROUTINES),
    MONITOR("Monitor", Icons.Rounded.Memory, Feature.MONITOR, WindowKind.MONITOR);

    /** WLAN, Bluetooth und Hotspot haben eine eigene Seite. */
    val hasDetails: Boolean get() = this == WIFI || this == BLUETOOTH || this == HOTSPOT
    val isSwitch: Boolean get() = window == null
}

enum class TileArea(val title: String) { TOP("Oben"), MORE("Werkzeuge"), HIDDEN("Ausgeblendet") }

/** Welche Kachel wo liegt. Jede Kachel kommt genau einmal vor, auch wenn ihre Funktion gerade aus ist. */
@Immutable
data class TileLayout(val areas: Map<TileArea, List<ControlTile>>) {

    operator fun get(area: TileArea): List<ControlTile> = areas[area].orEmpty()

    /**
     * Verschiebt [tile] an die Stelle [index] der sichtbaren Kacheln von [area]. Unsichtbare
     * (ihre Funktion ist aus) behalten ihren Platz. Ist "Oben" voll, ändert sich nichts.
     */
    fun move(tile: ControlTile, area: TileArea, index: Int, visible: (ControlTile) -> Boolean): TileLayout {
        val without = areas.mapValues { (_, list) -> list - tile }
        val target = without[area].orEmpty()
        val shown = target.filter(visible)
        if (area == TileArea.TOP && shown.size >= MAX_TOP) return this
        val before = shown.getOrNull(index.coerceAtLeast(0))
        val at = if (before == null) target.size else target.indexOf(before)
        return TileLayout(without + (area to target.take(at) + tile + target.drop(at)))
    }

    fun encode(): String = TileArea.entries.joinToString(";") { area -> area.name + ":" + this[area].joinToString(",") { it.name } }

    companion object {
        /** Mehr würde die erste Stufe der Steuerung zu hoch machen. */
        const val MAX_TOP = 12

        val Default = TileLayout(
            mapOf(
                TileArea.TOP to ControlTile.entries.filter { it.isSwitch },
                TileArea.MORE to ControlTile.entries.filterNot { it.isSwitch },
                TileArea.HIDDEN to emptyList(),
            )
        )

        /** Unbekanntes wird übersprungen, neue Kacheln kommen ans Ende ihres üblichen Bereichs. */
        fun decode(text: String?): TileLayout {
            if (text.isNullOrBlank()) return Default
            val used = HashSet<ControlTile>()
            val areas = TileArea.entries.associateWith { ArrayList<ControlTile>() }
            text.split(";").forEach { part ->
                val area = TileArea.entries.firstOrNull { it.name == part.substringBefore(":") } ?: return@forEach
                part.substringAfter(":", "").split(",").forEach { name ->
                    val tile = ControlTile.entries.firstOrNull { it.name == name }
                    if (tile != null && used.add(tile)) areas.getValue(area) += tile
                }
            }
            ControlTile.entries.filter { it !in used }.forEach { tile ->
                areas.getValue(if (tile.isSwitch) TileArea.TOP else TileArea.MORE) += tile
            }
            return TileLayout(areas)
        }
    }
}
