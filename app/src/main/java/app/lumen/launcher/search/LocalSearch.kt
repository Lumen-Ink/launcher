package app.lumen.launcher.search

import app.lumen.launcher.data.SearchIndex

/*
 * Suche über alles außer Apps (Notizen, Aufgaben, Termine …). Reine Logik: Die Einträge werden einmal
 * vorbereitet, pro Tastendruck wird nur noch verglichen – nichts liest von Platte.
 */

/** Reihenfolge = Reihenfolge der Gruppen in den Treffern. */
enum class SearchGroup { NOTES, TASKS, EVENTS, ROUTINES, LUMEN, ANDROID }

/** [extra] = Text, der mitgesucht wird, aber weniger zählt als der Titel (Inhalt, Stichwörter). */
class SearchDoc<T>(val group: SearchGroup, val title: String, extra: String, val payload: T) {
    internal val head = SearchIndex.normalize(title)
    internal val headWords = SearchIndex.words(head)
    internal val body = SearchIndex.normalize(extra)
}

/** Treffer samt der Anfrage, zu der sie gehören: Die Suche läuft nebenher und kann hinterherhinken. */
class Found<T>(private val query: String, private val hits: List<SearchDoc<T>>) {
    /** Leer, solange für [current] noch nichts fertig ist – nie Treffer einer früheren Anfrage. */
    fun hitsFor(current: String): List<SearchDoc<T>> = if (current == query) hits else emptyList()

    /** Nur zur Anzeige (nie für Enter): Der letzte Stand bleibt stehen, bis der neue fertig ist – sonst blinkt die Liste bei jedem Buchstaben. */
    fun shownFor(current: String): List<SearchDoc<T>> = if (current.trim().length >= LocalSearch.MIN_LENGTH) hits else emptyList()
}

object LocalSearch {
    /** Ein Buchstabe träfe fast alles. */
    const val MIN_LENGTH = 2

    /**
     * Jedes Wort der Anfrage muss in Titel oder Zusatztext vorkommen. Je Gruppe die besten [perGroup]
     * Treffer; bei gleichem Rang bleibt die Reihenfolge der Eingabe (z. B. Termine nach Datum).
     */
    fun <T> find(docs: List<SearchDoc<T>>, rawQuery: String, perGroup: Int = 3): List<SearchDoc<T>> {
        val q = SearchIndex.normalize(rawQuery)
        if (q.length < MIN_LENGTH) return emptyList()
        val words = SearchIndex.words(q)
        if (words.isEmpty()) return emptyList()
        return docs.mapNotNull { doc -> rank(doc, q, words)?.let { it to doc } }
            .groupBy { it.second.group }
            .toSortedMap()
            .values
            .flatMap { group -> group.sortedBy { it.first }.take(perGroup).map { it.second } }
    }

    /** Enter öffnet nur einen Treffer, dessen Titel genau die Anfrage ist; sonst bleibt es bei der Websuche. */
    fun <T> enterHit(hits: List<SearchDoc<T>>, rawQuery: String): SearchDoc<T>? {
        val q = SearchIndex.normalize(rawQuery)
        return hits.firstOrNull { it.head == q }
    }

    private fun rank(doc: SearchDoc<*>, q: String, words: List<String>): Int? = when {
        doc.head.startsWith(q) -> 0
        words.all { w -> doc.headWords.any { it.startsWith(w) } } -> 1
        words.all { it in doc.head } -> 2
        words.all { it in doc.head || it in doc.body } -> 3
        else -> null
    }
}
