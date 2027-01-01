package xyz.liecosys.papertabs.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.data.local.DetailCodec
import xyz.liecosys.papertabs.data.local.LineDetail
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.security.BackupJson

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class HeadingsAndIndentTest {
    private var key = 100L
    private fun newKey() = key++

    private fun line(mark: String, at: Int): EditableLine {
        val text = mark.trim().removePrefix("#").removePrefix("[x]").removePrefix("[ ]").removePrefix("-").removePrefix("1.").trim()
        val type = when {
            mark.trim().startsWith("#") -> NoteLineEntity.TYPE_HEADING
            mark.trim().startsWith("[") -> NoteLineEntity.TYPE_CHECKBOX
            mark.trim().startsWith("-") -> NoteLineEntity.TYPE_BULLET
            mark.trim().startsWith("1.") -> NoteLineEntity.TYPE_NUMBER
            else -> NoteLineEntity.TYPE_TEXT
        }
        return EditableLine(at.toLong(), text = text, lineType = type, isChecked = "[x]" in mark, isIndented = mark.startsWith("  "))
    }

    private fun note(vararg marks: String) = marks.mapIndexed { at, mark -> line(mark, at) }

    private fun List<EditableLine>.shown() = map {
        (if (it.isIndented) "  " else "") + when (it.lineType) {
            NoteLineEntity.TYPE_HEADING -> "# "
            NoteLineEntity.TYPE_CHECKBOX -> if (it.isChecked) "[x] " else "[ ] "
            NoteLineEntity.TYPE_BULLET -> "- "
            NoteLineEntity.TYPE_NUMBER -> "1. "
            else -> ""
        } + it.text
    }

    @Test
    fun enterAfterAHeadingWritesPlainText() {
        val lines = note("# Trip")
        assertEquals(listOf("# Trip", ""), typeBreakInList(lines, 0, "Trip\n", 5, ::newKey)!!.lines.shown())
        assertEquals(listOf("", "# Trip"), typeBreakInList(lines, 0, "\nTrip", 1, ::newKey)!!.lines.shown())
    }

    @Test
    fun enterKeepsTheIndentAndLeavesItOnAnEmptyRow() {
        val lines = note("[ ] Tickets", "  [ ] Print")
        val more = typeBreakInList(lines, 1, "Print\n", 6, ::newKey)!!
        assertEquals(listOf("[ ] Tickets", "  [ ] Print", "  [ ] "), more.lines.shown())
        val out = typeBreakInList(more.lines, more.focusKey, "\n", 1, ::newKey)!!
        assertEquals(listOf("[ ] Tickets", "  [ ] Print", "[ ] "), out.lines.shown())
        val plain = typeBreakInList(out.lines, out.focusKey, "\n", 1, ::newKey)!!
        assertEquals(listOf("[ ] Tickets", "  [ ] Print", ""), plain.lines.shown())
    }

    @Test
    fun enterAboveIndentedRowsDoesNotTakeThemAway() {
        val lines = note("[ ] Tickets", "  [ ] Print")
        assertEquals(
            listOf("[ ] Tickets", "  [ ] ", "  [ ] Print"),
            typeBreakInList(lines, 0, "Tickets\n", 8, ::newKey)!!.lines.shown()
        )
    }

    @Test
    fun backspaceMovesARowOutBeforeItJoins() {
        val lines = note("- a", "  - b")
        val out = backspaceAtStart(lines, 1)!!
        assertEquals(listOf("- a", "- b"), out.lines.shown())
        assertEquals(listOf("- ab"), backspaceAtStart(out.lines, 1)!!.lines.shown())
        assertEquals(listOf("- ab"), backspaceAtStart(lines, 1, movesOut = false)!!.lines.shown())
    }

    @Test
    fun plainTextAndHeadingsAreNeverIndented() {
        val row = note("- a", "  - b")[1]
        assertFalse(rowsOf(row, NoteLineEntity.TYPE_TEXT, ::newKey).single().isIndented)
        assertFalse(rowsOf(row, NoteLineEntity.TYPE_HEADING, ::newKey).single().isIndented)
        assertTrue(rowsOf(row, NoteLineEntity.TYPE_NUMBER, ::newKey).single().isIndented)
    }

    @Test
    fun indentedRowsHaveTheirOwnNumbers() {
        val lines = note("1. a", "  1. b", "  1. c", "1. d", "  1. e", "text", "1. f")
        assertEquals(listOf(1, 1, 2, 2, 1, 0, 1), lineNumbers(lines).toList())
    }

    private fun tick(lines: List<EditableLine>, at: Long, sorter: CheckedSorter) = sorter.afterToggle(
        lines, lines.map { if (it.clientKey == at) it.copy(isChecked = !it.isChecked) else it }, at
    )

    @Test
    fun aTickedRowTakesItsIndentedRowsAlongAndBack() {
        val sorter = CheckedSorter()
        val start = note("[ ] Fruit", "  [ ] apple", "  [ ] pear", "[ ] Milk")
        val inside = tick(start, 1, sorter)
        assertEquals(listOf("[ ] Fruit", "  [ ] pear", "  [x] apple", "[ ] Milk"), inside.shown())
        val whole = tick(inside, 0, sorter)
        assertEquals(listOf("[ ] Milk", "[x] Fruit", "  [ ] pear", "  [x] apple"), whole.shown())
        val back = tick(whole, 0, sorter)
        assertEquals(listOf("[ ] Fruit", "  [ ] pear", "  [x] apple", "[ ] Milk"), back.shown())
        assertEquals(start.shown(), tick(back, 1, sorter).shown())
    }

    @Test
    fun aMovedRowBringsItsIndentedRows() {
        val before = note("[ ] Fruit", "  [ ] apple", "  [ ] pear", "[ ] Milk")
        val dropped = listOf(before[1], before[2], before[3], before[0])
        assertEquals(listOf("[ ] Milk", "[ ] Fruit", "  [ ] apple", "  [ ] pear"), withItsRows(before, dropped, 0).shown())
        val single = listOf(before[0], before[2], before[1], before[3])
        assertEquals(single, withItsRows(before, single, 2))
    }

    @Test
    fun aNewRowGoesBelowTheWholeGroup() {
        assertEquals(3, placeForNewLine(note("[ ] a", "  [ ] b", "  [x] c", "[x] d"), sortsTicked = true))
    }

    private fun marked(lines: List<EditableLine>) = lines.map { MarkedLine(it.lineType, it.text, it.isChecked, it.isIndented) }

    @Test
    fun markdownKeepsHeadingsAndIndents() {
        val lines = marked(note("# Before we go", "[x] Passport", "[ ] Tickets", "  [ ] Print", "1. one", "  1. inner", "  1. more", "1. two", "- a", "  - b"))
        val text = writeNote("Trip", lines, NoteText.Markdown)
        assertTrue(text, "## Before we go\n" in text && "\n    - [ ] Print\n" in text && "\n    2. more\n2. two\n" in text)
        val read = parseNote("Trip.md", text)
        assertEquals("Trip", read.title)
        assertEquals(lines, read.lines)
    }

    @Test
    fun aListThatIsIndentedAsAWholeStaysFlat() {
        assertEquals(listOf(false, false, true, false), parseMarkedRows(listOf("  - a", "  - b", "      - c", "  - d")).map { it!!.isIndented })
    }

    @Test
    fun aHashInATextFileIsNotAHeading() {
        assertEquals(NoteLineEntity.TYPE_TEXT, parseNote("list.txt", "one\n## two").lines.last().lineType)
        assertEquals(NoteLineEntity.TYPE_TEXT, parseNote("a.md", writeNote("a", listOf(MarkedLine(NoteLineEntity.TYPE_TEXT, "# x")), NoteText.Markdown)).lines.single().lineType)
    }

    @Test
    fun theStoredDetailsAndTheBackupKeepBoth() {
        val details = listOf(
            LineDetail(1, NoteLineEntity.TYPE_HEADING, isChecklist = false, isChecked = false),
            LineDetail(22, NoteLineEntity.TYPE_CHECKBOX, isChecklist = true, isChecked = true, isIndented = true)
        )
        assertEquals(details, DetailCodec.readNote(DetailCodec.write(NoteEntity(colorHex = "#CBE1F5"), details)).lines)

        val lines = details.mapIndexed { at, it ->
            NoteLineEntity(it.id, 1, "row $at", it.isChecklist, it.isChecked, at, it.type, isIndented = it.isIndented)
        }
        val written = BackupJson.write(listOf(NoteWithLines(NoteEntity(id = 1, colorHex = "#CBE1F5"), lines)), emptyList(), null, emptyList())
        val read = BackupJson.read(written).notes.single().lines
        assertEquals(details.map { it.type to it.isIndented }, read.map { it.lineType to it.isIndented })
        assertEquals(4, BackupJson.read(written).version)
    }

    @Test
    fun aChangeOfTheIndentIsSeenAsAChange() {
        val before = note("- a", "- b")
        val after = before.map { if (it.clientKey == 1L) it.copy(isIndented = true) else it }
        assertEquals(1L, changedSpot(before, after)!!.key)
        assertNull(changedSpot(before, before))
    }
}
