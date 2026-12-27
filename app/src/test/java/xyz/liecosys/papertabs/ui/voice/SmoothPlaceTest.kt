package xyz.liecosys.papertabs.ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothPlaceTest {
    private fun run(seconds: Float, length: Float, reported: (Float) -> Float): List<Float> {
        var shown = 0f
        return List((seconds * 60).toInt()) { frame ->
            shown = nextPlace(shown, reported((frame + 1) / 60f), 1 / 60f, 1f, length)
            shown
        }
    }

    @Test
    fun aJumpyReportStillMovesEvenly() {
        val places = run(4f, 4_000f) { (it * 1000f / 240f).toInt() * 240f }
        val steps = places.zipWithNext { a, b -> b - a }.dropLast(30)
        assertTrue("${steps.min()}..${steps.max()}", steps.all { it in 8f..26f })
    }

    @Test
    fun itNeverRunsPastTheEndAndCatchesUpAfterAJump() {
        assertEquals(3_000f, run(5f, 3_000f) { minOf(it * 1000f, 3_000f) }.last(), 1f)
        var shown = 0f
        repeat(40) { shown = nextPlace(shown, 20_000f, 1 / 60f, 1f, 60_000f) }
        assertTrue("$shown", shown > 19_000f)
        repeat(60) { shown = nextPlace(shown, 2_000f, 1 / 60f, 1f, 60_000f) }
        assertTrue("$shown", shown in 1_500f..3_000f)
    }
}
