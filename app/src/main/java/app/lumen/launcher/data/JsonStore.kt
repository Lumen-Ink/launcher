package app.lumen.launcher.data

import android.content.Context
import android.util.AtomicFile
import app.lumen.launcher.system.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Kleine Liste als JSON-Datei im noBackup-Ordner, gelangt also nicht ins Cloud-Backup.
 * Wie beim MemoStore: Änderungen laufen nacheinander, werden atomar geschrieben, und
 * eine unlesbare Datei wird nie überschrieben, sondern zur Seite gelegt.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class JsonStore<T>(
    private val name: String,
    private val read: (JSONObject) -> T?,
    private val write: (T) -> JSONObject,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val _items = MutableStateFlow<List<T>?>(null)

    /** null = noch nicht geladen. */
    val items: StateFlow<List<T>?> = _items.asStateFlow()

    fun load(context: Context) {
        val dir = context.applicationContext.noBackupFilesDir
        scope.launch { ensureLoaded(dir) }
    }

    suspend fun loaded(context: Context): List<T> {
        load(context)
        return items.filterNotNull().first()
    }

    fun edit(context: Context, change: (List<T>) -> List<T>) {
        val dir = context.applicationContext.noBackupFilesDir
        scope.launch {
            ensureLoaded(dir)
            val next = change(_items.value.orEmpty())
            if (next == _items.value) return@launch
            _items.value = next
            save(dir, next)
        }
    }

    /** Schreibt den geladenen Stand neu, auch ohne Änderung – z. B. um ein altes Format einmalig zu ersetzen. */
    fun rewrite(context: Context) {
        val dir = context.applicationContext.noBackupFilesDir
        scope.launch {
            ensureLoaded(dir)
            save(dir, _items.value.orEmpty())
        }
    }

    private fun ensureLoaded(dir: File) {
        if (_items.value != null) return
        val path = File(dir, "$name.json")
        _items.value = try {
            val text = runCatching { AtomicFile(path).openRead() }.getOrNull()?.use { it.readBytes().decodeToString() }
            if (text == null) emptyList() else JSONArray(text).let { a -> (0 until a.length()).mapNotNull { read(a.getJSONObject(it)) } }
        } catch (e: Exception) {
            DebugLog.log("STORE", "$name unlesbar: ${e.javaClass.simpleName}")
            path.renameTo(File(dir, "$name-defekt-${System.currentTimeMillis()}.json"))
            emptyList()
        }
    }

    private fun save(dir: File, items: List<T>) {
        val atomic = AtomicFile(File(dir, "$name.json"))
        val bytes = JSONArray().apply { items.forEach { put(write(it)) } }.toString().toByteArray()
        val out = runCatching { atomic.startWrite() }.getOrNull() ?: return
        try {
            out.write(bytes)
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            DebugLog.log("STORE", "$name nicht gespeichert: ${e.javaClass.simpleName}")
        }
    }
}

/** Tägliches Ziel. [days] = erledigte Tage als Tage seit 1970. */
data class Habit(val id: Long, val name: String, val days: Set<Long>) {
    fun doneOn(day: LocalDate) = day.toEpochDay() in days

    /** Tage am Stück. Heute zählt mit, bricht die Serie aber nicht, solange der Tag noch läuft. */
    fun streak(today: LocalDate): Int {
        var day = today.toEpochDay()
        if (day !in days) day--
        var count = 0
        while (day in days) {
            count++
            day--
        }
        return count
    }
}

/** Einmalige Aufgabe. Bewusst getrennt von den Listen in den Notizen. */
data class Task(val id: Long, val text: String, val done: Boolean)

object TaskStore {
    private val store = JsonStore(
        "tasks",
        read = { o -> Task(o.getLong("id"), o.getString("text"), o.getBoolean("done")) },
        write = { t -> JSONObject().put("id", t.id).put("text", t.text).put("done", t.done) },
    )
    val tasks: StateFlow<List<Task>?> get() = store.items

    fun load(context: Context) = store.load(context)

    fun add(context: Context, text: String) {
        val clean = text.trim().take(300)
        if (clean.isNotEmpty()) store.edit(context) { it + Task(MemoStore.newId(), clean, false) }
    }

    fun toggle(context: Context, id: Long) = store.edit(context) { list -> list.map { if (it.id == id) it.copy(done = !it.done) else it } }
    fun delete(context: Context, id: Long) = store.edit(context) { list -> list.filterNot { it.id == id } }
    fun clearDone(context: Context) = store.edit(context) { list -> list.filterNot { it.done } }
}

object HabitStore {
    /** Etwas mehr als zwei Jahre reichen für jede Serie, und die Datei bleibt klein. */
    private const val KEEP_DAYS = 800L

    private val store = JsonStore(
        "habits",
        read = { o ->
            val days = o.getJSONArray("days")
            Habit(o.getLong("id"), o.getString("name"), (0 until days.length()).mapTo(HashSet()) { days.getLong(it) })
        },
        write = { h -> JSONObject().put("id", h.id).put("name", h.name).put("days", JSONArray(h.days.sorted())) },
    )
    val habits: StateFlow<List<Habit>?> get() = store.items

    fun load(context: Context) = store.load(context)

    fun add(context: Context, name: String) {
        val clean = name.trim().take(60)
        if (clean.isNotEmpty()) store.edit(context) { it + Habit(MemoStore.newId(), clean, emptySet()) }
    }

    fun toggle(context: Context, id: Long, day: LocalDate) = store.edit(context) { list ->
        val key = day.toEpochDay()
        list.map { h ->
            if (h.id != id) h
            else h.copy(days = (if (key in h.days) h.days - key else h.days + key).filterTo(HashSet()) { it > key - KEEP_DAYS })
        }
    }

    fun delete(context: Context, id: Long) = store.edit(context) { list -> list.filterNot { it.id == id } }
}
