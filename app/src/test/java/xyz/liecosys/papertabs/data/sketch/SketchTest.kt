package xyz.liecosys.papertabs.data.sketch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val red = 0xFFD93025.toInt()
    private val blue = 0xFF0B57D0.toInt()

    private fun box(
        id: Long,
        x: Double,
        y: Double,
        wide: Double,
        tall: Double,
        fill: Int = 0,
        label: String = "",
        dash: Dash = Dash.Solid
    ) = Shape(
        id, Form.Polygon, x, y, wide / 2, 0.0, 0.0, tall / 2, doubleArrayOf(
            -1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0
        ), BLACK_INK, 3.0, fill,
        dash = dash, label = label, labelSize = 18.0
    )

    private fun shape(id: Long, form: Form, x: Double, y: Double, r: Double, fill: Int = 0, corners: DoubleArray = DoubleArray(0)) =
        Shape(id, form, x, y, r, 0.0, 0.0, r * 0.75, corners, blue, 3.0, fill)

    private fun photo(): SketchImage {
        val bitmap = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(90, 160, 210))
        Canvas(bitmap).drawCircle(100f, 60f, 40f, android.graphics.Paint().apply { color = Color.YELLOW })
        return SketchImage(ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), 200, 120)
    }

    private fun everything(): Sketch {
        val wave = DoubleArray(80) { if (it % 2 == 0) it * 4.0 else 330 + 25 * sin(it / 6.0) }
        val star = DoubleArray(20) { i ->
            val far = if (i / 2 % 2 == 0) 1.0 else 0.42
            val angle = -PI / 2 + PI * (i / 2) / 5
            if (i % 2 == 0) far * cos(angle) else far * sin(angle)
        }
        val items = listOf(
            box(1, 80.0, 50.0, 140.0, 80.0, fill = 0xFFFBBC04.toInt(), label = "Start & go"),
            shape(2, Form.Oval, 320.0, 60.0, 60.0, red),
            Arrow(3, 0.0, 0.0, 1.0, 1.0, 0.0, false, true, BLACK_INK, 3.0, from = 1, to = 2),
            shape(4, Form.Cylinder, 70.0, 190.0, 50.0),
            shape(5, Form.Cloud, 210.0, 190.0, 60.0, WHITE_INK),
            shape(6, Form.Bubble, 340.0, 180.0, 50.0, corners = doubleArrayOf(-0.6, 1.5)),
            shape(7, Form.Polygon, 460.0, 190.0, 50.0, blue, star),
            Ink(8, red, 5.0, false, wave, FloatArray(40) { 0.6f + (it % 13) / 20f }),
            Ink(9, 0xFFFBBC04.toInt(), 22.0, true, doubleArrayOf(20.0, 400.0, 120.0, 395.0, 300.0, 405.0)),
            Ink(10, BLACK_INK, 4.0, false, doubleArrayOf(20.0, 440.0, 160.0, 460.0, 320.0, 430.0), dash = Dash.Dashed),
            Arrow(11, 350.0, 440.0, 520.0, 440.0, 0.3, true, true, blue, 3.0, Dash.Dotted),
            SketchText.measured(app, Words(12, 350.0, 300.0, "Deep zoom works\nsecond line", 20.0, BLACK_INK, 200.0, 0.0), 200.0),
            SketchText.measured(app, Words(13, 350.0, 360.0, "Party \uD83C\uDF89", 20.0, BLACK_INK, 200.0, 0.0), 200.0),
            Photo(14, 440.0, 20.0, 100.0, 60.0, photo()),
            Ink(
                15,
                BLACK_INK,
                16.0,
                false,
                doubleArrayOf(20.0, 500.0, 320.0, 500.0)
            ).rubbed(listOf(Rub(doubleArrayOf(150.0, 480.0, 190.0, 494.0), 14.0)))
        )
        return Sketch(SketchEdits.settled(items), listOf(Spot(1.0, 2.0, 30.0, 1)), Paper.Squares)
    }

    private fun look(name: String, bytes: ByteArray) {
        val folder = System.getenv("LOOKS") ?: return
        File(folder, name).writeBytes(bytes)
    }

    private fun drawn(items: List<SketchItem>, view: SketchView, side: Int = 200): Bitmap {
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        SketchPainter(app).draw(Canvas(bitmap), items, view, side.toFloat(), side.toFloat(), false)
        return bitmap
    }

    @Test
    fun aBoardComesBackFromItsFile() {
        val before = everything()
        val saved = Sketch(before.items.take(2) + before.items[13])
        val read = SketchFile.read(SketchFile.write(before, isDraft = true, saved = saved))
        assertTrue(read.isDraft)
        assertEquals(3, read.saved!!.items.size)
        assertSame("one picture is stored once", (read.sketch.items[13] as Photo).image, (read.saved.items[2] as Photo).image)
        assertEquals(Paper.Squares, read.sketch.paper)
        assertEquals(30.0, read.sketch.spots.single().scale, 0.0)
        assertEquals(before.items.map { it.javaClass to it.id }, read.sketch.items.map { it.javaClass to it.id })
        val one = SketchPicture.drawn(app, before, 700, false)
        val two = SketchPicture.drawn(app, read.sketch, 700, false)
        assertTrue(one.sameAs(two))
        assertNull(SketchFile.read(SketchFile.write(saved)).saved)
    }

    @Test
    fun aDamagedOrHostileFileIsRefusedWithoutACrash() {
        val good = SketchFile.write(everything())
        assertNotNull(SketchFile.read(good))
        assertThrows(DamagedDrawing::class.java) { SketchFile.read(ByteArray(0)) }
        assertThrows(DamagedDrawing::class.java) { SketchFile.read(good.copyOf(good.size / 2)) }
        val random = java.util.Random(7)
        repeat(300) {
            val bad = good.clone()
            repeat(6) { bad[random.nextInt(bad.size)] = random.nextInt(256).toByte() }
            val problem = runCatching { SketchFile.read(bad) }.exceptionOrNull()
            assertTrue("$problem", problem == null || problem is DamagedDrawing || problem is NewerDrawing)
        }
        val huge = good.clone()
        java.nio.ByteBuffer.wrap(huge).putInt(4, Int.MAX_VALUE)
        assertThrows(DamagedDrawing::class.java) { SketchFile.read(huge) }
    }

    @Test
    fun inkStaysSharpAndInPlaceAtEveryZoom() {
        val ring = Shape(1, Form.Oval, 0.0, 0.0, 100.0, 0.0, 0.0, 100.0, DoubleArray(0), red, 4.0)
        val line = Ink(2, blue, 6.0, false, doubleArrayOf(-3_000.0, 500.0, 0.0, 500.0, 3_000.0, 500.0))
        val word = SketchText.measured(app, Words(3, 0.0, 900.0, "I", 100.0, BLACK_INK, 500.0, 0.0), 500.0)
        val items = listOf(ring, line, word)
        for (scale in listOf(1.0, 40.0, 2_000.0, 90_000.0)) {
            val angle = 0.7
            fun ringAt(radius: Double) = drawn(items, SketchView(radius * cos(angle), radius * sin(angle), scale)).getPixel(100, 100)
            val step = 8 / scale
            if (scale > 10) {
                assertEquals("inside the outer edge at $scale", red, ringAt(102 - step))
                assertEquals("inside the inner edge at $scale", red, ringAt(98 + step))
            }
            assertEquals("outside at $scale", Color.WHITE, ringAt(102 + step))
            assertEquals("the hole at $scale", Color.WHITE, ringAt(98 - step))
            fun lineAt(off: Double) = drawn(items, SketchView(1_234.5, 500 + off, scale)).getPixel(100, 100)
            assertEquals(blue, lineAt(0.0))
            if (scale > 10) assertEquals(blue, lineAt(3 - step))
            assertEquals(Color.WHITE, lineAt(3 + step))
        }
        val near = drawn(items, SketchView(0.0, 500.0 - 3, 90_000.0))
        assertEquals(Color.WHITE, near.getPixel(100, 90))
        assertEquals(blue, near.getPixel(100, 110))
        val middle = word.bounds
        val stem = (0 until 400).map { middle.left + middle.width * it / 400 }.first {
            drawn(items, SketchView(it, middle.centerY, 50.0), 20).getPixel(10, 10) == BLACK_INK
        }
        assertEquals(
            "a letter from very near",
            BLACK_INK,
            drawn(items, SketchView(stem + 0.5, middle.centerY, 5_000.0), 20).getPixel(10, 10)
        )
    }

    @Test
    fun zoomingInAndOutAgainEndsWhereItStarted() {
        var view = SketchView(12.0, 7.0, 2.0)
        repeat(100) { view = view.zoomed(1.2, 300.0, 200.0, 720.0, 1500.0) }
        assertEquals(SketchView.CLOSEST, view.scale, 1.0)
        assertTrue(SketchView.CLOSEST / SketchView.FARTHEST >= 100_000)
        val to = SketchView(400.0, -80.0, 9_000.0)
        val from = SketchView(0.0, 0.0, 0.01)
        assertEquals(from, from.toward(to, 0.0))
        assertEquals(to, from.toward(to, 1.0))
        var last = from.scale
        for (i in 1..20) from.toward(to, i / 20.0).let {
            assertTrue(it.scale > last)
            last = it.scale
        }
    }

    @Test
    fun aTripToASpotIsSmoothAndShowsBothEndsOnTheWay() {
        val wide = 720.0
        val tall = 1_500.0
        val from = SketchView(0.0, 0.0, 2.0)
        val far = SketchView(9_000.0, -4_000.0, 6.0)
        val trip = from.tour(far, wide, tall)
        assertEquals(from, trip.at(0.0))
        assertEquals(far, trip.at(1.0))
        assertTrue("${trip.lasts}", trip.lasts in 2_000..3_500)
        val steps = (0..200).map { trip.at(it / 200.0) }
        val widest = steps.minBy { it.scale }.shown(wide, tall)
        assertTrue(
            "start and goal both fit",
            widest.grown(widest.width * 0.02).holds(far.shown(wide, tall)) ||
                widest.width * 1.6 >= from.shown(wide, tall).joined(far.shown(wide, tall)).width
        )
        steps.zipWithNext { a, b ->
            assertTrue(
                "no jump",
                kotlin.math.hypot(b.x - a.x, b.y - a.y) * minOf(a.scale, b.scale) < wide * 0.08 && b.scale / a.scale in 0.85..1.18
            )
        }
        assertTrue("a soft start", steps[4].scale / from.scale > 0.98)
        val near = from.tour(SketchView(60.0, 40.0, 4.0), wide, tall)
        assertTrue("${near.lasts}", near.lasts in 1_450..2_000)
        assertTrue("never out first", (0..50).all { near.at(it / 50.0).scale >= 2.0 - 1e-9 })
        assertEquals(4_390, from.tour(SketchView(1e6, 1e6, 90_000.0), wide, tall).lasts)
    }

    @Test
    fun arrowsFollowTheirShapesAndLetGoWhenOneIsDeleted() {
        val items = SketchEdits.settled(
            listOf(
                box(1, 0.0, 0.0, 100.0, 60.0),
                box(2, 400.0, 0.0, 100.0, 60.0),
                Arrow(3, 0.0, 0.0, 9.0, 9.0, 0.0, false, true, red, 2.0, from = 1, to = 2)
            )
        )
        val before = items[2] as Arrow
        assertTrue(before.x1 in 50.0..56.0 && before.x2 in 344.0..350.0)
        val moved = SketchEdits.changed(items, setOf(2L), Change.move(0.0, 400.0))[2] as Arrow
        assertTrue(moved.y2 > 300 && moved.x1 < before.x1 + 1)
        val left = SketchEdits.without(items, setOf(2L))
        val free = left.last() as Arrow
        assertEquals(0L, free.to)
        assertEquals(1L, free.from)
        assertEquals(before.x2, free.x2, 1e-9)
        val copies = SketchEdits.copies(items, 10, 5.0, 5.0)
        assertEquals(listOf(10L, 11L), (copies[2] as Arrow).let { listOf(it.from, it.to) })
    }

    @Test
    fun aRubberTakesOnlyWhatItCoversAndNothingIsLeftOfAGoneLine() {
        val line = Ink(1, red, 10.0, false, doubleArrayOf(0.0, 0.0, 100.0, 0.0))
        val half = line.rubbed(listOf(Rub(doubleArrayOf(40.0, -8.0, 60.0, -8.0), 14.0)))
        val seen = drawn(listOf(half), SketchView(50.0, 0.0, 2.0))
        assertEquals(Color.WHITE, seen.getPixel(100, 93))
        assertEquals(red, seen.getPixel(100, 104))
        assertFalse(SketchEdits.isRubbedOut(half))
        assertTrue(SketchEdits.isRubbedOut(line.rubbed(listOf(Rub(doubleArrayOf(-10.0, 0.0, 110.0, 0.0), 14.0)))))
        assertTrue(
            SketchEdits.isRubbedOut(
                line.rubbed(listOf(Rub(doubleArrayOf(-10.0, 3.0, 110.0, 3.0), 9.0), Rub(doubleArrayOf(-10.0, -3.0, 110.0, -3.0), 9.0)))
            )
        )
        val moved = half.changed(Change.move(300.0, 0.0))
        assertEquals("the hole moves with the line", Color.WHITE, drawn(listOf(moved), SketchView(350.0, 0.0, 2.0)).getPixel(100, 93))
    }

    @Test
    fun tapsAndLassoFindTheRightThings() {
        val items = listOf(
            box(1, 0.0, 0.0, 200.0, 200.0),
            box(2, 0.0, 0.0, 40.0, 40.0),
            Ink(3, red, 4.0, false, doubleArrayOf(300.0, 0.0, 400.0, 0.0))
        )
        assertEquals(2L, SketchEdits.itemAt(items, 0.0, 0.0, 5.0)!!.id)
        assertEquals(1L, SketchEdits.itemAt(items, 60.0, 60.0, 5.0)!!.id)
        assertEquals(3L, SketchEdits.itemAt(items, 350.0, 6.0, 5.0)!!.id)
        assertNull(SketchEdits.itemAt(items, 350.0, 60.0, 5.0))
        assertEquals(setOf(2L), SketchEdits.inLasso(items, doubleArrayOf(-50.0, -50.0, 50.0, -50.0, 50.0, 50.0, -50.0, 50.0)))
        assertEquals(
            setOf(1L, 2L, 3L),
            SketchEdits.inLasso(items, doubleArrayOf(-150.0, -150.0, 500.0, -150.0, 500.0, 150.0, -150.0, 150.0))
        )
    }

    @Test
    fun dashesLeaveGapsAndNeverRunAway() {
        val dashed = Ink(1, BLACK_INK, 4.0, false, doubleArrayOf(0.0, 0.0, 150.0, 0.0), dash = Dash.Dashed)
        val seen = drawn(listOf(dashed), SketchView(75.0, 0.0, 1.0))
        val row = (30 until 170).map { seen.getPixel(it, 100) == Color.WHITE }
        assertTrue(row.count { it } in 20..100)
        val long = Ink(2, BLACK_INK, 0.001, false, doubleArrayOf(0.0, 0.0, 1e6, 0.0), dash = Dash.Dotted)
        assertTrue(long.traces.size < 1_600)
        assertArrayEquals(doubleArrayOf(0.0, 0.0), long.traces[0].curves.points.copyOf(2), 0.0)
        assertTrue(hypot(long.traces.last().curves.points[0] - 1e6, 0.0) < 2_000)
    }

    @Test
    fun everyFormatIsWritten() {
        val sketch = everything()
        look("all-light.png", SketchExport.write(app, sketch, SketchFormat.Png))
        ByteArrayOutputStream().also {
            SketchPicture.drawn(app, sketch, 1_200, isDark = true).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.let { look("all-dark.png", it.toByteArray()) }
        val svg = SketchExport.write(app, sketch, SketchFormat.Svg)
        look("all.svg", svg)
        val text = String(svg)
        assertTrue(text.startsWith("<svg") && text.trimEnd().endsWith("</svg>"))
        assertFalse(text.contains("NaN") || text.contains("Infinity"))
        assertTrue(text.contains("mask=") && text.contains("data:image/png;base64,"))
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.inputStream())
        val frame = SketchPicture.framed(sketch)
        val page = Bitmap.createBitmap(1_400, (1_400 * frame.height / frame.width).toInt(), Bitmap.Config.ARGB_8888)
        page.eraseColor(Color.WHITE)
        SketchExport.page(app, Canvas(page), sketch, frame, 1_400 / frame.width)
        look("all-page.png", ByteArrayOutputStream().also { page.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
        fun at(x: Double, y: Double) =
            page.getPixel(((x - frame.left) * 1_400 / frame.width).toInt(), ((y - frame.top) * 1_400 / frame.width).toInt())
        assertEquals(BLACK_INK, at(80.0, 500.0))
        assertEquals("the rubbed part is open", Color.WHITE, at(170.0, 494.0))
    }

    @Test
    fun anArrowFromABigShapeStartsAtItsEdgeEvenWhenTheOtherIsNear() {
        val items = listOf(
            box(1, 0.0, 0.0, 400.0, 20.0),
            box(2, 300.0, 0.0, 20.0, 20.0),
            Arrow(3, 0.0, 0.0, 9.0, 9.0, 0.0, false, true, red, 2.0, from = 1, to = 2)
        )
        val arrow = SketchEdits.settled(items).last() as Arrow
        assertTrue("${arrow.x1}", arrow.x1 in 200.0..230.0)
        assertTrue("${arrow.x2}", arrow.x2 in 270.0..290.0)
    }

    @Test
    fun theNameKeepsItsColorsInAnSvg() {
        val sketch = Sketch(listOf(Words(1, 0.0, 0.0, "by LIECOSYS now", 20.0, BLACK_INK, 400.0, 30.0)))
        val svg = String(SketchExport.write(app, sketch, SketchFormat.Svg))
        assertEquals(4, Regex("<path fill=\"#[0-9a-fA-F]+\"").findAll(svg).map { it.value }.toSet().size)
    }
}
