package app.lumen.launcher.data

import java.text.Normalizer
import java.util.Locale

/**
 * Tolerante Suche: "oe"/"ö", Groß/Klein, Akzente egal.
 * Ranking: exakt > Präfix > Wortanfang > Initialen ("gm" → Google Maps) > enthält > Fuzzy.
 */
object SearchIndex {

    private val marks = Regex("\\p{Mn}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(marks, "")
            .lowercase(Locale.ROOT)
            .replace("ß", "ss")
            .trim()

    fun words(normalized: String): List<String> =
        normalized.split(separators).filter { it.isNotEmpty() }

    fun search(apps: List<AppEntry>, rawQuery: String): List<AppEntry> {
        val q = normalize(rawQuery)
        if (q.isEmpty()) return apps
        val qCompact = words(q).joinToString("")
        if (qCompact.isEmpty()) return apps
        return apps.asSequence()
            .mapNotNull { app -> score(app, q, qCompact)?.let { it to app } }
            .sortedWith(compareBy<Pair<Int, AppEntry>> { it.first }.thenBy { it.second.label.length })
            .map { it.second }
            .toList()
    }

    private fun score(app: AppEntry, q: String, qc: String): Int? = when {
        app.searchKey == q -> 0
        app.searchKey.startsWith(q) || app.compact.startsWith(qc) -> 1
        app.words.any { it.startsWith(qc) } -> 2
        qc.length >= 2 && app.initials.startsWith(qc) -> 3
        app.compact.contains(qc) -> 4
        qc.length >= 3 && isSubsequence(qc, app.compact) -> 5
        else -> null
    }

    private fun isSubsequence(needle: String, haystack: String): Boolean {
        var i = 0
        for (c in haystack) {
            if (c == needle[i]) i++
            if (i == needle.length) return true
        }
        return false
    }
}
