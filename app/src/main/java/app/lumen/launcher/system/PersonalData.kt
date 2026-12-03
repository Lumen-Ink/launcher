package app.lumen.launcher.system

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

fun Context.granted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

// ---------- Kontakte: werden nur für die aktuelle Suche gelesen und nirgends gespeichert ----------

@Immutable
data class Contact(val name: String, val number: String)

suspend fun Context.findContacts(query: String, limit: Int = 3): List<Contact> = withContext(Dispatchers.IO) {
    if (query.length < 2 || !granted(Manifest.permission.READ_CONTACTS)) return@withContext emptyList()
    runCatching {
        val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(query))
        val columns = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
        val found = LinkedHashMap<String, Contact>()
        contentResolver.query(uri, columns, null, null, null)?.use { c ->
            while (c.moveToNext() && found.size < limit) {
                val name = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                // Dieselbe Nummer steht oft mehrfach im Adressbuch (z. B. Google und WhatsApp).
                found.putIfAbsent(name + number.filter { it.isDigit() || it == '+' }, Contact(name, number))
            }
        }
        found.values.toList()
    }.getOrDefault(emptyList())
}

/** Öffnet die Telefon-App mit der Nummer. Angerufen wird erst, wenn man dort tippt. */
fun dialIntent(number: String) = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
fun messageIntent(number: String) = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))

// ---------- Kalender (nur lesen; Neues und Änderungen passieren in der Kalender-App) ----------

@Immutable
data class CalEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val color: Int,
    val location: String?,
) {
    // Ganztägige Termine speichert Android in UTC. In Ortszeit gelesen lägen sie oft am falschen Tag.
    private val zone: ZoneId get() = if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()
    val firstDay: LocalDate get() = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()

    /** Das Ende zählt nicht mehr dazu: Ein Termin bis 0 Uhr gehört nicht zum nächsten Tag. */
    val lastDay: LocalDate get() = Instant.ofEpochMilli(maxOf(begin, end - 1)).atZone(zone).toLocalDate()
    val time: LocalTime get() = Instant.ofEpochMilli(begin).atZone(ZoneId.systemDefault()).toLocalTime()

    fun isOn(day: LocalDate) = day in firstDay..lastDay
}

/** Termine im Zeitraum (beide Tage eingeschlossen) aus allen sichtbaren Kalendern. */
suspend fun Context.calendarEvents(from: LocalDate, to: LocalDate): List<CalEvent> = withContext(Dispatchers.IO) {
    if (!granted(Manifest.permission.READ_CALENDAR)) return@withContext emptyList()
    runCatching {
        val zone = ZoneId.systemDefault()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            // Je ein Tag Puffer wegen der UTC-Tage; danach wird genau gefiltert.
            ContentUris.appendId(this, from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            ContentUris.appendId(this, to.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli())
        }.build()
        val columns = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.EVENT_LOCATION,
        )
        val events = ArrayList<CalEvent>()
        contentResolver.query(
            uri, columns, "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                events += CalEvent(
                    c.getLong(0), c.getString(1)?.trim().orEmpty().ifEmpty { "Ohne Titel" }, c.getLong(2), c.getLong(3),
                    c.getInt(4) != 0, c.getInt(5), c.getString(6)?.trim()?.ifEmpty { null },
                )
            }
        }
        events.filter { it.firstDay <= to && it.lastDay >= from }
            .sortedWith(compareByDescending<CalEvent> { it.allDay }.thenBy { it.begin })
    }.getOrDefault(emptyList())
}

/** Der nächste Termin mit Uhrzeit in den kommenden 24 Stunden. */
suspend fun Context.nextEvent(): CalEvent? {
    val now = System.currentTimeMillis()
    val today = LocalDate.now()
    return calendarEvents(today, today.plusDays(1))
        .filter { !it.allDay && it.begin >= now && it.begin < now + 24 * 3_600_000L }
        .minByOrNull { it.begin }
}

fun openEventIntent(event: CalEvent): Intent =
    Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id))
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end)

fun newEventIntent(day: LocalDate): Intent {
    val start = day.atTime(LocalTime.now().plusHours(1).withMinute(0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    return Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000L)
}
