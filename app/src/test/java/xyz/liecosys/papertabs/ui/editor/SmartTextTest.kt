package xyz.liecosys.papertabs.ui.editor

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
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
}
