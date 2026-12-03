package app.lumen.launcher.ui.stack

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.launcher.R
import app.lumen.launcher.data.Feature
import app.lumen.launcher.data.MemoStore
import app.lumen.launcher.data.TaskStore
import app.lumen.launcher.routines.Routines
import app.lumen.launcher.search.Found
import app.lumen.launcher.search.LocalSearch
import app.lumen.launcher.search.SearchDoc
import app.lumen.launcher.search.SearchGroup
import app.lumen.launcher.system.CalEvent
import app.lumen.launcher.system.calendarEvents
import app.lumen.launcher.system.formatTime
import app.lumen.launcher.ui.components.SlabIcon
import app.lumen.launcher.ui.components.pressable
import app.lumen.launcher.ui.theme.LocalFormats
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import app.lumen.launcher.ui.windows.WindowKind
import app.lumen.launcher.ui.windows.actionText
import app.lumen.launcher.ui.windows.triggerText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Wohin ein Treffer führt. */
sealed interface SearchTarget {
    data class Note(val id: Long) : SearchTarget
    data object Tasks : SearchTarget
    data class Event(val event: CalEvent) : SearchTarget
    data class Routine(val id: Long) : SearchTarget
    data class Window(val kind: WindowKind) : SearchTarget
    /** [page] = Bereich der Lumen-Einstellungen, in der Reihenfolge ihrer Kacheln. */
    data class LumenSettings(val page: Int) : SearchTarget
    data class AndroidSettings(val action: String) : SearchTarget
}

class SearchHit(val subtitle: String, val target: SearchTarget)

private const val PAGE_THEMES = 0
private const val PAGE_WALLPAPER = 1
private const val PAGE_DISPLAY = 2
private const val PAGE_EXTRAS = 3
private const val PAGE_SYSTEM = 4

/** So weit voraus werden Termine gefunden. */
private const val EVENT_DAYS = 90L

private class Entry(val title: Int, val keywords: Int, val target: SearchTarget)

private fun android(title: Int, keywords: Int, action: String) = Entry(title, keywords, SearchTarget.AndroidSettings(action))
private fun lumen(title: Int, keywords: Int, page: Int) = Entry(title, keywords, SearchTarget.LumenSettings(page))

