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
        assertTrue(("\u5317\u4EAC" in foldForSearch("\u6211\u660E\u5929\u53BB\u5317\u4EAC").folded))
        assertFalse(("silk" in foldForSearch("milk").folded))
    }

    @Test
    fun everyScriptKeepsItsVowelsAndDigitsAreTheSameEverywhere() {
        fun fold(text: String) = foldForSearch(text).folded
        assertFalse(fold("\u0915\u0932") == fold("\u0915\u0941\u0932"))
        assertFalse(fold("\u0995\u09B2") == fold("\u0995\u09C1\u09B2"))
        assertEquals(fold("\u091C\u0930\u093E"), fold("\u095B\u0930\u093E"))
        assertTrue(fold("\uD55C") in fold("\uB300\uD55C\uBBFC\uAD6D"))
        assertFalse(fold("\uD638") in fold("\uD55C\uAD6D"))
        assertEquals("0300123", fold("\u06F0\u06F3\u06F0\u06F0\u06F1\u06F2\u06F3"))
        assertEquals("2027", fold("\u0968\u0966\u0968\u096D"))
        assertEquals("2027", fold("\u09E8\u09E6\u09E8\u09ED"))
        assertEquals(listOf(0..3), foldForSearch("\u0662\u0660\u0662\u0667").ranges("2027"))
        assertEquals("cafe", fold("Caf\u00E9"))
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

    @Test
    fun everyWordIsMarkedAndOverlapsAreJoined() {
        val text = foldForSearch("Book the Caf\u00E9 booking")
        val words = searchWords("  book  CAFE book ing ")
        assertEquals(listOf("book", "cafe", "ing"), words)
        assertEquals(listOf(0..3, 9..12, 14..20), text.ranges(words))
        assertEquals(emptyList<String>(), searchWords("   "))
    }
}
