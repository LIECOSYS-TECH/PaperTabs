package xyz.liecosys.papertabs.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.liecosys.papertabs.data.local.NoteLineEntity

class CheckedOrderTest {
    private val sorter = CheckedSorter()
    private var lines = listOf("Groceries", "milk", "eggs", "bread", "Chemist", "soap").mapIndexed { index, text ->
        val isHeading = text[0].isUpperCase()
        EditableLine(
            clientKey = index.toLong(),
            text = text,
            lineType = if (isHeading) NoteLineEntity.TYPE_TEXT else NoteLineEntity.TYPE_CHECKBOX
        )
    }

    private fun toggle(text: String): String {
        val key = lines.first { it.text == text }.clientKey
        val toggled = lines.map { if (it.clientKey == key) it.copy(isChecked = !it.isChecked) else it }
        lines = sorter.afterToggle(lines, toggled, key)
        return lines.joinToString(" ") { it.text }
    }

    @Test
    fun aTickedItemStaysInItsSectionAndComesBackToItsPlace() {
        assertEquals("Groceries eggs bread milk Chemist soap", toggle("milk"))
        assertEquals("Groceries milk eggs bread Chemist soap", toggle("milk"))
    }

    @Test
    fun manyTicksKeepTheirPlaces() {
        toggle("milk")
        assertEquals("Groceries bread eggs milk Chemist soap", toggle("eggs"))
        assertEquals("Groceries milk bread eggs Chemist soap", toggle("milk"))
        assertEquals("Groceries milk eggs bread Chemist soap", toggle("eggs"))
        assertEquals("Groceries milk eggs bread Chemist soap", toggle("soap"))
    }

    @Test
    fun anItemTickedEarlierGoesToTheEndOfTheOpenOnes() {
        lines = lines.map { if (it.text == "milk") it.copy(isChecked = true) else it }.let { all ->
            sortCheckedWithinBlocks(all, { it.isChecklist }, { it.isChecked })
        }
        assertEquals("Groceries eggs bread milk Chemist soap", toggle("milk"))
    }
}
