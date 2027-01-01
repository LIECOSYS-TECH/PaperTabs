package xyz.liecosys.papertabs.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_BULLET
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_CHECKBOX
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_NUMBER
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_TEXT
import xyz.liecosys.papertabs.data.numberLines

class UndoStepsTest {
    private val steps = UndoSteps()
    private var now = 0L

    private fun type(text: String, field: Long? = 1L, gap: Long = 100L, from: String = ""): String {
        val marks = StringBuilder()
        var old = from
        text.forEach { char ->
            now += gap
            val new = old + char
            if (steps.startsStep(field, old, new, now)) marks.append('|')
            marks.append(char)
            old = new
        }
        return marks.toString()
    }

    @Test
    fun everyWordIsItsOwnStep() {
        assertEquals("|milk |and |eggs.|Then", type("milk and eggs.Then"))
    }

    @Test
    fun aPauseASwitchToDeletingAndAnotherLineStartAStep() {
        assertEquals("|a|b", type("ab", gap = 1_000L))
        assertEquals(true, steps.startsStep(1L, "ab", "a", now + 10))
        assertEquals(false, steps.startsStep(1L, "a", "", now + 20))
        assertEquals(true, steps.startsStep(1L, "", "x", now + 30))
        assertEquals(true, steps.startsStep(2L, "", "y", now + 40))
        assertEquals(true, steps.startsStep(null, "", "t", now + 50))
        steps.close()
        assertEquals(true, steps.startsStep(null, "t", "ti", now + 60))
    }

    @Test
    fun aLongRunWithoutSpacesIsCutAfterFortyLetters() {
        assertEquals("|" + "x".repeat(40) + "|" + "x".repeat(20), type("x".repeat(60)))
    }

    @Test
    fun blankRowsDoNotCountAndDoNotRestartAList() {
        fun numbers(vararg rows: Pair<String, String>) = numberLines(rows.toList(), { it.first }, { it.second }).toList()
        assertEquals(
            listOf(1, 2, 2, 0, 3, 0, 1, 0, 1),
            numbers(
                TYPE_NUMBER to "a", TYPE_NUMBER to "", TYPE_NUMBER to "b", TYPE_TEXT to " ", TYPE_NUMBER to "c",
                TYPE_TEXT to "words", TYPE_NUMBER to "d", TYPE_BULLET to "", TYPE_NUMBER to "e"
            )
        )
        assertEquals(listOf(1, 0, 1), numbers(TYPE_NUMBER to "a", TYPE_CHECKBOX to "", TYPE_NUMBER to "b"))
    }

    @Test
    fun aNewLineGoesAboveTheFinishedOnes() {
        fun box(key: Long, ticked: Boolean) = EditableLine(key, text = "$key", lineType = TYPE_CHECKBOX, isChecked = ticked)
        val lines = listOf(EditableLine(9, text = "plain"), box(1, false), box(2, true), box(3, true))
        assertEquals(2, placeForNewLine(lines, sortsTicked = true))
        assertEquals(4, placeForNewLine(lines, sortsTicked = false))
        assertEquals(1, placeForNewLine(listOf(lines[0], box(2, true)), sortsTicked = true))
        assertEquals(1, placeForNewLine(listOf(lines[0]), sortsTicked = true))
    }

    @Test
    fun onlyASpaceRightAfterAMarkMakesAList() {
        fun mark(old: String, new: String, caret: Int) = markJustTyped(EditableLine(1, text = old), new, caret)?.lineType
        assertEquals(TYPE_BULLET, mark("-", "- ", 2))
        assertEquals(TYPE_BULLET, mark("-milk", "- milk", 2))
        assertEquals(TYPE_NUMBER, mark("1.", "1. ", 3))
        assertEquals(TYPE_CHECKBOX, mark("[]", "[] ", 3))
        assertEquals(TYPE_CHECKBOX, mark("[ ]", "[ ] ", 4))
        assertEquals(TYPE_BULLET, mark("milk\n-", "milk\n- ", 7))
        assertEquals(TYPE_CHECKBOX, mark("a\n[]\nb", "a\n[] \nb", 5))
        assertEquals(null, mark("milk\na -", "milk\na - ", 9))
        assertEquals(null, mark("1990.", "1990. ", 6))
        assertEquals(null, mark("a -", "a - ", 4))
        assertEquals(null, mark("", "- ", 2))
        assertEquals(null, mark("- mil", "- milk", 6))
        assertEquals(null, markJustTyped(EditableLine(1, text = "-", lineType = TYPE_BULLET), "- ", 2))
    }
}
