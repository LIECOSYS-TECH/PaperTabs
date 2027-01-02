// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardDragTest {
    private fun list(vararg heights: Pair<Long, Float>): List<CardSpot> {
        var top = 0f
        return heights.mapIndexed { index, (id, height) -> CardSpot(id, index, Rect(0f, top, 300f, top + height)).also { top += height } }
    }

    private fun target(cards: List<CardSpot>, id: Long, top: Float, notBack: Long? = null): Long? {
        val me = cards.first { it.id == id }
        return swapTarget(me, Rect(0f, top, 300f, top + me.rect.height), cards - me, isList = true, notBack)
    }

    @Test
    fun aShortCardHeldOverATallOneNeverSwapsBack() {
        for (top in 0..500) {
            val before = list(1L to 80f, 2L to 400f, 3L to 90f)
            val over = target(before, 1, top.toFloat()) ?: continue
            val after = if (over == 2L) list(2L to 400f, 1L to 80f, 3L to 90f) else list(2L to 400f, 3L to 90f, 1L to 80f)
            val next = target(after, 1, top.toFloat())
            assertTrue("at $top it goes back over $next", next == null || (over == 2L && next == 3L))
        }
    }

    @Test
    fun aTallCardSwapsAsSoonAsItsEdgePassesTheMiddleOfTheNext() {
        val cards = list(1L to 400f, 2L to 80f)
        assertNull(target(cards, 1, 30f))
        assertEquals(2L, target(cards, 1, 45f))
    }

    @Test
    fun inTheGridACardSwapsWithTheOneUnderItsMiddleAndNotStraightBack() {
        val me = CardSpot(1, 0, Rect(0f, 0f, 100f, 100f))
        val other = CardSpot(2, 1, Rect(100f, 0f, 200f, 100f))
        assertNull(swapTarget(me, Rect(40f, 0f, 140f, 100f), listOf(other), false, null))
        assertEquals(2L, swapTarget(me, Rect(60f, 0f, 160f, 100f), listOf(other), false, null))
        assertNull(swapTarget(me, Rect(60f, 0f, 160f, 100f), listOf(other), false, 2))
    }

    @Test
    fun theBoardScrollsFasterTheDeeperTheCardIsInTheEdge() {
        fun speed(top: Float) = edgeSpeed(Rect(0f, top, 100f, top + 200f), 0f, 1_000f, 72f)
        assertEquals(0f, speed(400f))
        assertEquals(-0.5f, speed(36f))
        assertEquals(-1f, speed(-300f))
        assertEquals(0.5f, speed(764f))
        assertEquals(1f, speed(2_000f))
    }
}
