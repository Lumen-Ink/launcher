package app.lumen.launcher.podcast

import android.content.Context
import android.util.Xml
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import app.lumen.launcher.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.URLEncoder
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
data class Podcast(val feedUrl: String, val title: String, val author: String?, val image: String?)

@Immutable
data class Episode(
    val id: String,
    val title: String,
    val audioUrl: String,
    val publishedMs: Long?,
    val durationSec: Long?,
    val description: String?,
    val image: String?,
)

/** Abos, Episoden-Fortschritt und Feed-Abruf. Alles lokal gespeichert, kein Konto nötig. */
class PodcastRepository(context: Context) {

    private val prefs = context.getSharedPreferences("lumen_podcasts", Context.MODE_PRIVATE)

    private val _subscriptions = MutableStateFlow(readSubscriptions())
    val subscriptions: StateFlow<List<Podcast>> = _subscriptions.asStateFlow()

    private val _progress = MutableStateFlow<Map<String, Pair<Long, Long>>>(readProgress())
    /** Episoden-ID → (Position ms, Dauer ms). */
    val progress: StateFlow<Map<String, Pair<Long, Long>>> = _progress.asStateFlow()

    fun isSubscribed(feedUrl: String) = _subscriptions.value.any { it.feedUrl == feedUrl }

    fun subscribe(podcast: Podcast) {
        if (isSubscribed(podcast.feedUrl)) return
        val next = _subscriptions.value + podcast
        _subscriptions.value = next
        saveSubscriptions(next)
    }

    fun unsubscribe(feedUrl: String) {
        val next = _subscriptions.value.filterNot { it.feedUrl == feedUrl }
        _subscriptions.value = next
        saveSubscriptions(next)
    }

    fun saveProgress(episodeId: String, positionMs: Long, durationMs: Long) {
        val next = _progress.value + (episodeId to (positionMs to durationMs))
        _progress.value = next
        prefs.edit {
            putString(KEY_PROGRESS, JSONObject().apply {
                next.forEach { (id, p) -> put(id, JSONArray().put(p.first).put(p.second)) }
            }.toString())
        }
    }

    /** Ab hier weiterhören; fast fertig gehörte Episoden starten von vorn. */
    fun resumePosition(episodeId: String): Long {
        val (pos, dur) = _progress.value[episodeId] ?: return 0L
        return if (dur > 0 && pos > dur - 30_000) 0L else pos
    }

    suspend fun fetch(feedUrl: String): Pair<Podcast, List<Episode>> = withContext(Dispatchers.IO) {
        FeedParser.parse(feedUrl, Http.getText(feedUrl))
    }

    /** Podcast-Verzeichnis (Apple, frei zugänglich) – liefert die RSS-Adressen zur Suche. */
    suspend fun search(term: String): List<Podcast> = withContext(Dispatchers.IO) {
        val country = Locale.getDefault().country.ifBlank { "DE" }
        val url = "https://itunes.apple.com/search?media=podcast&limit=25&country=$country&term=" +
            URLEncoder.encode(term, "UTF-8")
        val results = JSONObject(Http.getText(url)).optJSONArray("results") ?: JSONArray()
        (0 until results.length()).mapNotNull { i ->
            val o = results.getJSONObject(i)
            val feed = o.optString("feedUrl").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Podcast(
                feedUrl = feed,
                title = o.optString("collectionName"),
                author = o.optString("artistName").takeIf { it.isNotBlank() },
                image = o.optString("artworkUrl600").takeIf { it.isNotBlank() }
                    ?: o.optString("artworkUrl100").takeIf { it.isNotBlank() },
            )
        }
    }

