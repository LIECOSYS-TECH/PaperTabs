package xyz.liecosys.papertabs.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_BULLET
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_CHECKBOX
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_NUMBER

class LineEditsTest {
    private var next = 100L
    private fun newKey() = next++

    private fun box(text: String, ticked: Boolean = false, key: Long = 1L) =
        EditableLine(clientKey = key, dbId = key * 10, text = text, lineType = TYPE_CHECKBOX, isChecked = ticked)

    private fun plain(text: String, key: Long = 1L) = EditableLine(clientKey = key, dbId = key * 10, text = text)

    private fun shown(lines: List<EditableLine>) = lines.map {
        when (it.lineType) {
            TYPE_CHECKBOX -> if (it.isChecked) "[x]" else "[ ]"
            TYPE_BULLET -> "•"
            TYPE_NUMBER -> "1."
            else -> "T"
        } + it.text
    }

    private fun split(line: EditableLine, textWithCaret: String): Triple<List<String>, Int, Int> {
        val caret = textWithCaret.indexOf('|')
        val result = splitListLine(line, textWithCaret.removeRange(caret, caret + 1), caret, ::newKey)
        assertEquals(line.dbId, result.lines.first().dbId)
        assertEquals(result.lines.size, result.lines.map { it.clientKey }.toSet().size)
        return Triple(shown(result.lines), result.focusIndex, result.focusOffset)
    }

    @Test
    fun enterSplitsWhereTheCursorIs() {
        assertEquals(Triple(listOf("[ ]milk", "[ ]"), 1, 0), split(box("milk"), "milk\n|"))
        assertEquals(Triple(listOf("[ ]hello", "[ ]world"), 1, 0), split(box("hello world"), "hello\n| world"))
        assertEquals(Triple(listOf("[ ]", "[ ]milk"), 1, 0), split(box("milk"), "\n|milk"))
        assertEquals(Triple(listOf("[ ]milk", "[ ]"), 1, 0), split(box("milk"), "milk\r\n|"))
    }

    @Test
    fun theTickStaysWithTheText() {
        assertEquals(listOf("[ ]", "[x]milk"), split(box("milk", true), "\n|milk").first)
        assertEquals(listOf("[x]milk", "[ ]"), split(box("milk", true), "milk\n|").first)
        assertEquals(listOf("[x]mi", "[x]lk"), split(box("milk", true), "mi\n|lk").first)
    }

    @Test
    fun manyRowsBecomeItemsWithoutBlankOnes() {
        assertEquals(Triple(listOf("[ ]a", "[ ]b", "[ ]c"), 2, 1), split(box(""), "a\n\nb\n \nc|"))
        assertEquals(Triple(listOf("[ ]a", "[ ]b"), 1, 1), split(box(""), "a\r\nb\r\n|"))
        assertEquals(Triple(listOf("[ ]", "[ ]"), 1, 0), split(box(""), "\n\n|"))
        assertEquals(Triple(listOf("[ ]a", "[ ]b"), 0, 0), split(box(""), "\n|\na\nb"))
    }

    private fun back(vararg lines: EditableLine, at: Int) =
        backspaceAtStart(lines.toList(), lines[at].clientKey)?.let { Triple(shown(it.lines), it.focusKey, it.focusOffset) }

    @Test
    fun backspaceAtTheStartJoinsTheLineAbove() {
        assertEquals(Triple(listOf("[ ]milkeggs"), 1L, 4), back(box("milk"), box("eggs", key = 2), at = 1))
        assertEquals(Triple(listOf("[ ]milk"), 1L, 4), back(box("milk"), box("", key = 2), at = 1))
        assertEquals(Triple(listOf("[x]eggs"), 1L, 0), back(plain(""), box("eggs", true, 2), at = 1))
        assertEquals(Triple(listOf("Teggs"), 2L, 0), back(box(""), plain("eggs", 2), at = 0))
        assertEquals(Triple(listOf("Tmilk", "[ ]eggs"), 1L, 0), back(box("milk"), box("eggs", key = 2), at = 0))
        assertEquals(Triple(listOf("T"), 1L, 0), back(box(""), at = 0))
        assertNull(back(plain("milk"), at = 0))
        assertNull(back(plain(""), at = 0))
    }

    private fun typeBreak(line: EditableLine, textWithCaret: String): List<String> {
        val caret = textWithCaret.indexOf('|')
        return shown(typeBreakInList(listOf(line), 1L, textWithCaret.removeRange(caret, caret + 1), caret, ::newKey)!!.lines)
    }

