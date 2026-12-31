package xyz.liecosys.papertabs.ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothPlaceTest {
    private fun run(seconds: Float, length: Float, speed: Float = 1f, reported: (Float) -> Float): List<Float> {
        var shown = 0f
        val place = SmoothPlace(length)
        return List((seconds * 60).toInt()) { frame ->
            shown = place.next(shown, reported((frame + 1) / 60f), 1 / 60f, speed)
            shown
        }
    }

    private fun List<Float>.steps() = zipWithNext { a, b -> b - a }

    @Test
    fun aJumpyReportStillMovesEvenly() {
        val steps = run(4f, 4_000f) { (it * 1000f / 240f).toInt() * 240f }.steps().dropLast(30)
        assertTrue("${steps.min()}..${steps.max()}", steps.all { it in 14f..19.5f })
    }

    @Test
    fun aSlowStartOfTheSpeakerIsNotSeen() {
        val steps = run(6f, 60_000f) { ((it - 0.25f).coerceAtLeast(0f) * 1000f / 90f).toInt() * 90f }.steps()
        assertTrue("${steps.min()}..${steps.max()}", steps.all { it in 11f..19f })
    }

    @Test
    fun theLastSoundInTheSpeakerPlaysOutWithoutAStop() {
        val places = run(5f, 5_000f) { minOf(it * 1000f, 4_500f) }
        val steps = places.steps().dropLast(2)
        assertTrue("${steps.min()}..${steps.max()}", steps.all { it in 14f..19f })
        assertEquals(5_000f, places.last(), 60f)
    }

    @Test
    fun aFasterVoiceMovesFasterAndJustAsEvenly() {
        val steps = run(4f, 60_000f, speed = 2f) { (it * 2_000f / 90f).toInt() * 90f }.steps()
        assertTrue("${steps.min()}..${steps.max()}", steps.all { it in 31f..36f })
    }

    @Test
    fun itNeverRunsPastTheEndAndCatchesUpAfterAJump() {
        assertEquals(3_000f, run(5f, 3_000f) { minOf(it * 1000f, 3_000f) }.last(), 1f)
        val place = SmoothPlace(60_000f)
        var shown = 0f
        repeat(40) { shown = place.next(shown, 20_000f + it * 16.7f, 1 / 60f, 1f) }
        assertTrue("$shown", shown > 19_000f)
        repeat(60) { shown = place.next(shown, 2_000f + it * 16.7f, 1 / 60f, 1f) }
        assertTrue("$shown", shown in 1_500f..4_000f)
    }

    @Test
    fun aLoopGlidesBackEvenForAVeryShortNote() {
        for (length in listOf(350f, 3_000f, 60_000f)) {
            val place = SmoothPlace(length)
            var shown = length
            place.next(shown, length - 5f, 1 / 60f, 1f)
            val places = (0..17).map { shown = place.next(shown, it * 1000f / 60f, 1 / 60f, 1f); shown }
            assertTrue("$length $places", places.first() > length * 0.6f)
            assertTrue("$length $places", places.last() < length * 0.1f + 330f)
        }
    }
}
