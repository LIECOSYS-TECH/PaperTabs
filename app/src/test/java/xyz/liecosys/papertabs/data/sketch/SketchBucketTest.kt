// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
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
        DoubleArray(122) { i ->
            (open / 2 + (360 - open) * (i / 2) / 60).let { it * PI / 180 }.let { if (i % 2 == 0) x + r * cos(it) else y + r * sin(it) }
        }
    )

    private fun pour(items: List<SketchItem>, x: Double, y: Double, color: Int = red, window: Bounds = shown) =
        SketchBucket.pour(items, x, y, window, 1.0, color, 99)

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
        val box = listOf(
            line(1, -80.0, -60.0, 80.0, -62.0),
            line(2, 78.0, -66.0, 80.0, 60.0),
            line(3, 84.0, 58.0, -80.0, 60.0),
            line(4, -78.0, 64.0, -80.0, -58.0)
        )
        assertEquals(160.0 * 120, areaOf(pour(box, 0.0, 0.0)!!.made!!), 160.0 * 120 * 0.05)
    }

    @Test
    fun anOpenSpotIsLeftAlone() {
        val half = Ink(
            1,
            BLACK_INK,
            3.5,
            false,
            DoubleArray(62) { i -> (i / 2 * 6 * PI / 180).let { if (i % 2 == 0) 100 * cos(it) else 100 * sin(it) } }
        )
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

    private fun thick(id: Long, y: Double = 0.0, wide: Double = 200.0) = Ink(id, WHITE_INK, wide, false, doubleArrayOf(-400.0, y, 400.0, y))

    private fun check(items: List<SketchItem>, order: List<Long>, area: Double, x: Double = 0.0, y: Double = 0.0, window: Bounds = shown) {
        val done = checkNotNull(pour(items, x, y, window = window))
        assertEquals(order, done.items.map { it.id })
        assertEquals(area, areaOf(done.made!!), area * 0.06)
    }

    @Test
    fun aLoopOnAThickLineIsFilledBetweenTheTwo() {
        val round = PI * 50 * 50
        check(listOf(thick(1), ring(2, 50.0)), listOf(1, 99, 2), round)
        check(listOf(thick(1), ring(2, 150.0)), listOf(1, 99, 2), PI * 150 * 150)
        check(listOf(thick(1), thick(2, 30.0), ring(3, 50.0)), listOf(1, 2, 99, 3), round)
        val near = Ink(
            2,
            red,
            3.5 / 211,
            false,
            DoubleArray(122) { i -> (i / 2 * 6 * PI / 180).let { if (i % 2 == 0) 0.4 * cos(it) else 0.4 * sin(it) } }
        )
        val close = SketchBucket.pour(listOf(thick(1, wide = 3.5), near), 0.0, 0.0, Bounds(-0.85, -1.85, 0.85, 1.85), 1.0 / 211, blue, 99)
        assertEquals(listOf(1L, 99L, 2L), checkNotNull(close).items.map { it.id })
    }

    @Test
    fun aRubbedPlaceInAThickLineIsNoLine() {
        val holed = thick(1).rubbed(listOf(Rub(doubleArrayOf(-1.0, 0.0, 1.0, 0.0), 160.0)))
        assertEquals(PI * 50 * 50, areaOf(pour(listOf(holed, ring(2, 50.0)), 0.0, 0.0)!!.made!!), PI * 50 * 50 * 0.06)
    }

    private fun inks(items: List<SketchItem>, x: Double, y: Double, window: Bounds = shown, dp: Double = 1.0): List<Int?>? {
        val done = SketchBucket.pour(items, x, y, window, dp, blue, 99) ?: return null
        assertNull(done.made)
        assertEquals(items.map { it.id }, done.items.map { it.id })
        return done.items.map { it.ink }
    }

    @Test
    fun aTapOnALineColorsTheWholeLine() {
        assertEquals(listOf(blue), inks(listOf(ring(1, 100.0)), 100.0, 0.0))
        assertEquals(listOf(BLACK_INK, blue), inks(listOf(ring(1, 100.0), thick(2, wide = 20.0)), 0.0, 0.0))
        assertEquals(
            "the top one",
            listOf(BLACK_INK, blue),
            inks(listOf(line(1, -50.0, 0.0, 50.0, 0.0), line(2, 0.0, -50.0, 0.0, 50.0)), 0.0, 0.0)
        )
        for (zoom in listOf(0.1, 1.0, 40.0, 211.0)) {
            val window = Bounds(-180 / zoom, -390 / zoom, 180 / zoom, 390 / zoom)
            assertEquals("at $zoom", listOf(blue), inks(listOf(line(1, -500.0, 0.0, 500.0, 0.0)), 0.0, 0.0, window, 1 / zoom))
            assertEquals(
                "beside it at $zoom",
                listOf(blue),
                inks(listOf(line(1, -500.0, 0.0, 500.0, 0.0)), 0.0, 1.75 + 5 / zoom, window, 1 / zoom)
            )
            assertNull("too far at $zoom", inks(listOf(line(1, -500.0, 0.0, 500.0, 0.0)), 0.0, 1.75 + 8 / zoom, window, 1 / zoom))
        }
        val open = Shape(
            1, Form.Polygon, 0.0, 0.0, 100.0, 0.0, 0.0, 80.0, doubleArrayOf(-1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0), BLACK_INK, 3.0
        )
        val done = SketchBucket.pour(listOf(open), 100.0, 0.0, shown, 1.0, blue, 99)!!
        assertEquals(blue to 0, (done.items.single() as Shape).let { it.ink to it.fill })
        val again = pour(pour(listOf(thick(1), ring(2, 50.0)), 0.0, 0.0)!!.items, 0.0, 0.0, blue)!!
        assertNull(again.made)
        assertEquals(blue, (again.items[1] as Fill).color)
        assertEquals(WHITE_INK, again.items[0].ink)
    }

    @Test
    fun aRubbedPlaceBesideNothingColorsNothing() {
        val cut = line(1, -50.0, 0.0, 50.0, 0.0).rubbed(listOf(Rub(doubleArrayOf(0.0, -1.0, 0.0, 1.0), 40.0)))
        assertNull(inks(listOf(cut), 0.0, 0.0))
        assertEquals(listOf(blue), inks(listOf(cut), 30.0, 0.0))
        val photo = Photo(2, -40.0, -40.0, 80.0, 80.0, SketchImage(ByteArray(1), 1, 1))
        assertNull("a line under a photo", inks(listOf(line(1, -50.0, 0.0, 50.0, 0.0), photo), 0.0, 0.0))
    }

    @Test
    fun aFillLiesOverAPhotoAndUnderTheLine() {
        val photo = Photo(1, -200.0, -200.0, 400.0, 400.0, SketchImage(ByteArray(1), 1, 1))
        check(listOf(photo, ring(2, 50.0)), listOf(1, 99, 2), PI * 50 * 50)
        check(listOf(line(3, -190.0, 40.0, -45.0, 40.0), photo, ring(2, 50.0)), listOf(3, 1, 99, 2), PI * 50 * 50)
        check(listOf(ring(2, 150.0), Photo(1, 20.0, 20.0, 40.0, 40.0, photo.image)), listOf(99, 2, 1), PI * 150 * 150)
    }

    @Test
    fun aNeatShapeTakesTheColorItself() {
        val box = Shape(
            1, Form.Polygon, 0.0, 0.0, 100.0, 0.0, 0.0, 80.0, doubleArrayOf(-1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0), BLACK_INK, 3.0
        )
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
        assertEquals(
            setOf(1L, 2L, 99L),
            SketchEdits.inLasso(done.items, doubleArrayOf(-150.0, -150.0, 150.0, -150.0, 150.0, 150.0, -150.0, 150.0))
        )
        val rubbed = SketchEdits.rubbed(done.items, doubleArrayOf(80.0, -5.0, 80.0, 5.0), 10.0)
        assertEquals(1, rubbed.single { it.id == 99L }.rubs.size)
        assertEquals(0xFFFBE9A0.toInt(), look(sketch.with(items = rubbed)).getPixel(230, 150))
        assertTrue("nothing is left", SketchEdits.rubbed(done.items, doubleArrayOf(80.0, 0.0, 81.0, 0.0), 400.0).isEmpty())
        val back = SketchFile.read(SketchFile.write(sketch)).sketch
        assertEquals(sketch.board, back.board)
        assertEquals(areaOf(done.made!!), areaOf(back.items.first { it is Fill } as Fill), 1.0)
        val svg = String(SketchExport.write(context, sketch, SketchFormat.Svg))
        assertTrue(svg.contains("evenodd") && svg.contains("#fbe9a0"))
        val page = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        SketchExport.page(context, android.graphics.Canvas(page), sketch, Bounds(-150.0, -150.0, 150.0, 150.0), 1.0)
        assertEquals(listOf(red, sketch.board), listOf(page.getPixel(230, 150), page.getPixel(150, 150)))
        assertEquals(Color.alpha(picture.getPixel(0, 0)), 255)
    }

    private fun marker(id: Long, vararg points: Double) = Ink(id, 0xFFFBBC04.toInt(), 16.0, true, points)

    @Test
    fun aHighlighterLineIsNeverAnOutline() {
        val across = marker(2, -150.0, 0.0, 150.0, 0.0)
        val done = pour(listOf(ring(1, 100.0), across), 0.0, 40.0)!!
        assertEquals(listOf(99L, 1L, 2L), done.items.map { it.id })
        assertEquals("the whole loop", PI * 100 * 100, areaOf(done.made!!), PI * 100 * 100 * 0.03)
        val below = pour(listOf(across, ring(1, 100.0)), 0.0, 0.0)!!
        assertEquals("under the highlighter, also when it is tapped", listOf(99L, 2L, 1L), below.items.map { it.id })
        val drawn = Ink(3, 0xFFFBBC04.toInt(), 16.0, true, ring(3, 100.0).points)
        assertNull("a highlighter loop holds nothing", pour(listOf(drawn), 0.0, 0.0))
        assertEquals(listOf(blue), inks(listOf(across), 0.0, 0.0))
        assertTrue("still see-through", (pour(listOf(across), 0.0, 0.0)!!.items.single() as Ink).isMarker)
    }

    @Test
    fun aThickLineCrossingOnlyHalfTheLoopLeavesTheLoopWhole() {
        val half = thick(1, y = 60.0, wide = 120.0)
        check(listOf(half, ring(2, 100.0)), listOf(1, 99, 2), PI * 100 * 100, y = 50.0)
        val first = Ink(
            1,
            BLACK_INK,
            3.5,
            false,
            DoubleArray(62) { i -> (i / 2 * 6 * PI / 180).let { if (i % 2 == 0) 50 * cos(it) else 50 * sin(it) } }
        )
        val second = Ink(
            3,
            BLACK_INK,
            3.5,
            false,
            DoubleArray(62) { i -> ((i / 2 * 6 + 180) * PI / 180).let { if (i % 2 == 0) 50 * cos(it) else 50 * sin(it) } }
        )
        assertEquals("half before, half after", listOf(BLACK_INK, blue, BLACK_INK), inks(listOf(first, thick(2), second), 0.0, 0.0))
    }

    @Test
    fun anOpenLoopIsNotFilledAndItsOpeningIsFound() {
        for (wide in listOf(20.0, 30.0, 40.0)) {
            val open = listOf(ring(1, 100.0, open = wide / 100 * 180 / PI + 2))
            assertNull("$wide", pour(open, 0.0, 0.0))
            val found = checkNotNull(SketchBucket.opening(open, 0.0, 0.0, shown, 1.0)) { "$wide" }
            assertEquals("$wide", 100.0, found.x, 6.0)
            assertEquals("$wide", 0.0, found.y, 6.0)
        }
        assertNull(SketchBucket.opening(listOf(ring(1, 100.0, open = 90.0)), 0.0, 0.0, shown, 1.0))
        assertNull(SketchBucket.opening(listOf(ring(1, 100.0)), 300.0, 0.0, shown, 1.0))
        val small = ring(1, 18.0, open = 45.0)
        assertNull("an opening as wide as a third of the area", pour(listOf(small), 0.0, 0.0))
    }

    @Test
    fun aDashedLoopIsClosedAtEveryZoom() {
        for (dash in listOf(Dash.Dashed, Dash.Dotted)) for (zoom in listOf(0.2, 1.0, 20.0)) {
            val loop = Ink(1, BLACK_INK, 6.0, false, ring(1, 100.0).points, dash = dash)
            val window = Bounds(-180 / zoom, -390 / zoom, 180 / zoom, 390 / zoom)
            val fill = checkNotNull(SketchBucket.pour(listOf(loop), 0.0, 0.0, window, 1 / zoom, red, 99)) { "$dash at $zoom" }.made!!
            assertEquals("$dash at $zoom", PI * 100 * 100, areaOf(fill), PI * 100 * 100 * 0.01)
            val far = fill.contours.single().let { c ->
                (0 until c.size / 2).maxOf { abs(kotlin.math.hypot(c[it * 2], c[it * 2 + 1]) - 100) }
            }
            assertTrue("smooth: $far", far < 1.5)
        }
    }

    @Test
    fun aFillFromFarAwayReachesAThinLineSeenFromNear() {
        val zoom = 0.05
        val loop = Ink(
            1,
            BLACK_INK,
            1.0,
            false,
            DoubleArray(722) { i -> (i / 2 * PI / 180).let { if (i % 2 == 0) 2_000 * cos(it) else 2_000 * sin(it) } }
        )
        val fill = SketchBucket.pour(
            listOf(loop),
            0.0,
            0.0,
            Bounds(-180 / zoom, -390 / zoom, 180 / zoom, 390 / zoom),
            1 / zoom,
            red,
            99
        )!!.made!!
        val line = loop.tracks.single()
        val contour = Track(fill.contours.single().let { it + it.copyOf(2) }, 0.0)
        val worst = contour.evenly(3_000).let { at -> (0 until 3_000).maxOf { line.distance(at[it * 2], at[it * 2 + 1]) } }
        assertTrue("$worst", worst <= 0.5)
        val back = line.evenly(3_000).let { at -> (0 until 3_000).maxOf { contour.distance(at[it * 2], at[it * 2 + 1]) } }
        assertTrue("$back", back <= 0.5)
    }

    @Test
    fun hiddenLinesAreNoWallsAndAFillStopsAtTheEdgeOfALineBelow() {
        val photo = Photo(2, -60.0, -200.0, 400.0, 400.0, SketchImage(ByteArray(1), 1, 1))
        val done = pour(listOf(line(1, 20.0, -300.0, 20.0, 300.0), photo, ring(3, 50.0)), 0.0, 0.0)!!
        assertEquals("the hidden line does not cut it", PI * 50 * 50, areaOf(done.made!!), PI * 50 * 50 * 0.04)
        val wall = thick(1, y = 80.0, wide = 40.0)
        val over = Photo(2, -300.0, -300.0, 600.0, 340.0, photo.image)
        val cut = pour(listOf(wall, over, ring(3, 90.0)), 0.0, 0.0)!!
        assertEquals(listOf(1L, 2L, 99L, 3L), cut.items.map { it.id })
        assertEquals("up to the edge of the line", 60.0, cut.made!!.bounds.bottom, 3.0)
    }

    @Test
    fun wordsStayAboveAFill() {
        val words = Words(1, -20.0, -8.0, "yes", 16.0, BLACK_INK, 40.0, 16.0)
        assertEquals(listOf(99L, 1L, 2L), pour(listOf(words, ring(2, 60.0)), 0.0, 30.0)!!.items.map { it.id })
    }

    @Test
    fun aLoopTooSmallToAimAtWinsOverItsLine() {
        val zoom = 0.05
        val window = Bounds(-180 / zoom, -390 / zoom, 180 / zoom, 390 / zoom)
        for (x in listOf(0.0, 60.0, 60.0 + 4 / zoom)) {
            val done = checkNotNull(SketchBucket.pour(listOf(ring(1, 60.0)), x, 0.0, window, 1 / zoom, red, 99)) { "$x" }
            assertEquals("$x", listOf(99L, 1L), done.items.map { it.id })
        }
    }

    @Test
    fun theSameColorAgainChangesNothing() {
        val done = pour(listOf(ring(1, 60.0)), 0.0, 0.0)!!
        org.junit.Assert.assertSame(done.items, pour(done.items, 0.0, 0.0)!!.items)
        val black = listOf(line(1, -50.0, 0.0, 50.0, 0.0))
        org.junit.Assert.assertSame(black, pour(black, 0.0, 0.0, BLACK_INK)!!.items)
    }

    @Test
    fun aBayAtTheEdgeOfAGiantLineIsFilled() {
        for (half in listOf(1e3, 1e5, 1e7, 1e9)) for (isAbove in listOf(true, false)) {
            val giant = Ink(1, BLACK_INK, half * 2, false, doubleArrayOf(-half * 3, -half, half * 3, -half))
            val bay = listOf(line(2, -80.0, -20.0, -80.0, 100.0), line(3, -80.0, 100.0, 80.0, 100.0), line(4, 80.0, 100.0, 80.0, -20.0))
            val done = checkNotNull(pour(if (isAbove) bay + giant else listOf(giant) + bay, 0.0, 50.0)) { "$half $isAbove" }
            val fill = checkNotNull(done.made) { "$half $isAbove: the line was colored" }
            val filled = listOf(0.0 to 50.0, -76.0 to 5.0, 76.0 to 95.0, 0.0 to 2.0)
            val open = listOf(-90.0 to 50.0, 90.0 to 5.0, 0.0 to 110.0)
            val missed = filled.filter { (x, y) -> fill.contours.none { SketchEdits.isInside(it, x, y) } }
            assertTrue("$half $isAbove misses $missed", missed.isEmpty())
            val spilled = open.filter { (x, y) -> fill.contours.any { SketchEdits.isInside(it, x, y) } }
            assertTrue("$half $isAbove spills to $spilled", spilled.isEmpty())
        }
    }

    @Test
    fun aRingCrossedByAGiantLineIsFilledWhereItIsOpen() {
        for (half in listOf(1e3, 1e5, 1e7, 1e9)) for (tilt in listOf(0.0, 0.3)) {
            val middle = -half * hypot(1.0, tilt)
            val giant = Ink(1, BLACK_INK, half * 2, false, doubleArrayOf(-half * 3, middle - half * 3 * tilt, half * 3, middle + half * 3 * tilt))
            val fill = checkNotNull(pour(listOf(ring(2, 100.0), giant), 0.0, 60.0)?.made) { "$half $tilt" }
            assertTrue("$half $tilt", fill.contours.any { SketchEdits.isInside(it, 0.0, 80.0) })
            assertTrue("$half $tilt", fill.contours.none { SketchEdits.isInside(it, 0.0, 110.0) })
        }
    }

    @Test
    fun aRingOnAGiantLineIsFilled() {
        for (half in listOf(1e3, 1e5, 1e7, 1e9)) {
            val giant = Ink(1, BLACK_INK, half * 2, false, doubleArrayOf(-half * 3, 0.0, half * 3, 0.0))
            val fill = checkNotNull(pour(listOf(giant, ring(2, 100.0)), 0.0, 0.0)?.made) { "$half" }
            assertEquals("$half", PI * 100 * 100, areaOf(fill), PI * 100 * 100 * 0.03)
        }
    }
}
