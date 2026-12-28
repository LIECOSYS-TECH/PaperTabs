// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.core.app.ApplicationProvider
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.StoredSketch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchFilmsTest {
    private val wide = 360
    private val tall = 700
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Default + clock)

    private fun wave(id: Long, color: Int, top: Double) = Ink(
        id, color, 14.0, false, DoubleArray(120) { i -> if (i % 2 == 0) 20 + i / 2 * 5.0 else top + 18 * sin(i / 2 * 0.7) }
    )

    private val session = SketchSession(
        1, StoredSketch(Sketch(List(8) { wave(it + 1L, if (it % 2 == 0) Color.BLUE else Color.RED, 40.0 + it * 60) }), false, null), null
    ).also { it.resize(wide.toDouble(), tall.toDouble(), 1f) }
    private val films = SketchFilms(ApplicationProvider.getApplicationContext(), session)

    @After
    fun stop() = scope.cancel()

    private fun settle() {
        val end = System.nanoTime() + 60_000_000_000L
        while (films.shown.let { it?.items !== session.sketch.items || it.base.view != session.view || it.lifted != session.liftedIds }) {
            check(System.nanoTime() < end) { "The picture was never made." }
            Snapshot.sendApplyNotifications()
            clock.sendFrame(System.nanoTime())
            Thread.sleep(5)
        }
    }

    private fun picture(draw: (Canvas) -> Unit) = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    private fun assertLikeThePainter() {
        val fast = picture { films.draw(it, films.shown!!, session.view!!, wide.toDouble(), tall.toDouble()) }
        val slow = picture { SketchPainter(ApplicationProvider.getApplicationContext()).draw(it, session.sketch.items, session.view!!, wide.toFloat(), tall.toFloat(), false) }
        var different = 0
        for (y in 0 until tall) for (x in 0 until wide) if (abs(Color.alpha(fast.getPixel(x, y)) - Color.alpha(slow.getPixel(x, y))) > 60) different++
        assertTrue("$different pixels differ", different < wide * tall / 200)
    }

    @Test
    fun thePictureIsWhatThePainterDrawsAndErasingNeverMakesItAgain() {
        scope.launch { films.run { false } }
        settle()
        assertLikeThePainter()
        val made = films.shown
        session.use(SketchTool.Rubber)
        val touch = SketchTouch.of(session, 1f, {}, {})
        touch.begin(60f, 100f, 0)
        for (i in 1..60) touch.move(60f + i * 3, 100f + i * 6, i * 8L)
        repeat(20) {
            Snapshot.sendApplyNotifications()
            clock.sendFrame(System.nanoTime())
            Thread.sleep(5)
        }
        assertSame("nothing is drawn again while the finger moves", made, films.shown)
        assertEquals(0, session.sketch.items.sumOf { it.rubs.size })
        touch.end(240f, 460f, 500)
        assertTrue(session.sketch.items.any { it.rubs.isNotEmpty() })
        settle()
        assertLikeThePainter()
        session.undo()
        settle()
        assertLikeThePainter()
    }

    @Test
    fun aStrokeErasedAwayInTheMiddleIsNoLongerPickedThere() {
        val line = Ink(1, Color.BLACK, 6.0, false, doubleArrayOf(0.0, 0.0, 200.0, 0.0))
        val rubbed = SketchEdits.rubbed(listOf(line), doubleArrayOf(100.0, -30.0, 100.0, 30.0), 20.0)
        assertEquals(null, SketchEdits.itemAt(rubbed, 100.0, 0.0, 5.0))
        assertEquals(1L, SketchEdits.itemAt(rubbed, 20.0, 0.0, 5.0)!!.id)
        assertTrue(SketchEdits.rubbed(listOf(line), doubleArrayOf(-30.0, 0.0, 230.0, 0.0), 20.0).isEmpty())
    }

    @Test
    fun aSmallThingOnABigOneIsPickedWhole() {
        val sand = Ink(1, Color.YELLOW, 80.0, false, doubleArrayOf(0.0, 0.0, 300.0, 0.0))
        val one = Ink(2, Color.WHITE, 4.0, false, doubleArrayOf(100.0, 0.0, 110.0, 8.0))
        val two = Ink(3, Color.WHITE, 4.0, false, doubleArrayOf(110.0, 8.0, 120.0, 0.0))
        val far = Ink(4, Color.WHITE, 4.0, false, doubleArrayOf(200.0, 0.0, 210.0, 0.0))
        val items = listOf(sand, one, two, far)
        val hit = SketchEdits.itemAt(items, 104.0, 7.0, 12.0)!!
        assertEquals(2L, hit.id)
        assertEquals(setOf(2L, 3L), SketchEdits.wholeThing(items, hit))
        assertEquals(1L, SketchEdits.itemAt(items, 20.0, 0.0, 12.0)!!.id)
    }

    @Test
    fun aVeryLongLineIsOneStepOfUndo() {
        session.use(SketchTool.Pen)
        val before = session.sketch.items
        val touch = SketchTouch.of(session, 1f, {}, {})
        assertTrue(touch.begin(0f, 0f, 0L))
        repeat(9_000) { n -> touch.move(if (n % 2 == 0) 40f else 0f, n / 100f, n * 8L + 8) }
        touch.end(0f, 90f, 80_000L)
        assertTrue(session.sketch.items.size >= before.size + 3)
        session.undo()
        assertEquals(before, session.sketch.items)
    }
}
