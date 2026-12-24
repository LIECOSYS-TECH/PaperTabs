package xyz.liecosys.papertabs.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.liecosys.papertabs.data.local.NoteLineEntity.Companion.TYPE_CHECKBOX

class LineMergeTest {
    private fun saved(vararg lines: SavedLine) = SavedNote("T", "#CBE1F5", lines.toList())
    private fun box(id: Long, text: String, checked: Boolean = false) = SavedLine(id, text, TYPE_CHECKBOX, checked)
    private fun mine(vararg lines: SavedLine) = lines.map { EditableLine(it.id, it.id, it.text, it.lineType, it.isChecked) }
    private fun merge(mine: List<EditableLine>, before: SavedNote, now: SavedNote) = mergeLines(mine, before, now) { 100 + it }

    @Test
    fun ticksFromElsewhereAndMyTextBothStay() {
        val before = saved(box(1, "a"), box(2, "b"), box(3, "c"))
        val now = saved(box(1, "a", true), box(2, "b", true), box(3, "c"))
        val result = merge(mine(box(1, "a and more"), box(2, "b"), box(3, "c")), before, now)
        assertEquals(listOf("a and more", "b", "c"), result.map { it.text })
        assertEquals(listOf(true, true, false), result.map { it.isChecked })
    }

    @Test
    fun myOwnTickWinsOverTheOldValue() {
        val before = saved(box(1, "a"), box(2, "b"))
        val now = saved(box(1, "a"), box(2, "new"))
        val result = merge(mine(box(1, "a", true), box(2, "b")), before, now)
        assertEquals(listOf(true, false), result.map { it.isChecked })
        assertEquals(listOf("a", "new"), result.map { it.text })
    }

    @Test
    fun linesAddedAndRemovedElsewhereFollow() {
        val before = saved(box(1, "a"), box(2, "b"), box(3, "c"))
        val now = saved(box(1, "a"), box(9, "added"))
        val result = merge(mine(box(1, "a"), box(2, "b"), box(3, "c edited")), before, now)
        assertEquals(listOf("a", "added", "c edited"), result.map { it.text })
        assertEquals(listOf(1L, 9L, 0L), result.map { it.dbId })
    }
}
