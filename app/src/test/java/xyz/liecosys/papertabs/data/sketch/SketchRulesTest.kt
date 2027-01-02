// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchRulesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val red = 0xFFD93025.toInt()
    private val yellow = 0xFFFBBC04.toInt()

    private fun line(id: Long, vararg points: Double, width: Double = 4.0, isMarker: Boolean = false, color: Int = BLACK_INK) =
        Ink(id, color, width, isMarker, points)

    private fun long(id: Long, width: Double = 4.0) =
        Ink(id, BLACK_INK, width, false, DoubleArray(202) { if (it % 2 == 0) it.toDouble() else 0.0 })

    private fun ring(id: Long, r: Double) = Ink(
        id,
        BLACK_INK,
        4.0,
        false,
        DoubleArray(122) { i -> (i / 2 * 6 * PI / 180).let { if (i % 2 == 0) r * cos(it) else r * sin(it) } }
    )

    private fun box(id: Long, fill: Int = 0) =
        Shape(
            id,
            Form.Polygon,
            0.0,
            0.0,
            60.0,
            0.0,
            0.0,
            40.0,
            doubleArrayOf(-1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0),
            BLACK_INK,
            3.0,
            fill,
            fill != 0
        )

    private fun image(color: (Int, Int) -> Int): SketchImage {
        val made = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        for (x in 0 until 8) for (y in 0 until 8) made.setPixel(x, y, color(x, y))
        return SketchImage(java.io.ByteArrayOutputStream().also { made.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), 8, 8)
    }

    private fun look(sketch: Sketch, isDark: Boolean = false, look: ExportLook = ExportLook()) =
        SketchPicture.drawn(context, sketch, SketchView(0.0, 0.0, 1.0), 300, 300, isDark, look)

    @Test
    fun aLineRubbedThroughTheMiddleIsTwoLines() {
        val items = SketchEdits.rubbed(listOf(long(1), long(7)), doubleArrayOf(100.0, -30.0, 100.0, 30.0), 10.0)
        assertEquals(4, items.size)
        assertEquals("every line has its own number", 4, items.distinctBy { it.id }.size)
        assertTrue("nothing erased is left in it", items.all { it.rubs.isEmpty() })
        val (left, right) = items.take(2)
        assertTrue("${left.bounds.right}", left.bounds.right in 86.0..93.0)
        assertTrue("${right.bounds.left}", right.bounds.left in 107.0..114.0)
        assertEquals(setOf(left.id), SketchEdits.wholeThing(items.take(2), left))
        assertEquals("a corner cut off", 1, SketchEdits.rubbed(listOf(long(1)), doubleArrayOf(0.0, -30.0, 0.0, 30.0), 10.0).size)
        val dot = listOf(line(1, 5.0, 5.0))
        assertTrue(SketchEdits.rubbed(dot, doubleArrayOf(0.0, 5.0, 10.0, 5.0), 10.0).isEmpty())
    }

    @Test
    fun aThickLineIsCutOnlyWhereItIsRubbedThroughAndKeepsItsShape() {
        val thick = long(1, width = 40.0)
        val bitten = SketchEdits.rubbed(listOf(thick), doubleArrayOf(100.0, -20.0, 100.0, -15.0), 8.0)
        assertEquals("a bite is no cut", 1, bitten.size)
        assertEquals(1, bitten.single().rubs.size)
        val cut = SketchEdits.rubbed(listOf(thick), doubleArrayOf(100.0, -40.0, 100.0, 40.0), 8.0)
        assertEquals(2, cut.size)
        val seen = look(Sketch(cut, board = WHITE_INK))
        val truth = look(Sketch(listOf(thick.rubbed(listOf(Rub(doubleArrayOf(100.0, -40.0, 100.0, 40.0), 16.0)))), board = WHITE_INK))
        var different = 0
        for (x in 0 until 300) for (y in 0 until 300) if (abs(Color.red(seen.getPixel(x, y)) - Color.red(truth.getPixel(x, y))) > 60) different++
        assertTrue("$different", different < 30)
    }

    @Test
    fun anOldErasedLineIsCutWhenTheBoardOpens() {
        val old = Sketch(listOf(long(1).rubbed(listOf(Rub(doubleArrayOf(100.0, -9.0, 100.0, 9.0), 20.0))), ring(5, 50.0)))
        val next = SketchEdits.cutApart(old)
        assertEquals(3, next.items.size)
        assertSame(next, SketchEdits.cutApart(next))
    }

    @Test
    fun anOutlineTakesItsFillAlongAndAFillItsOutline() {
        val outline = ring(1, 100.0)
        val fill = SketchBucket.pour(listOf(outline), 0.0, 0.0, Bounds(-200.0, -200.0, 200.0, 200.0), 1.0, red, 9)!!
        val stranger = Fill(20, yellow, listOf(doubleArrayOf(-20.0, -20.0, 20.0, -20.0, 20.0, 20.0, -20.0, 20.0)))
        val items = fill.items + stranger + line(30, 300.0, 0.0, 400.0, 0.0)
        assertEquals(setOf(1L, 9L), SketchEdits.chosenBy(items, items.first { it.id == 1L }, 1.0))
        assertEquals(setOf(1L, 9L), SketchEdits.chosenBy(items, items.first { it.id == 9L }, 1.0))
        assertEquals("a patch without an outline", setOf(20L), SketchEdits.chosenBy(items, stranger, 1.0))
        val moved = SketchEdits.changed(items, setOf(1L, 9L), Change.move(50.0, 0.0))
        fun gap(all: List<SketchItem>) = all.first { it.id == 1L }.bounds.left - all.first { it.id == 9L }.bounds.left
        assertEquals(gap(items), gap(moved), 1e-9)
        val grouped = items.map { if (it.id == 20L || it.id == 30L) it.with(Extra(group = 4)) else it }
        assertEquals(setOf(20L, 30L), SketchEdits.chosenBy(grouped, grouped.first { it.id == 30L }, 1.0))
    }

    @Test
    fun oldPiecesOfOneLongLineCountAsOne() {
        val one = line(1, 0.0, 0.0, 50.0, 0.0)
        val two = line(2, 50.0, 0.0, 90.0, 20.0)
        val other = line(3, 90.0, 20.0, 120.0, 20.0, color = red)
        assertEquals(setOf(1L, 2L), SketchEdits.piecesOf(listOf(one, two, other), two))
        val done = SketchBucket.pour(listOf(one, two), 20.0, 0.0, Bounds(-200.0, -200.0, 200.0, 200.0), 1.0, red, 9)!!
        assertTrue(done.items.all { it.ink == red })
    }

    @Test
    fun aHighlighterGoesBehindInkAndWordsAndAboveFills() {
        val photo = Photo(1, -50.0, -50.0, 100.0, 100.0, image { _, _ -> Color.LTGRAY })
        val marker = line(9, -80.0, 0.0, 80.0, 0.0, width = 16.0, isMarker = true, color = yellow)
        assertEquals(0, SketchEdits.markerPlace(listOf(line(2, 0.0, -50.0, 0.0, 50.0), box(3)), marker))
        assertEquals(1, SketchEdits.markerPlace(listOf(photo, line(2, 0.0, -50.0, 0.0, 50.0)), marker))
        assertEquals(
            "a filled shape would hide it",
            2,
            SketchEdits.markerPlace(listOf(photo, box(3, red), line(2, 0.0, -50.0, 0.0, 50.0)), marker)
        )
        val far = Photo(4, 500.0, 500.0, 100.0, 100.0, photo.image)
        assertEquals(0, SketchEdits.markerPlace(listOf(far), marker))
        for (isDark in listOf(false, true)) {
            val ink = line(2, 0.0, -50.0, 0.0, 50.0, width = 12.0)
            val before = look(Sketch(listOf(ink)), isDark).getPixel(150, 150)
            assertEquals("the ink keeps its color, dark $isDark", before, look(Sketch(listOf(marker, ink)), isDark).getPixel(150, 150))
        }
    }

    @Test
    fun aLockedThingIsLeftAloneByEveryTool() {
        val locked = box(1, red).with(Extra(isLocked = true))
        val items = listOf(locked, line(2, -20.0, 0.0, 20.0, 0.0))
        assertNull(SketchEdits.itemAt(items, 30.0, 20.0, 6.0))
        assertEquals("what lies on it reacts", 2L, SketchEdits.itemAt(items, 0.0, 0.0, 6.0)!!.id)
        assertEquals(1L, SketchEdits.lockedAt(items, 30.0, 20.0, 4.0)!!.id)
        assertEquals(setOf(2L), SketchEdits.inLasso(items, doubleArrayOf(-90.0, -90.0, 90.0, -90.0, 90.0, 90.0, -90.0, 90.0)))
        assertSame(items, SketchEdits.rubbed(items, doubleArrayOf(40.0, 20.0, 50.0, 30.0), 5.0))
        val done = SketchBucket.pour(items, 30.0, 20.0, Bounds(-200.0, -200.0, 200.0, 200.0), 1.0, yellow, 9)!!
        assertTrue(done.isLocked && done.items === items)
        val copy = SketchEdits.copies(listOf(locked), 5, 1.0, 1.0).single()
        assertFalse("a copy is free", copy.isLocked)
    }

    @Test
    fun theOrderJumpsPastWhatOverlaps() {
        val under = line(1, -20.0, 0.0, 20.0, 0.0)
        val far = line(2, 500.0, 0.0, 520.0, 0.0)
        val over = line(3, 0.0, -20.0, 0.0, 20.0)
        val items = listOf(under, far, over)
        fun ids(next: List<SketchItem>) = next.map { it.id }
        assertEquals(listOf(2L, 3L, 1L), ids(SketchEdits.forward(items, setOf(1))))
        assertEquals(listOf(3L, 1L, 2L), ids(SketchEdits.backward(items, setOf(3))))
        assertSame(items, SketchEdits.backward(items, setOf(1)))
        assertEquals(listOf(1L, 2L, 3L), ids(SketchEdits.toFront(items, setOf(3))))
        assertEquals(listOf(3L, 1L, 2L), ids(SketchEdits.toBack(items, setOf(3))))
    }

    @Test
    fun everythingCanBeTurnedAndFlippedAndComesBack() {
        val photo = Photo(1, -50.0, -30.0, 100.0, 60.0, image { x, _ -> if (x < 4) Color.RED else Color.BLUE })
        val words = Words(2, 60.0, 10.0, "Hello", 16.0, BLACK_INK, 40.0, 20.0)
        val items = listOf(
            photo,
            words,
            box(3, red).labelled("Hi", 12.0),
            Arrow(4, -90.0, 60.0, 90.0, 90.0, 0.3, false, true, red, 3.0),
            ring(5, 30.0)
        )
        val quarter = Turn(0.0, 0.0, PI / 2)
        var turned: List<SketchItem> = items
        repeat(4) { turned = turned.map { it.turned(quarter) } }
        items.zip(turned).forEach { (a, b) ->
            assertEquals(a.bounds.left, b.bounds.left, 1e-6)
            assertEquals(a.bounds.bottom, b.bounds.bottom, 1e-6)
            assertEquals(0.0, b.extra.angle, 0.0)
        }
        val once = photo.turned(quarter) as Photo
        assertEquals(60.0, once.bounds.width, 1e-6)
        assertEquals("left is up now", Color.RED, look(Sketch(listOf(once))).getPixel(150, 120))
        assertEquals(Color.BLUE, look(Sketch(listOf(once))).getPixel(150, 180))
        val mirrored = photo.flipped(0.0, true)
        assertEquals(Color.BLUE, look(Sketch(listOf(mirrored))).getPixel(120, 150))
        assertEquals(Color.RED, look(Sketch(listOf(photo.flipped(0.0, false)))).getPixel(120, 150))
        items.forEach { item ->
            val back = item.flipped(7.0, true).flipped(7.0, true)
            assertEquals(item.bounds.left, back.bounds.left, 1e-6)
            assertEquals(item.extra.isMirrored, back.extra.isMirrored)
        }
        val slanted = photo.turned(Turn(0.0, 0.0, PI / 4))
        assertNull("beside its corner", SketchEdits.itemAt(listOf(slanted), slanted.bounds.left + 4, slanted.bounds.top + 4, 1.0))
        assertNotNull(SketchEdits.itemAt(listOf(slanted), 0.0, 0.0, 1.0))
        val picture = look(Sketch(turned, board = WHITE_INK))
        val page = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val mixed = Sketch(listOf(once, words.turned(Turn(70.0, 20.0, 0.6))), board = WHITE_INK)
        SketchExport.page(context, android.graphics.Canvas(page), mixed, Bounds(-150.0, -150.0, 150.0, 150.0), 1.0)
        val seen = look(mixed)
        var different = 0
        for (x in 0 until 300) for (y in 0 until 300) if (abs(Color.green(seen.getPixel(x, y)) - Color.green(page.getPixel(x, y))) > 90) different++
        assertTrue("the page looks like the board: $different", different < 400)
        assertNotNull(picture)
        assertTrue(String(SketchExport.write(context, mixed, SketchFormat.Svg)).contains("rotate("))
    }

    @Test
    fun theNewPartsAreStoredAndPlainDrawingsStayInTheOldForm() {
        val photo = Photo(
            1,
            0.0,
            0.0,
            10.0,
            10.0,
            image { _, _ -> Color.RED },
            Extra(isLocked = true, angle = 0.7, strength = 120, isMirrored = true)
        )
        val words = Words(
            2,
            0.0,
            0.0,
            "a",
            5.0,
            red,
            9.0,
            6.0,
            extra = Extra(isBold = true, side = Side.End, font = "handwriting", isWrapped = true, group = 77)
        )
        val sketch = Sketch(
            listOf(photo, words, line(3, 0.0, 0.0, 5.0, 5.0)),
            listOf(Spot(1.0, 2.0, 3.0, 0), Spot(1.0, 2.0, 3.0, 1, "Kitchen"), Spot(4.0, 5.0, 6.0, 2))
        )
        val stored = SketchFile.read(SketchFile.write(sketch))
        assertFalse(stored.isPartial)
        val a = stored.sketch.items[0].extra
        assertTrue(a.isLocked && a.isMirrored && a.angle == 0.7 && a.strength == 120 && a.group == 0L)
        val b = stored.sketch.items[1].extra
        assertTrue(b.isBold && b.side == Side.End && b.font == "handwriting" && b.isWrapped && b.group == 77L && !b.isLocked)
        assertTrue(stored.sketch.items[2].extra.isPlain)
        assertEquals(listOf("", "Kitchen", ""), stored.sketch.spots.map { it.name })
        assertTrue(SketchShare.isSafe(stored.sketch))
        assertFalse(SketchShare.isSafe(Sketch(listOf(line(3, 0.0, 0.0, 5.0, 5.0).with(Extra(font = "x".repeat(200)))))))
        val plain = SketchFile.write(Sketch(listOf(line(3, 0.0, 0.0, 5.0, 5.0)), listOf(Spot(1.0, 2.0, 3.0, 0))))
        assertFalse("older versions can open it", SketchFile.isNew(plain))
    }

    @Test
    fun brokenNewPartsNeverCrash() {
        val photo = Photo(1, 0.0, 0.0, 10.0, 10.0, image { _, _ -> Color.RED }, Extra(isLocked = true, angle = 0.7, group = 3))
        val whole = SketchFile.write(Sketch(listOf(photo, line(2, 0.0, 0.0, 9.0, 9.0).with(Extra(group = 3)))))
        val random = java.util.Random(4)
        repeat(600) {
            val bytes = whole.copyOf()
            repeat(1 + random.nextInt(3)) { bytes[bytes.size - 1 - random.nextInt(90)] = random.nextInt().toByte() }
            try {
                SketchFile.read(bytes)
            } catch (_: DamagedDrawing) {
            } catch (_: NewerDrawing) {
            }
        }
    }

    @Test
    fun blackInkTurnsWhiteWhenTheBoardTurnsDark() {
        val navy = 0xFF101840.toInt()
        val sketch = Sketch(listOf(line(1, 0.0, 0.0, 9.0, 9.0), line(2, 0.0, 0.0, 9.0, 9.0, color = red), box(3, BLACK_INK)))
        val dark = BoardColors.with(sketch, navy)
        assertEquals(listOf(WHITE_INK, red, WHITE_INK), dark.items.map { it.ink })
        assertEquals(WHITE_INK, (dark.items[2] as Shape).fill)
        assertEquals(listOf(BLACK_INK, red, BLACK_INK), BoardColors.with(dark, 0).items.map { it.ink })
        assertSame("from light to light nothing is rewritten", sketch.items, BoardColors.with(sketch, yellow).items)
        assertEquals(WHITE_INK, BoardColors.onBoard(BLACK_INK, BLACK_INK))
        assertTrue(BoardColors.contrast(BoardColors.onBoard(BLACK_INK, BLACK_INK), BLACK_INK) >= 4.5)
        assertEquals(BLACK_INK, BoardColors.onBoard(BLACK_INK, yellow))
        val old = Sketch(listOf(line(1, 0.0, 0.0, 9.0, 9.0, color = WHITE_INK)), board = navy)
        assertEquals("opening changes nothing", WHITE_INK, SketchFile.read(SketchFile.write(old)).sketch.items.single().ink)
    }

    @Test
    fun aPictureCanLeaveOutTheBackgroundAndShowThePattern() {
        val sketch = Sketch(listOf(line(1, -50.0, 0.0, 50.0, 0.0)))
        assertEquals(0, look(sketch, look = ExportLook(hasBackground = false)).getPixel(10, 10))
        assertEquals(255, Color.alpha(look(sketch).getPixel(10, 10)))
        val lined = sketch.with(paper = Paper.Lines)
        val plain = look(lined)
        val pattern = look(lined, look = ExportLook(hasPattern = true))
        assertTrue((0 until 300).any { plain.getPixel(3, it) != pattern.getPixel(3, it) })
        val svg = String(SketchExport.write(context, sketch, SketchFormat.Svg, ExportLook(hasBackground = false)))
        assertFalse(svg.contains("<rect"))
        val (width, height) = SketchPicture.sizeOf(sketch, 1_600, ExportLook(window = Bounds(0.0, 0.0, 100.0, 200.0)))
        assertEquals(800 to 1_600, width to height)
        assertEquals(
            1_600,
            android.graphics.BitmapFactory.decodeByteArray(
                SketchExport.write(context, sketch, SketchFormat.Png, ExportLook(side = ExportLook.SMALL)).let { it },
                0,
                SketchExport.write(context, sketch, SketchFormat.Png, ExportLook(side = ExportLook.SMALL)).size
            ).width
        )
    }

    @Test
    fun aSeeThroughLineDoesNotGetDarkerWhereItCrossesItself() {
        val half = 0x80D93025.toInt()
        val knot = Ink(1, half, 12.0, false, doubleArrayOf(-60.0, -60.0, 60.0, 60.0, 60.0, -60.0, -60.0, 60.0))
        val seen = look(Sketch(listOf(knot), board = WHITE_INK))
        assertEquals(seen.getPixel(150 - 40, 150 - 40), seen.getPixel(150, 150))
        assertEquals(0x80FFFFFF.toInt(), shownColor(0x801E1D1A.toInt(), true))
    }

    @Test
    fun aFullBoardCanStillBeErasedAndOpenedAgain() {
        val many = (1..40L).map { id ->
            Ink(id, BLACK_INK, 4.0, false, DoubleArray(20_000) { i -> if (i % 2 == 0) i / 20.0 else id * 20.0 })
        }
        val rubbed = SketchEdits.rubbed(many, doubleArrayOf(500.0, 0.0, 500.0, 900.0), 10.0)
        assertEquals(80, rubbed.size)
        assertEquals(80, SketchFile.read(SketchFile.write(Sketch(rubbed))).sketch.items.size)
    }
}
