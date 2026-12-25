package xyz.liecosys.papertabs.data

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditPlacesTest {
    @Test
    fun everyMoveEndsWhereItWasDropped() {
        val random = Random(5)
        repeat(300) {
            val count = random.nextInt(2, 9)
            val places = (1L..count).associateWith { random.nextLong(1_000, if (it % 2 == 0L) 1_006 else 90_000) }.toMutableMap()
            repeat(6) {
                val before = places.keys.sortedByDescending { places.getValue(it) }
                val moved = before.random(random)
                val order = (before - moved).toMutableList().apply { add(random.nextInt(count), moved) }
                places += placesAfterMove(moved, order, places)
                assertEquals(order, order.sortedByDescending { places.getValue(it) })
            }
        }
    }

    @Test
    fun usuallyOnlyTheMovedNoteChanges() {
        val changed = placesAfterMove(3, listOf(1, 3, 2), mapOf(1L to 9_000L, 2L to 5_000L, 3L to 1_000L))
        assertEquals(mapOf(3L to 7_000L), changed)
        assertTrue(placesAfterMove(1, listOf(1), mapOf(1L to 5L)).isEmpty())
    }
}
