package xyz.liecosys.papertabs.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.liecosys.papertabs.data.local.NoteLineEntity

class WidgetNoteTest {
    private fun lines(count: Int) = List(count) { NoteLineEntity(noteId = 1, text = "line $it") }

    @Test
    fun longNoteShowsTheFirstLinesAndTheRestAsANumber() {
        var decrypted = 0
        val (shown, hidden) = firstWrittenLines(lines(3_000), 30) { decrypted++; it }
        assertEquals(30, shown.size)
        assertEquals(2_970, hidden)
        assertEquals(30, decrypted)
    }

    @Test
    fun emptyLinesDontCount() {
        val stored = lines(3) + NoteLineEntity(noteId = 1, text = "") + lines(1)
        val (shown, hidden) = firstWrittenLines(stored, 3) { it }
        assertEquals(3, shown.size)
        assertEquals(1, hidden)
    }

    @Test
    fun onlyWidgetsThatShowTheNoteAreRedrawn() {
        assertTrue(EditorWidgetRefresh.showsAny(setOf(4), 4, true))
        assertTrue(EditorWidgetRefresh.showsAny(setOf(4), PaperNoteWidgetPrefs.MOST_RECENT_NOTE_ID, true))
        assertTrue(EditorWidgetRefresh.showsAny(setOf(4), 9, false))
        assertFalse(EditorWidgetRefresh.showsAny(setOf(4), 9, true))
    }
}
