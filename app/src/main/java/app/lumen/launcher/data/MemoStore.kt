package app.lumen.launcher.data

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.Immutable
import app.lumen.launcher.system.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@Immutable
data class MemoItem(val id: Long, val text: String, val done: Boolean)

/** Eine Notiz ([isList] = false, Inhalt in [text]) oder eine Liste zum Abhaken. */
@Immutable
data class Memo(
    val id: Long,
    val title: String,
    val text: String = "",
    val isList: Boolean = false,
    val items: List<MemoItem> = emptyList(),
    val updated: Long = System.currentTimeMillis(),
) {
    val isEmpty: Boolean get() = title.isBlank() && text.isBlank() && items.all { it.text.isBlank() }
}

/**
 * Notizen und Listen. Liegen im noBackup-Ordner, gelangen also nicht ins Cloud-Backup.
 * Alle Änderungen laufen nacheinander und werden atomar geschrieben (nie eine halbe Datei).
 */
@OptIn(ExperimentalCoroutinesApi::class)
object MemoStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var file: AtomicFile? = null
    private var lastId = 0L

    private val _memos = MutableStateFlow<List<Memo>?>(null)
    /** null = noch nicht geladen. */
    val memos: StateFlow<List<Memo>?> = _memos.asStateFlow()

    /** Eindeutig, auch wenn mehrere in derselben Millisekunde entstehen. */
    @Synchronized
    fun newId(): Long = maxOf(System.currentTimeMillis(), lastId + 1).also { lastId = it }

    /** Lädt beim ersten Aufruf, danach passiert nichts. */
    fun load(context: Context) {
        val dir = context.applicationContext.noBackupFilesDir
        scope.launch { ensureLoaded(dir) }
    }

    private fun ensureLoaded(dir: File) {
        if (_memos.value != null) return
        val path = File(dir, "memos.json")
        val atomic = AtomicFile(path)
        file = atomic
        _memos.value = try {
            val text = runCatching { atomic.openRead() }.getOrNull()?.use { it.readBytes().decodeToString() }
            if (text == null) emptyList() else parse(text)
        } catch (e: Exception) {
            // Unlesbares nie überschreiben, sondern zur Seite legen.
            DebugLog.log("MEMO", "Datei unlesbar: ${e.javaClass.simpleName}")
            path.renameTo(File(dir, "memos-defekt-${System.currentTimeMillis()}.json"))
            emptyList()
        }
    }

    private fun edit(context: Context, change: (List<Memo>) -> List<Memo>) {
        val dir = context.applicationContext.noBackupFilesDir
        scope.launch {
            ensureLoaded(dir)
            val next = change(_memos.value.orEmpty())
            _memos.value = next
            write(next)
        }
    }

    fun save(context: Context, memo: Memo) = edit(context) { list ->
        val current = memo.copy(updated = System.currentTimeMillis())
        if (list.any { it.id == memo.id }) list.map { if (it.id == memo.id) current else it } else list + current
    }

    fun delete(context: Context, id: Long) = edit(context) { list -> list.filterNot { it.id == id } }

    fun addNote(context: Context, text: String) = save(context, Memo(newId(), title = "", text = text))

    private fun write(memos: List<Memo>) {
        val atomic = file ?: return
        val bytes = JSONArray().apply {
            memos.forEach { m ->
                put(
                    JSONObject().put("id", m.id).put("title", m.title).put("text", m.text).put("list", m.isList)
                        .put("updated", m.updated)
                        .put("items", JSONArray().apply {
                            m.items.forEach { put(JSONObject().put("id", it.id).put("text", it.text).put("done", it.done)) }
                        })
                )
            }
        }.toString().toByteArray()
        val out = runCatching { atomic.startWrite() }.getOrNull() ?: return
        try {
            out.write(bytes)
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            DebugLog.log("MEMO", "Speichern fehlgeschlagen: ${e.javaClass.simpleName}")
        }
    }

    private fun parse(text: String): List<Memo> {
        val array = JSONArray(text)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val items = o.getJSONArray("items")
            Memo(
                id = o.getLong("id"),
                title = o.getString("title"),
                text = o.getString("text"),
                isList = o.getBoolean("list"),
                items = (0 until items.length()).map { k ->
                    items.getJSONObject(k).let { MemoItem(it.getLong("id"), it.getString("text"), it.getBoolean("done")) }
                },
                updated = o.getLong("updated"),
            )
        }
    }
}
