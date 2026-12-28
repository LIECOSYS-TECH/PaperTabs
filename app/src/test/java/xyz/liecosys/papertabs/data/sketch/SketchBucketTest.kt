// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchBucketTest {
    private val red = 0xFFD93025.toInt()
    private val blue = 0xFF0B57D0.toInt()
    private val shown = Bounds(-180.0, -390.0, 180.0, 390.0)

    private fun line(id: Long, vararg points: Double) = Ink(id, BLACK_INK, 3.5, false, points)

    private fun ring(id: Long, r: Double, x: Double = 0.0, y: Double = 0.0, open: Double = 0.0) = Ink(
        id, BLACK_INK, 3.5, false,
        DoubleArray(122) { i -> (open / 2 + (360 - open) * (i / 2) / 60).let { it * PI / 180 }.let { if (i % 2 == 0) x + r * cos(it) else y + r * sin(it) } }
    )

    private fun pour(items: List<SketchItem>, x: Double, y: Double, color: Int = red, window: Bounds = shown) = SketchBucket.pour(items, x, y, window, 1.0, color, 99)

    private fun areaOf(fill: Fill) = abs(fill.contours.sumOf(Outline::area))

    @Test
    fun aHandDrawnCircleIsFilledUnderItsLineAlsoWithASmallGap() {
        for (open in listOf(0.0, 4.0, 8.0)) {
            val done = checkNotNull(pour(listOf(ring(1, 100.0, open = open)), 10.0, 20.0)) { "open $open" }
            val fill = done.made!!
            assertEquals("under the line", listOf(99L, 1L), done.items.map { it.id })
            assertEquals("open $open", PI * 100 * 100, areaOf(fill), PI * 100 * 100 * 0.03)
            assertTrue(fill.contours.sumOf { it.size } < 1_500)
        }
    }

    @Test
    fun severalStrokesCanFormTheOutline() {
        val box = listOf(line(1, -80.0, -60.0, 80.0, -62.0), line(2, 78.0, -66.0, 80.0, 60.0), line(3, 84.0, 58.0, -80.0, 60.0), line(4, -78.0, 64.0, -80.0, -58.0))
        assertEquals(160.0 * 120, areaOf(pour(box, 0.0, 0.0)!!.made!!), 160.0 * 120 * 0.05)
    }

    @Test
    fun anOpenSpotIsLeftAlone() {
        val half = Ink(1, BLACK_INK, 3.5, false, DoubleArray(62) { i -> (i / 2 * 6 * PI / 180).let { if (i % 2 == 0) 100 * cos(it) else 100 * sin(it) } })
        assertNull(pour(listOf(half), 0.0, 40.0))
        assertNull(pour(listOf(ring(1, 50.0)), 120.0, 0.0))
        assertNull(pour(emptyList(), 0.0, 0.0))
    }

    @Test
    fun aRingInsideStaysOpenAndASecondTapOnlyChangesTheColor() {
        val items = listOf(ring(1, 120.0), ring(2, 40.0))
        val first = pour(items, 80.0, 0.0)!!
        val fill = first.made!!
        assertEquals(2, fill.contours.size)
        assertFalse(fill.holds(0.0, 0.0))
        assertTrue(fill.holds(80.0, 0.0))
        val again = pour(first.items, 0.0, 80.0, blue)!!
        assertNull(again.made)
        assertEquals(3, again.items.size)
        assertEquals(blue, (again.items.single { it.id == 99L } as Fill).color)
        val inner = pour(first.items, 0.0, 0.0, blue)!!
        assertNotNull(inner.made)
    }

    @Test
    fun aNeatShapeTakesTheColorItself() {
        val box = Shape(1, Form.Polygon, 0.0, 0.0, 100.0, 0.0, 0.0, 80.0, doubleArrayOf(-1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0), BLACK_INK, 3.0)
        val done = pour(listOf(box), 10.0, 10.0)!!
        assertNull(done.made)
        assertEquals(red, (done.items.single() as Shape).fill)
        assertTrue((done.items.single() as Shape).isSolid)
    }

    @Test
    fun anOutlineLargerThanTheScreenIsFoundAndAnErasedPieceOpensIt() {
        val close = Bounds(-5.0, -10.0, 5.0, 10.0)
        val done = pour(listOf(ring(1, 500.0)), 0.0, 0.0, window = close)!!
        assertEquals(PI * 500 * 500, areaOf(done.made!!), PI * 500 * 500 * 0.02)
        val rubbed = ring(1, 100.0).rubbed(listOf(Rub(doubleArrayOf(100.0, -50.0, 100.0, 50.0), 30.0)))
        assertNull(pour(listOf(rubbed), 0.0, 0.0))
    }

    @Test
    fun fillsAreDrawnErasedPickedKeptAndExported() {
        val done = pour(listOf(ring(1, 120.0), ring(2, 40.0)), 80.0, 0.0)!!
        val sketch = Sketch(done.items, board = 0xFFFBE9A0.toInt())
        val context = ApplicationProvider.getApplicationContext<Application>()
        fun look(sketch: Sketch): Bitmap = SketchPicture.drawn(context, sketch, SketchView(0.0, 0.0, 1.0), 300, 300, isDark = true)
        val picture = look(sketch)
        assertEquals(red, picture.getPixel(230, 150))
        assertEquals("the board color shows in the dark, too", 0xFFFBE9A0.toInt(), picture.getPixel(150, 150))
        assertEquals(BLACK_INK, picture.getPixel(270, 150))
        assertEquals(99L, SketchEdits.itemAt(done.items, 80.0, 0.0, 5.0)!!.id)
        assertEquals(setOf(1L, 2L, 99L), SketchEdits.inLasso(done.items, doubleArrayOf(-150.0, -150.0, 150.0, -150.0, 150.0, 150.0, -150.0, 150.0)))
        val rubbed = SketchEdits.rubbed(done.items, doubleArrayOf(80.0, -5.0, 80.0, 5.0), 10.0)
        assertEquals(1, rubbed.single { it.id == 99L }.rubs.size)
        assertEquals(0xFFFBE9A0.toInt(), look(sketch.with(items = rubbed)).getPixel(230, 150))
        assertTrue("nothing is left", SketchEdits.rubbed(done.items, doubleArrayOf(80.0, 0.0, 81.0, 0.0), 400.0).isEmpty())
        val back = SketchFile.read(SketchFile.write(sketch))!!.sketch
        assertEquals(sketch.board, back.board)
        assertEquals(areaOf(done.made!!), areaOf(back.items.first { it is Fill } as Fill), 1.0)
        val svg = String(SketchExport.write(context, sketch, SketchFormat.Svg))
        assertTrue(svg.contains("evenodd") && svg.contains("#fbe9a0"))
        val page = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        SketchExport.page(context, android.graphics.Canvas(page), sketch, Bounds(-150.0, -150.0, 150.0, 150.0), 1.0)
        assertEquals(listOf(red, sketch.board), listOf(page.getPixel(230, 150), page.getPixel(150, 150)))
        assertEquals(Color.alpha(picture.getPixel(0, 0)), 255)
    }
}