private val Catalog = listOf(
    lumen(R.string.find_themes, R.string.find_themes_k, PAGE_THEMES),
    lumen(R.string.find_wallpaper, R.string.find_wallpaper_k, PAGE_WALLPAPER),
    lumen(R.string.find_display, R.string.find_display_k, PAGE_DISPLAY),
    lumen(R.string.find_features, R.string.find_features_k, PAGE_EXTRAS),
    lumen(R.string.find_system, R.string.find_system_k, PAGE_SYSTEM),
    android(R.string.find_a_wifi, R.string.find_a_wifi_k, Settings.ACTION_WIFI_SETTINGS),
    android(R.string.find_a_bluetooth, R.string.find_a_bluetooth_k, Settings.ACTION_BLUETOOTH_SETTINGS),
    android(R.string.find_a_data, R.string.find_a_data_k, Settings.ACTION_DATA_USAGE_SETTINGS),
    android(R.string.find_a_airplane, R.string.find_a_airplane_k, Settings.ACTION_AIRPLANE_MODE_SETTINGS),
    android(R.string.find_a_battery, R.string.find_a_battery_k, Intent.ACTION_POWER_USAGE_SUMMARY),
    android(R.string.find_a_saver, R.string.find_a_saver_k, Settings.ACTION_BATTERY_SAVER_SETTINGS),
    android(R.string.find_a_display, R.string.find_a_display_k, Settings.ACTION_DISPLAY_SETTINGS),
    android(R.string.find_a_dream, R.string.find_a_dream_k, Settings.ACTION_DREAM_SETTINGS),
    android(R.string.find_a_sound, R.string.find_a_sound_k, Settings.ACTION_SOUND_SETTINGS),
    android(R.string.find_a_apps, R.string.find_a_apps_k, Settings.ACTION_APPLICATION_SETTINGS),
    android(R.string.find_a_storage, R.string.find_a_storage_k, Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
    android(R.string.find_a_location, R.string.find_a_location_k, Settings.ACTION_LOCATION_SOURCE_SETTINGS),
    android(R.string.find_a_date, R.string.find_a_date_k, Settings.ACTION_DATE_SETTINGS),
    android(R.string.find_a_language, R.string.find_a_language_k, Settings.ACTION_LOCALE_SETTINGS),
    android(R.string.find_a_keyboard, R.string.find_a_keyboard_k, Settings.ACTION_INPUT_METHOD_SETTINGS),
    android(R.string.find_a_security, R.string.find_a_security_k, Settings.ACTION_SECURITY_SETTINGS),
    android(R.string.find_a_accessibility, R.string.find_a_accessibility_k, Settings.ACTION_ACCESSIBILITY_SETTINGS),
    android(R.string.find_a_nfc, R.string.find_a_nfc_k, Settings.ACTION_NFC_SETTINGS),
    android(R.string.find_a_vpn, R.string.find_a_vpn_k, Settings.ACTION_VPN_SETTINGS),
    android(R.string.find_a_about, R.string.find_a_about_k, Settings.ACTION_DEVICE_INFO_SETTINGS),
)

/** Funktionen mit eigenem Fenster. Alle anderen führen zu den Schaltern unter „Extras“. */
private val Feature.window: WindowKind?
    get() = when (this) {
        Feature.NOTES -> WindowKind.NOTES
        Feature.TIMER -> WindowKind.TIMER
        Feature.CALENDAR -> WindowKind.CALENDAR
        Feature.CALCULATOR -> WindowKind.CALCULATOR
        Feature.MONITOR -> WindowKind.MONITOR
        Feature.TODAY -> WindowKind.TODAY
        Feature.TASKS -> WindowKind.TASKS
        Feature.QR -> WindowKind.QR
        Feature.VOICE -> WindowKind.VOICE
        Feature.HABITS -> WindowKind.HABITS
        Feature.PODCASTS -> WindowKind.PODCASTS
        Feature.LOCALSEND -> WindowKind.LOCALSEND
        Feature.ROUTINES -> WindowKind.ROUTINES
        Feature.HOTSPOT -> WindowKind.HOTSPOT
        else -> null
    }

/**
 * Treffer außerhalb der Apps, nach Gruppen geordnet. Geladen wird erst, wenn wirklich gesucht wird:
 * Notizen und Aufgaben einmal in ihren Speicher, Termine einmal je Suche. Ausgeschaltete Funktionen
 * liefern nichts. Vorbereiten und Vergleichen laufen neben dem Hauptthread.
 */
@Composable
fun rememberUniversalHits(query: String, features: Set<Feature>, calendarGranted: Boolean): Found<SearchHit> {
    val searching = query.trim().length >= LocalSearch.MIN_LENGTH
    val context = LocalContext.current
    val is24h = LocalFormats.current.is24h
    LaunchedEffect(searching, features) {
        if (!searching) return@LaunchedEffect
        if (Feature.NOTES in features) MemoStore.load(context)
        if (Feature.TASKS in features) TaskStore.load(context)
    }
    val memos by MemoStore.memos.collectAsStateWithLifecycle()
    val tasks by TaskStore.tasks.collectAsStateWithLifecycle()
    val routines by Routines.routines.collectAsStateWithLifecycle()
    val useEvents = searching && Feature.CALENDAR in features && calendarGranted
    val events by produceState(emptyList<CalEvent>(), useEvents) {
        value = if (useEvents) LocalDate.now().let { context.calendarEvents(it, it.plusDays(EVENT_DAYS)) } else emptyList()
    }
    // Beschreibungen der Routinen brauchen Texte aus den Ressourcen, deshalb hier statt im Hintergrund.
    // Nur neu bauen, wenn sich etwas ändert, nicht bei jeder Recomposition.
    val withRoutines = searching && Feature.ROUTINES in features
    val cache = remember(routines, is24h, withRoutines) { arrayOfNulls<List<Triple<Long, String, String>>>(1) }
    val routineTexts = cache[0] ?: if (withRoutines) {
        routines.orEmpty().map { r ->
            val what = r.actions.map { actionText(it, emptyList()) }.joinToString(", ")
            Triple(r.id, r.name.ifBlank { triggerText(r.trigger) }, triggerText(r.trigger) + " → " + what)
        }
    } else {
        emptyList()
    }
    cache[0] = routineTexts
    val docs by produceState(emptyList<SearchDoc<SearchHit>>(), memos, tasks, events, routineTexts, features, is24h, searching) {
        value = if (!searching) emptyList() else withContext(Dispatchers.Default) {
            buildList {
                if (Feature.NOTES in features) memos.orEmpty().sortedByDescending { it.updated }.forEach { m ->
                    val content = m.text + " " + m.items.joinToString(" ") { it.text }
                    val title = m.title.ifBlank { content.trim().lineSequence().first().take(60) }
                    add(SearchDoc(SearchGroup.NOTES, title, content, SearchHit(context.getString(R.string.find_note), SearchTarget.Note(m.id))))
                }
                if (Feature.TASKS in features) tasks.orEmpty().sortedBy { it.done }.forEach { t ->
                    val state = context.getString(if (t.done) R.string.find_task_done else R.string.find_task)
                    add(SearchDoc(SearchGroup.TASKS, t.text, "", SearchHit(state, SearchTarget.Tasks)))
                }
                val day = DateTimeFormatter.ofPattern("EE, dd.MM.")
                events.sortedBy { it.begin }.forEach { e ->
                    val time = if (e.allDay) "" else " · " + formatTime(e.time.hour * 60 + e.time.minute, is24h)
                    add(SearchDoc(SearchGroup.EVENTS, e.title, e.location.orEmpty(), SearchHit(e.firstDay.format(day) + time, SearchTarget.Event(e))))
                }
                val routineLabel = context.getString(R.string.routines)
                routineTexts.forEach { (id, title, text) ->
                    add(SearchDoc(SearchGroup.ROUTINES, title, "$routineLabel $text", SearchHit(text, SearchTarget.Routine(id))))
                }
                val lumenLabel = context.getString(R.string.find_lumen)
                features.sortedBy { it.ordinal }.forEach { f ->
                    val target = f.window?.let { SearchTarget.Window(it) } ?: SearchTarget.LumenSettings(PAGE_EXTRAS)
                    add(SearchDoc(SearchGroup.LUMEN, f.title, f.hint, SearchHit("$lumenLabel · ${f.hint}", target)))
                }
                val androidLabel = context.getString(R.string.find_android)
                Catalog.forEach { entry ->
                    val own = entry.target is SearchTarget.LumenSettings
                    add(
                        SearchDoc(
                            if (own) SearchGroup.LUMEN else SearchGroup.ANDROID,
                            context.getString(entry.title), context.getString(entry.keywords),
                            SearchHit(if (own) lumenLabel else androidLabel, entry.target),
                        )
                    )
                }
            }
        }
    }
    val found by produceState(Found<SearchHit>("", emptyList()), query, docs) {
        value = withContext(Dispatchers.Default) { Found(query, LocalSearch.find(docs, query)) }
    }
    return found
}

/** Manche Hersteller lassen einzelne Seiten weg – dann wenigstens die Übersicht. */
fun Context.openAndroidSettings(action: String) {
    fun open(a: String) = runCatching { startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    if (!open(action)) open(Settings.ACTION_SETTINGS)
}

/** Die Treffer unter den Apps, mit einer Überschrift je Gruppe. */
@Composable
internal fun UniversalHitList(hits: List<SearchDoc<SearchHit>>, onOpen: (SearchTarget) -> Unit) {
    val ink = SlabColors.Black
    var group: SearchGroup? = null
    Column {
        hits.forEach { doc ->
            if (doc.group != group) {
                group = doc.group
                BasicText(
                    stringResource(groupTitle(doc.group)).uppercase(),
                    style = SlabType.Label.copy(color = ink.copy(alpha = 0.6f)),
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable(onClick = { onOpen(doc.payload.target) }, pressedScale = 0.98f)
                    .border(1.5.dp, ink, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlabIcon(groupIcon(doc.group), ink, size = 20.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(doc.title, style = SlabType.SmallBold.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(doc.payload.subtitle, style = SlabType.Small.copy(color = ink.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun groupTitle(group: SearchGroup) = when (group) {
    SearchGroup.NOTES -> R.string.find_g_notes
    SearchGroup.TASKS -> R.string.find_g_tasks
    SearchGroup.EVENTS -> R.string.find_g_events
    SearchGroup.ROUTINES -> R.string.routines
    SearchGroup.LUMEN -> R.string.find_lumen
    SearchGroup.ANDROID -> R.string.find_android
}

private fun groupIcon(group: SearchGroup) = when (group) {
    SearchGroup.NOTES -> Icons.Rounded.EditNote
    SearchGroup.TASKS -> Icons.Rounded.Checklist
    SearchGroup.EVENTS -> Icons.Rounded.Event
    SearchGroup.ROUTINES -> Icons.Rounded.AutoAwesome
    SearchGroup.LUMEN -> Icons.Rounded.Tune
    SearchGroup.ANDROID -> Icons.Rounded.Settings
}
