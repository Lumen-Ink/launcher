package app.lumen.launcher.media

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import androidx.core.content.edit
import app.lumen.launcher.net.Http
import app.lumen.launcher.podcast.Episode
import app.lumen.launcher.system.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** Eine offline gespeicherte Folge. [path] ist die Mediadatei. */
data class DownloadedMedia(
    val id: String,
    val kind: MediaKind,
    val title: String,
    val subtitle: String?,
    val artwork: String?,
    val path: String,
    val bytes: Long,
    val addedMs: Long,
)

/**
 * Lokale Downloads im app-eigenen Verzeichnis – keine Berechtigung, kein Konto, kein Cloud-Dienst.
 */
object Downloads {

    private const val KEY_ITEMS = "items"

    private val _items = MutableStateFlow<List<DownloadedMedia>>(emptyList())
    val items: StateFlow<List<DownloadedMedia>> = _items.asStateFlow()

    /** id → Fortschritt 0..1 (−1 = Größe unbekannt). */
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    private var prefs: SharedPreferences? = null
    private var musicDir: File? = null

    fun init(context: Context) {
        val app = context.applicationContext
        prefs = app.getSharedPreferences("lumen_downloads", Context.MODE_PRIVATE)
        musicDir = dir(app, Environment.DIRECTORY_MUSIC)
        _items.value = read()
        DebugLog.log("DL", "initialisiert: ${_items.value.size} Dateien")
    }

    private fun dir(context: Context, type: String): File {
        val base = context.getExternalFilesDir(type) ?: context.filesDir
        return File(base, "Lumen").apply { mkdirs() }
    }

    fun ofKind(kind: MediaKind): List<DownloadedMedia> = _items.value.filter { it.kind == kind }

    fun get(id: String): DownloadedMedia? = _items.value.firstOrNull { it.id == id }

    fun isDownloaded(id: String): Boolean = get(id) != null

    fun delete(id: String) {
        val item = get(id) ?: return
        runCatching {
            File(item.path).delete()
        }.onFailure { DebugLog.log("DL", "Löschen fehlgeschlagen: ${it.message}") }
        _items.value = _items.value.filterNot { it.id == id }
        persist()
        DebugLog.log("DL", "gelöscht: ${item.title}")
    }

    /** Podcast-Folge offline speichern. Die id wird mit "pod:" namespace-getrennt. */
    suspend fun downloadPodcast(context: Context, episode: Episode, podcastTitle: String, podcastImage: String? = null) {
        val id = podcastId(episode.id)
        if (isDownloaded(id)) return
        withContext(Dispatchers.IO) {
            val dir = musicDir ?: dir(context, Environment.DIRECTORY_MUSIC)
            val file = File(dir, safeId(id) + extOf(episode.audioUrl))
            try {
                setProgress(id, 0f)
                downloadToFile(episode.audioUrl, file, id)
                add(
                    DownloadedMedia(
                        id, MediaKind.PODCAST, episode.title, podcastTitle,
                        episode.image ?: podcastImage, file.absolutePath, file.length(), System.currentTimeMillis(),
                    )
                )
                DebugLog.log("DL", "Podcast fertig: ${episode.title}")
            } finally {
                clearProgress(id)
            }
        }
    }

    fun podcastId(episodeId: String): String = "pod:$episodeId"

    // ---------- Datei & Speicher ----------

    private suspend fun downloadToFile(url: String, file: File, id: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", Http.USER_AGENT)
            .build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
            val body = response.body ?: throw java.io.IOException("leere Antwort")
            val total = body.contentLength()
            val stream = body.byteStream()
            FileOutputStream(file).use { out ->
                val buffer = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    done += read
                    if (total > 0) setProgress(id, (done.toFloat() / total).coerceIn(0f, 1f))
                }
            }
        }
    }

    private fun setProgress(id: String, fraction: Float) {
        _progress.value = _progress.value + (id to fraction)
    }

    private fun clearProgress(id: String) {
        _progress.value = _progress.value - id
    }

    private fun add(item: DownloadedMedia) {
        _items.value = listOf(item) + _items.value.filterNot { it.id == item.id }
        persist()
    }

    private fun persist() {
        val arr = JSONArray()
        _items.value.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("kind", it.kind.name)
                    .put("title", it.title)
                    .put("subtitle", it.subtitle ?: "")
                    .put("artwork", it.artwork ?: "")
                    .put("path", it.path)
                    .put("bytes", it.bytes)
                    .put("added", it.addedMs),
            )
        }
        prefs?.edit { putString(KEY_ITEMS, arr.toString()) }
    }

    private fun read(): List<DownloadedMedia> = runCatching {
        val arr = JSONArray(prefs?.getString(KEY_ITEMS, "[]") ?: "[]")
        (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { it.optString("kind") == MediaKind.PODCAST.name }
            .map { o ->
            DownloadedMedia(
                id = o.getString("id"),
                kind = MediaKind.PODCAST,
                title = o.optString("title"),
                subtitle = o.optString("subtitle").takeIf { it.isNotBlank() },
                artwork = o.optString("artwork").takeIf { it.isNotBlank() },
                path = o.getString("path"),
                bytes = o.optLong("bytes"),
                addedMs = o.optLong("added"),
            )
        }.filter { File(it.path).exists() }
    }.getOrDefault(emptyList())

    private fun extOf(url: String): String {
        val name = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val ext = name.substringAfterLast('.', "")
        return if (ext.isNotEmpty() && ext.length <= 5 && ext.all { it.isLetterOrDigit() }) ".$ext" else ".bin"
    }

    private fun safeId(id: String): String {
        val clean = id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(48).trim('_')
        return (clean.ifBlank { "item" }) + "_" + Integer.toHexString(id.hashCode())
    }
}
