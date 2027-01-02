// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IconMorphTest {
    private val changes = with(PaperIcons) {
        listOf(
            MorphMenu to MorphCloseX, MorphPlus to MorphCloseX, MorphMore to MorphCloseX,
            MorphLoader to MorphCircleCheck, MorphLoader to MorphCircleX, MorphEyeOpen to MorphEyeClosed,
            MorphPinOff to MorphPinOn, MorphList to MorphGrid, MorphBell to MorphBellActive, MorphLockOpen to MorphLockClosed,
            MorphTrashIdle to MorphTrashOpen, MorphChecklistOff to MorphChecklistOn,
            MorphSelectCircle to MorphCircleCheck, MorphSearch to MorphBackArrow
        )
    }

    private fun lines(icon: MorphIconData) = icon.strokes.map { it.points }

    private fun morph(change: Pair<MorphIconData, MorphIconData>) =
        IconMorph(lines(change.first), lines(change.second), arePair(change.first, change.second))

    private fun length(line: List<Offset>) = line.zipWithNext { a, b -> (a - b).getDistance() }.sum()

    @Test
    fun noChangeGrowsIntoAScribble() {
        (changes + changes.map { it.second to it.first }).forEach { change ->
            val most = maxOf(lines(change.first).sumOf { length(it).toDouble() }, lines(change.second).sumOf { length(it).toDouble() })
            val morph = morph(change)
            for (step in 0..20) {
                val shape = morph.shapeAt(step / 20f)
                val name = "${change.first.name} to ${change.second.name} at $step"
                assertTrue(name, shape.sumOf { length(it).toDouble() } <= most * 1.35)
                assertTrue(name, shape.flatten().all { it.x in -2f..26f && it.y in -2f..26f })
            }
        }
    }

    @Test
    fun everyLineHasAtMostOnePartner() {
        val three = listOf(
            listOf(Offset(0f, 4f), Offset(24f, 4f)),
            listOf(Offset(0f, 12f), Offset(24f, 12f)),
            listOf(Offset(0f, 20f), Offset(24f, 20f))
        )
        val two = listOf(listOf(Offset(0f, 19f), Offset(24f, 19f)), listOf(Offset(0f, 5f), Offset(24f, 5f)))
        assertEquals(setOf(0 to 1, 2 to 0), matchLines(three, two).toSet())
        assertEquals(2, IconMorph(three, two, false).pairs.size)
    }

    @Test
    fun aLineIsNotTurnedAroundToMeetItsPartner() {
        val line = listOf(Offset(4f, 12f), Offset(20f, 12f))
        val half = IconMorph(listOf(line), listOf(line.reversed()), false).shapeAt(0.5f).single()
        assertEquals(16f, length(half), 0.1f)
    }
}
