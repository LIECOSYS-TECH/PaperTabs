package xyz.liecosys.papertabs.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {
    private fun found(text: String, query: String): List<String> =
        foldForSearch(text).ranges(foldForSearch(query).folded).map { text.substring(it) }

    @Test
    fun accentsAndCapitalsDoNotMatter() {
        assertEquals(listOf("r\u00E9sum\u00E9"), found("My r\u00E9sum\u00E9 2026", "resume"))
        assertEquals(listOf("RESUME"), found("RESUME", "r\u00E9sum\u00E9"))
        assertEquals(listOf("\u0130stanbul"), found("Flight to \u0130stanbul.", "istanbul"))
        assertEquals(listOf("e\u0301t"), found("un e\u0301te\u0301", "\u00E9t"))
    }

    @Test
    fun urduIsFoundOnAnArabicKeyboard() {
        val book = "\u06A9\u062A\u0627\u0628"
        assertEquals(listOf(book), found("\u0645\u06CC\u0631\u06CC $book \u06C1\u06D2", "\u0643\u062A\u0627\u0628"))
        assertEquals(listOf("\u06A9\u0650\u062A\u064E\u0627\u0628"), found("\u06A9\u0650\u062A\u064E\u0627\u0628", book))
        assertEquals(listOf("\u0639\u0644\u064A"), found("\u0639\u0644\u064A", "\u0639\u0644\u06CC"))
        assertEquals(listOf("\u06A9\u062A\u0640\u0640\u0627\u0628"), found("\u06A9\u062A\u0640\u0640\u0627\u0628", book))
    }

    @Test
    fun marksSitOnTheRightLettersAfterLongerOnes() {
        assertEquals(listOf("three"), found("\uD83D\uDE00 \uFB01ve \u0130 three", "three"))
        assertEquals(listOf("a", "A", "\u00E4"), found("a-A-\u00E4", "a"))
        assertTrue("\u6211\u660E\u5929\u53BB\u5317\u4EAC".foldedContains("\u5317\u4EAC"))
        assertFalse("milk".foldedContains("silk"))
    }

    @Test
    fun copiesCountOn() {
        val taken = mutableSetOf("Shopping")
        fun copy(title: String) = nextCopyTitle(title, taken, "copy").also(taken::add)
        assertEquals("Shopping (copy)", copy("Shopping"))
        assertEquals("Shopping (copy 2)", copy("Shopping"))
        assertEquals("Shopping (copy 3)", copy("Shopping (copy)"))
        assertEquals("Shopping (copy 4)", copy("Shopping (copy 2)"))
        assertEquals("Plan (draft) (copy)", copy("Plan (draft)"))
        assertEquals(TextLimits.TITLE, nextCopyTitle("x".repeat(TextLimits.TITLE), emptySet(), "copy").length)
    }
}