    @Test
    fun enterOnABlankItemEndsTheList() {
        assertEquals(listOf("T"), typeBreak(box(""), "\n|"))
        assertEquals(listOf("T"), typeBreak(box(" "), " \n|"))
    }

    @Test
    fun pastedMarksAreUnderstood() {
        assertEquals(
            listOf("[ ]milk", "[x]eggs", "[ ]bread"),
            typeBreak(box(""), "- [ ] milk\n- [x] eggs\n\n- [ ] bread|")
        )
        assertEquals(listOf("[ ]milk", "[ ]eggs"), typeBreak(box(""), "• milk\n• eggs|"))
        assertEquals(listOf("[ ]milk", "[x]eggs"), typeBreak(box(""), "☐ milk\n☑ eggs|"))
        assertEquals(listOf("[ ]milk", "[ ]eggs"), typeBreak(box(""), "1. milk\n2. eggs|"))
        assertEquals(listOf("[ ]- not a paste"), typeBreak(box("- not a pas"), "- not a paste|"))
    }

    @Test
    fun plainTextChangesOnlyWhenEveryRowHasAMark() {
        fun paste(text: String) =
            pasteMarkedRows(listOf(plain("")), 1L, text, text.length, ::newKey)?.let { shown(it.lines) }
        assertEquals(listOf("[ ]milk", "[x]eggs"), paste("- [ ] milk\n- [x] eggs"))
        assertEquals(listOf("•milk", "•eggs"), paste("- milk\n- eggs"))
        assertNull(paste("- milk\nand eggs"))
        assertNull(paste("- milk"))
    }

    @Test
    fun windowsLineBreaksGoAndTheCursorStaysInPlace() {
        assertEquals(CleanText("a\nb\nc", 3), cleanBreaks("a\r\nb\rc", 4))
    }

    @Test
    fun aTitlePasteKeepsTheWordsApart() {
        val paste = pasteIntoTitle("Shopping\r\nMonday\n- [x] milk", listOf(plain("old")), ::newKey)
        assertEquals("Shopping", paste.title)
        assertEquals(listOf("TMonday", "[x]milk", "Told"), shown(paste.lines))
    }

    @Test
    fun leavingPlainTextMakesOneItemPerRow() {
        assertEquals(listOf("[ ]milk", "[ ]eggs", "[ ]bread"), shown(rowsOf(plain("milk\n\neggs\nbread"), TYPE_CHECKBOX, ::newKey)))
        val lines = listOf(plain("milk"), plain("eggs", 2), box("x", key = 3))
        assertEquals(listOf("Tmilk\neggs", "[ ]x"), shown(joinPlain(lines, plainNeighbours(lines, 2L)!!)))
        assertNull(plainNeighbours(lines, 3L))
    }

    @Test
    fun lettersTypedBeforeTheNewLineIsReadyLandOnIt() {
        val carry = EnterCarry(::newKey)
        var shown = carry.start(listOf(box("milk")), 1L, "milk\n", 5)!!
        shown = carry.more(shown, "milk\ne", 6, isSettled = false)!!
        shown = carry.more(shown, "milk\neg", 7, isSettled = false)!!
        assertEquals(listOf("[ ]milk", "[ ]eg"), shown(shown.lines))
        shown = carry.more(shown, "milkg", 5, isSettled = true)!!
        shown = carry.more(shown, "milkgs", 6, isSettled = false)!!
        assertEquals(listOf("[ ]milk", "[ ]eggs"), shown(shown.lines))
        assertEquals(4, shown.focusOffset)
        assertEquals(shown.lines[1].clientKey, shown.focusKey)
    }

    @Test
    fun onlyTheChosenRowsChange() {
        fun change(text: String, from: Int, to: Int = from) = changeRows(plain(text), from, to, TYPE_CHECKBOX, ::newKey)
        assertEquals(listOf("Tmilk", "[ ]eggs", "Tbread"), shown(change("milk\neggs\nbread", 5).lines))
        assertEquals(listOf("[ ]milk", "[ ]eggs", "Tbread"), shown(change("milk\neggs\nbread", 2, 6).lines))
        assertEquals(listOf("Tmilk", "[ ]"), shown(change("milk\n\n", 6).lines))
        assertEquals(listOf("[ ]milk", "Teggs\nbread"), shown(change("milk\n\neggs\nbread", 4).lines))
        val kept = change("milk\neggs", 7)
        assertEquals(plain("").clientKey, kept.lines[kept.focusIndex].clientKey)
        assertEquals(2, kept.focusOffset)
    }
}
