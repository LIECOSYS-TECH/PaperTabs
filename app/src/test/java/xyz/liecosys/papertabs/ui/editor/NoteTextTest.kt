package xyz.liecosys.papertabs.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_BULLET
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_CHECKBOX
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_NUMBER
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_TEXT

class NoteTextTest {
    private fun kinds(text: String) = parseNote("list.txt", text).lines.map { line ->
        when (line.lineType) {
            TYPE_NUMBER -> "n:${line.text}"
            TYPE_BULLET -> "b:${line.text}"
            TYPE_CHECKBOX -> "c:${line.text}"
            else -> line.text
        }
    }

    @Test
    fun yearsStayAndRealListsBecomeNumbers() {
        assertEquals(listOf("1990. Born in Karachi", "2001. Moved"), kinds("1990. Born in Karachi\n2001. Moved"))
        assertEquals(listOf("n:a", "n:b", "n:c"), kinds("1. a\n2. b\n3. c"))
        assertEquals(listOf("n:a", "n:b", "n:c"), kinds("1. a\n1. b\n1. c"))
        assertEquals(listOf("5. a", "6. b"), kinds("5. a\n6. b"))
        assertEquals(listOf("n:a", "3. b"), kinds("1. a\n3. b"))
        assertEquals(listOf("n:a", "", "n:b"), kinds("1. a\n\n2. b"))
        assertEquals(listOf("n:a", "text", "2. b"), kinds("1. a\ntext\n2. b"))
    }

    @Test
    fun aNoteSurvivesExportAndImport() {
        val lines = listOf(
            MarkedLine(TYPE_TEXT, ""),
            MarkedLine(TYPE_TEXT, "- not a bullet"),
            MarkedLine(TYPE_TEXT, "\\- with a slash"),
            MarkedLine(TYPE_TEXT, "# not a title"),
            MarkedLine(TYPE_TEXT, "1. not a number"),
            MarkedLine(TYPE_TEXT, "1990. Born"),
            MarkedLine(TYPE_TEXT, "\\\\server\\share and -5 and #tag"),
            MarkedLine(TYPE_BULLET, "[ ] odd bullet"),
            MarkedLine(TYPE_BULLET, "bullet"),
            MarkedLine(TYPE_NUMBER, "first"),
            MarkedLine(TYPE_NUMBER, "second"),
            MarkedLine(TYPE_TEXT, ""),
            MarkedLine(TYPE_NUMBER, "third"),
            MarkedLine(TYPE_NUMBER, ""),
            MarkedLine(TYPE_NUMBER, "fourth"),
            MarkedLine(TYPE_TEXT, "5. text after a list"),
            MarkedLine(TYPE_CHECKBOX, "milk", isChecked = true),
            MarkedLine(TYPE_CHECKBOX, ""),
            MarkedLine(TYPE_TEXT, "سلام دنیا"),
            MarkedLine(TYPE_TEXT, "")
        )
        listOf(NoteText.Markdown to "md", NoteText.Plain to "txt").forEach { (style, ending) ->
            val title = "خریداری: list"
            val back = parseNote("${noteFileName(title, 5)} (2).$ending", writeNote(title, lines, style))
            assertEquals(ending, lines, back.lines)
            assertEquals(ending, title, back.title)
            assertFalse(back.isCut)
            val nameless = parseNote("${noteFileName("", 5)}.$ending", writeNote("", lines, style))
            assertEquals("", nameless.title)
            assertEquals(lines, nameless.lines)
        }
    }

    @Test
    fun aMessageHasNoSlashesAndNoEmptyLines() {
        val lines = listOf(MarkedLine(TYPE_TEXT, "- a"), MarkedLine(TYPE_TEXT, ""), MarkedLine(TYPE_BULLET, "b"))
        assertEquals("T\n\n- a\n• b", writeNote("T", lines, NoteText.Message))
        val boxes = listOf(MarkedLine(TYPE_CHECKBOX, "milk", isChecked = true), MarkedLine(TYPE_CHECKBOX, "eggs"))
        assertEquals("\u2611 milk\n\u2610 eggs", writeNote("", boxes, NoteText.Message))
        assertEquals("- [x] milk\n- [ ] eggs\n", writeNote("", boxes, NoteText.Markdown))
    }

    @Test
    fun longFilesAreCutAndLongLinesAreSplit() {
        val many = parseNote("a.txt", List(TextLimits.FILE_LINES + 1) { "$it x" }.joinToString("\n"))
        assertTrue(many.isCut)
        assertEquals(TextLimits.FILE_LINES, many.lines.size)
        val long = parseNote("a.txt", "x".repeat(TextLimits.LINE + 1))
        assertEquals(listOf(TextLimits.LINE, 1), long.lines.map { it.text.length })
    }

    @Test
    fun fileNamesAreSafeInEveryLanguage() {
        assertEquals("Folder", safeFileName("..", "Folder"))
        assertEquals("خریداری", safeFileName("خریداری", "x"))
        assertEquals("a_b", safeFileName("a/b. ", "x"))
        assertEquals("_con", safeFileName("con", "x"))
        assertEquals("_LPT1.txt", safeFileName("LPT1.txt", "x"))
        assertEquals("x", safeFileName("  ", "x"))
    }

    @Test
    fun pastedYearsStayToo() {
        var key = 1L
        val line = EditableLine(clientKey = 1)
        assertEquals(null, pasteIntoPlain(line, "1990. Born\n2001. Moved", 22) { ++key })
        val list = pasteIntoPlain(line, "1. a\n2. b", 9) { ++key }!!
        assertEquals(listOf("a", "b"), list.lines.map { it.text })
    }
}