    private fun readSubscriptions(): List<Podcast> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_SUBS, "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Podcast(
                o.getString("url"), o.optString("title"),
                o.optString("author").takeIf { it.isNotBlank() },
                o.optString("image").takeIf { it.isNotBlank() },
            )
        }
    }.getOrDefault(emptyList())

    private fun saveSubscriptions(list: List<Podcast>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("url", it.feedUrl).put("title", it.title).put("author", it.author ?: "").put("image", it.image ?: ""))
        }
        prefs.edit { putString(KEY_SUBS, arr.toString()) }
    }

    private fun readProgress(): Map<String, Pair<Long, Long>> = runCatching {
        val o = JSONObject(prefs.getString(KEY_PROGRESS, "{}"))
        o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { it.getLong(0) to it.getLong(1) } }
    }.getOrDefault(emptyMap())

    private companion object {
        const val KEY_SUBS = "subscriptions"
        const val KEY_PROGRESS = "progress"
    }
}

/** RSS 2.0 + iTunes-Erweiterungen (Standard für Podcasts). */
private object FeedParser {
    private const val ITUNES = "http://www.itunes.com/dtds/podcast-1.0.dtd"

    fun parse(feedUrl: String, xml: String): Pair<Podcast, List<Episode>> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(xml.reader())

        var title = ""
        var author: String? = null
        var image: String? = null
        val episodes = ArrayList<Episode>()

        var inItem = false
        var inImage = false
        var eTitle = ""; var eUrl: String? = null; var eGuid: String? = null; var eDate: Long? = null
        var eDuration: Long? = null; var eDesc: String? = null; var eImage: String? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val name = parser.name
                val ns = parser.namespace
                when {
                    name == "item" -> {
                        inItem = true
                        eTitle = ""; eUrl = null; eGuid = null; eDate = null; eDuration = null; eDesc = null; eImage = null
                    }
                    name == "image" && ns == ITUNES -> {
                        val href = parser.getAttributeValue(null, "href")
                        if (inItem) eImage = href else if (image == null) image = href
                    }
                    name == "image" && ns.isNullOrEmpty() && !inItem -> inImage = true
                    name == "url" && inImage -> if (image == null) image = parser.nextText().trim()
                    name == "title" && ns.isNullOrEmpty() -> {
                        val t = parser.nextText().trim()
                        if (inItem) eTitle = t else if (!inImage && title.isEmpty()) title = t
                    }
                    name == "author" && ns == ITUNES && !inItem -> author = parser.nextText().trim()
                    inItem && name == "enclosure" -> {
                        val type = parser.getAttributeValue(null, "type").orEmpty()
                        val url = parser.getAttributeValue(null, "url")
                        if (url != null && (type.isEmpty() || type.startsWith("audio") || type.startsWith("video"))) eUrl = url
                    }
                    inItem && name == "guid" -> eGuid = parser.nextText().trim()
                    inItem && name == "pubDate" -> eDate = parseDate(parser.nextText())
                    inItem && name == "duration" && ns == ITUNES -> eDuration = parseDuration(parser.nextText())
                    inItem && (name == "summary" && ns == ITUNES || name == "description" && ns.isNullOrEmpty()) ->
                        if (eDesc == null) eDesc = stripHtml(parser.nextText())
                }
            } else if (event == XmlPullParser.END_TAG) {
                when (parser.name) {
                    "item" -> {
                        inItem = false
                        eUrl?.let { url ->
                            episodes += Episode(
                                id = eGuid?.takeIf { it.isNotBlank() } ?: url,
                                title = eTitle,
                                audioUrl = url,
                                publishedMs = eDate,
                                durationSec = eDuration,
                                description = eDesc,
                                image = eImage,
                            )
                        }
                    }
                    "image" -> inImage = false
                }
            }
            event = parser.next()
        }
        return Podcast(feedUrl, title.ifBlank { feedUrl }, author, image) to
            episodes.sortedByDescending { it.publishedMs ?: 0L }
    }

    private fun parseDate(text: String): Long? = runCatching {
        ZonedDateTime.parse(text.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
    }.getOrNull()

    /** "3725", "62:05" oder "1:02:05" → Sekunden. */
    private fun parseDuration(text: String): Long? {
        val parts = text.trim().split(':').mapNotNull { it.trim().toDoubleOrNull()?.toLong() }
        if (parts.isEmpty()) return null
        return parts.fold(0L) { acc, v -> acc * 60 + v }
    }

    private fun stripHtml(text: String): String =
        android.text.Html.fromHtml(text, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()
}
