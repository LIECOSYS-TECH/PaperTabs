package xyz.liecosys.papertabs.ui.editor

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartTextTest {
    private val today = LocalDate.of(2026, 12, 26)
    private fun spans(text: String, dayFirst: Boolean = true) = findSpans(text, today, dayFirst)
    private fun words(text: String) = spans(text).map { it.text }
    private fun date(text: String, dayFirst: Boolean = true) = (spans(text, dayFirst).single().kind as SpanKind.Date)

    @Test
    fun addressesAndEmails() {
        assertEquals(listOf("https://a.example.org/x(1)"), words("see (https://a.example.org/x(1))."))
        assertEquals(listOf("liecosys.com", "www.site.net/page"), words("liecosys.com, and www.site.net/page!"))
        assertEquals(listOf("me@liecosys.com"), words("mail me@liecosys.com."))
        assertEquals(SpanKind.Web("https://liecosys.xyz"), spans("liecosys.xyz").single().kind)
        assertEquals(emptyList<String>(), words("notes.md and e.g. this, v0.1.8, 3.14, www. alone"))
    }

    @Test
    fun phoneNumbers() {
        assertEquals(listOf("+92 300 1234567"), words("call +92 300 1234567."))
        assertEquals(listOf("0300-1234567", "13812345678", "555-123-4567"), words("0300-1234567 or 13812345678 or 555-123-4567"))
        assertEquals(emptyList<String>(), words("order 4829104 costs 1200000, pages 10-20, 2026 2027"))
    }

    @Test
    fun writtenDates() {
        assertEquals(LocalDateTime.of(2027, 1, 3, 17, 0), date("dentist 3 Jan 5pm").at)
        assertEquals("3 Jan 5pm", spans("dentist 3 Jan 5pm").single().text)
        assertEquals(LocalDateTime.of(2027, 1, 3, 17, 30), date("on January 3rd, 2027 at 17:30").at)
        assertEquals(LocalDateTime.of(2026, 12, 31, 9, 0), date("31 December").at)
        assertEquals(false, date("31 December").hasTime)
        assertEquals(LocalDateTime.of(2027, 3, 4, 9, 0), date("04/03/2027").at)
        assertEquals(LocalDateTime.of(2027, 4, 3, 9, 0), date("04/03/2027", dayFirst = false).at)
        assertEquals(LocalDateTime.of(2027, 2, 1, 8, 15), date("2027-02-01 08:15").at)
        assertEquals(emptyList<String>(), words("tomorrow, you may 2 go, 31 February, Jan 2027, 3/4"))
    }

    @Test
    fun findingIgnoresCase() {
        val found = findMatches("Milk", listOf(1L to "buy milk, MILK", 2L to "bread"), "milk")
        assertEquals(listOf(FindMatch(null, 0, 4), FindMatch(1L, 4, 8), FindMatch(1L, 10, 14)), found)
        assertEquals(emptyList<FindMatch>(), findMatches("Milk", emptyList(), ""))
    }

    private fun quick(name: String, text: String): List<SmartSpan> {
        val started = System.nanoTime()
        val found = spans(text)
        val ms = (System.nanoTime() - started) / 1_000_000
        assertTrue("$name took $ms ms", ms < 1_500)
        return found
    }

    @Test
    fun aLongUnbrokenLineDoesNotFreeze() {
        val random = java.util.Random(7)
        val signs = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val key = String(CharArray(100_000) { signs[random.nextInt(signs.length)] })
        assertTrue(quick("no @", key).isEmpty())
        assertTrue(quick("@ at the end", "$key@").isEmpty())
        assertEquals(1, quick("long address", "$key@example.com").size)
        assertTrue(quick("many @", "a1@".repeat(33_000)).isEmpty())
        assertEquals(12_500, quick("many addresses", "a1@b.co ".repeat(12_500)).size)
        assertTrue(quick("only digits", "1".repeat(100_000)).isEmpty())
        quick("dots", "a.".repeat(50_000))
        quick("dots after @", "a@" + "b.".repeat(50_000))
        quick("dashes", "a-1/".repeat(25_000))
        quick("spaces after a date", "12 March" + " ".repeat(99_000))
        val link = quick("brackets", "https://example.com/a" + ")".repeat(99_000)).single()
        assertEquals("https://example.com/a", link.text)
    }

    @Test
    fun addressesAreFoundBesideOtherSigns() {
        assertEquals(listOf("a@b.co"), spans("\uD83D\uDE00a@b.co").map { it.text })
        assertEquals(listOf("a@b.co"), spans("a@b.co@c.de").map { it.text })
        assertEquals(listOf("tëst.1+x@bücher.example", "z@y.org"), spans("(tëst.1+x@bücher.example), z@y.org.").map { it.text })
        assertEquals("https://e.com/(a)", spans("https://e.com/(a))").first().text)
    }

    @Test
    fun findFollowsTheRulesOfTheBoardSearch() {
        val lines = listOf(1L to "My r\u00E9sum\u00E9", 2L to "Book the train")
        assertEquals(listOf(FindMatch(1L, 3, 9)), findMatches("Weekend", lines, "resume"))
        assertEquals(listOf(FindMatch(2L, 5, 14)), findMatches("Weekend", lines, "the train"))
        assertEquals(listOf(FindMatch(null, 0, 7), FindMatch(2L, 9, 14)), findMatches("Weekend", lines, "train weekend"))
        assertEquals(emptyList<FindMatch>(), findMatches("Weekend", lines, "train plane"))
    }
}
