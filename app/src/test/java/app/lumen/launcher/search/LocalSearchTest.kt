package app.lumen.launcher.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSearchTest {
    private fun doc(title: String, extra: String = "", group: SearchGroup = SearchGroup.NOTES) =
        SearchDoc(group, title, extra, title)

    private fun titles(docs: List<SearchDoc<String>>, query: String) = LocalSearch.find(docs, query).map { it.title }

    @Test
    fun titleBeatsBody() {
        val docs = listOf(doc("Ideen", "Einkauf planen"), doc("Großer Einkauf"), doc("Einkauf"))
        assertEquals(listOf("Einkauf", "Großer Einkauf", "Ideen"), titles(docs, "einkauf"))
    }

    @Test
    fun allWordsMustMatchAndUmlautsAreTolerated() {
        val docs = listOf(doc("Über Zahnarzt", "Dienstag"), doc("Zahnarzt"))
        assertEquals(listOf("Über Zahnarzt"), titles(docs, "uber dienstag"))
    }

    @Test
    fun limitedPerGroupAndGroupsInFixedOrder() {
        val docs = listOf(doc("Ton", group = SearchGroup.ANDROID)) + (1..5).map { doc("Ton $it") }
        assertEquals(listOf("Ton 1", "Ton 2", "Ton 3", "Ton"), titles(docs, "ton"))
    }

    @Test
    fun enterOnlyOpensAnExactTitle() {
        val hits = listOf(doc("Einkauf planen"), doc("Einkauf"))
        assertEquals("Einkauf", LocalSearch.enterHit(hits, "EINKAUF")?.title)
        assertNull(LocalSearch.enterHit(hits, "einka"))
    }

    @Test
    fun hitsOfAnOlderQueryAreNotUsed() {
        val found = Found("ton", listOf(doc("Ton")))
        assertEquals(1, found.hitsFor("ton").size)
        assertTrue(found.hitsFor("tonne").isEmpty())
        assertEquals(1, found.shownFor("tonne").size) // bleibt sichtbar, bis neu gerechnet ist
        assertTrue(found.shownFor("t").isEmpty())
    }

    @Test
    fun tooShortQueryFindsNothing() {
        assertTrue(titles(listOf(doc("Ton")), "t").isEmpty())
        assertTrue(titles(listOf(doc("Ton")), " - ").isEmpty())
    }
}
