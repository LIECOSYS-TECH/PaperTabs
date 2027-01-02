// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.app.Application
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import java.nio.ByteBuffer
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.security.BackupCipher
import xyz.liecosys.papertabs.data.security.NewerBackupException
import xyz.liecosys.papertabs.support.SketchParts

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SketchLayoutTest {
    private val line = Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0), dash = Dash.Dashed)
    private val fill = Fill(2, Color.RED, listOf(doubleArrayOf(0.0, 0.0, 30.0, 0.0, 30.0, 30.0)))
    private val circle = Shape(3, Form.Oval, 60.0, 60.0, 20.0, 0.0, 0.0, 20.0, DoubleArray(0), Color.BLUE, 3.0)
    private val sketch = Sketch(listOf(line, fill, circle), listOf(Spot(1.0, 2.0, 3.0, 1)), Paper.Lines, 0xFFFBE9A0.toInt())
    private val bytes = SketchFile.write(sketch)
    private val store = PictureStore(ApplicationProvider.getApplicationContext())

    private fun shared(body: ByteArray, passphrase: String? = null): ByteArray {
        val head = SketchShare.write(sketch, passphrase).copyOf(SketchShare.HEAD_BYTES)
        if (passphrase != null) return BackupCipher.lock(head, body, passphrase)
        return head + MessageDigest.getInstance("SHA-256").digest(head + body) + body
    }

    private fun open(file: ByteArray, passphrase: String? = null) = SketchShare.read(SketchShare.load(file.inputStream()), passphrase)

    private fun assertPartial(bytes: ByteArray, items: Int) {
        val stored = SketchFile.read(bytes)
        assertTrue(stored.isPartial)
        assertArrayEquals(bytes, stored.original)
        assertEquals(items, stored.sketch.items.size)
    }

    @Test
    fun aMarkerFromLaterSaysNewerAndNotDamaged() {
        for (last in listOf('4', '9', 'A')) {
            val later = bytes.copyOf().also { it[3] = last.code.toByte() }
            assertThrows(NewerDrawing::class.java) { SketchFile.read(later) }
            assertThrows(NewerDrawing::class.java) { open(shared(later)) }
            assertThrows(NewerDrawing::class.java) { open(shared(later, "river lamp stone"), "river lamp stone") }
        }
        assertThrows(DamagedDrawing::class.java) { SketchFile.read(bytes.copyOf().also { it[0] = 9 }) }
        assertThrows(NewerDrawing::class.java) { SketchShare.load(shared(bytes).also { it[6] = 2 }.inputStream()) }
        assertThrows(NewerBackupException::class.java) {
            open(shared(bytes, "river lamp stone").also { it[SketchShare.HEAD_BYTES] = 3 }, "river lamp stone")
        }
    }

    @Test
    fun everythingComesBackFromTheNewLayout() {
        val back = SketchFile.read(bytes)
        assertFalse(back.isPartial)
        assertEquals("PTB3", String(bytes.copyOf(4)))
        assertEquals(sketch.items.map { it.id to it::class }, back.sketch.items.map { it.id to it::class })
        assertEquals(Paper.Lines, back.sketch.paper)
        assertEquals(sketch.board, back.sketch.board)
        assertEquals(3.0, back.sketch.spots.single().scale, 0.0)
        assertEquals(Dash.Dashed, (back.sketch.items[0] as Ink).dash)
        assertArrayEquals(bytes, SketchFile.write(back.sketch))
        val draft = SketchFile.read(SketchFile.write(sketch, isDraft = true, saved = Sketch(listOf(line))))
        assertTrue(draft.isDraft)
        assertEquals(1, draft.saved!!.items.size)
    }

    @Test
    fun anUnknownPartIsSkippedOnlyWhenItAllowsThat() {
        for (type in listOf(7, 40, 63, 67, 255)) {
            assertPartial(SketchParts.add(bytes, type, canSkip = true, ByteArray(33)), items = 3)
            assertThrows(NewerDrawing::class.java) { SketchFile.read(SketchParts.add(bytes, type, canSkip = false, ByteArray(33))) }
        }
        assertPartial(SketchParts.addOutside(bytes, 90, canSkip = true, ByteArray(5)), items = 3)
        assertThrows(NewerDrawing::class.java) { SketchFile.read(SketchParts.addOutside(bytes, 90, canSkip = false, ByteArray(5))) }
        assertPartial(SketchParts.longer(bytes, SketchParts.INK, ByteArray(9)), items = 3)
        assertPartial(SketchParts.longer(bytes, SketchParts.PAPER, ByteArray(1)), items = 3)
    }

    @Test
    fun unknownLooksFallBackAndNeverLoseTheOriginal() {
        val dashed = SketchParts.change(bytes, SketchParts.INK) { it.put(8 + 4 + 8 + 1, 77) }
        assertPartial(dashed, items = 3)
        assertEquals(Dash.Solid, (SketchFile.read(dashed).sketch.items[0] as Ink).dash)
        val paper = SketchParts.change(bytes, SketchParts.PAPER) { it.put(0, 77) }
        assertPartial(paper, items = 3)
        assertEquals(Paper.Plain, SketchFile.read(paper).sketch.paper)
        val form = SketchParts.change(bytes, SketchParts.SHAPE) { it.put(8, 77) }
        assertPartial(form, items = 2)
        for ((made, type) in listOf(dashed to SketchParts.INK, paper to SketchParts.PAPER, form to SketchParts.SHAPE)) {
            assertThrows("part $type", NewerDrawing::class.java) { SketchFile.read(SketchParts.mustKnow(made, type)) }
        }
        val old = SketchFile.write(Sketch(listOf(line)))
        assertPartial(old.copyOf().also { it[8] = 77 }, items = 1)
    }

    @Test
    fun aPictureOfAnUnknownKindIsSkippedWithEverythingThatUsesIt() {
        val photo = Photo(4, 0.0, 0.0, 40.0, 30.0, SketchImage(ByteArray(90), 40, 30))
        val whole = SketchFile.write(sketch.with(items = sketch.items + photo))
        assertEquals(4, SketchFile.read(whole).sketch.items.size)
        assertPartial(SketchParts.withoutImages(whole), items = 3)
    }

    @Test
    fun theStoredNumbersNeverChange() {
        assertEquals(listOf("Dots" to 0, "Plain" to 1, "Lines" to 2, "Squares" to 3), Paper.entries.map { it.name to it.number })
        assertEquals(listOf("Solid" to 0, "Dashed" to 1, "Dotted" to 2), Dash.entries.map { it.name to it.number })
        assertEquals(
            listOf("Polygon" to 0, "Oval" to 1, "Bubble" to 2, "Cloud" to 3, "Cylinder" to 4),
            Form.entries.map { it.name to it.number }
        )
    }

    @Test
    fun hostileLengthsAreRefused() {
        val places = SketchParts.lengthPlaces(bytes)
        assertTrue(places.size >= 7)
        for (at in places) {
            val right = ByteBuffer.wrap(bytes).getInt(at)
            for (wrong in listOf(-1, Int.MIN_VALUE, Int.MAX_VALUE, bytes.size, right + 100_000)) {
                val bad = bytes.copyOf().also { ByteBuffer.wrap(it).putInt(at, wrong) }
                assertThrows("$wrong at $at", DamagedDrawing::class.java) { SketchFile.read(bad) }
            }
            for (wrong in listOf(0, right - 1, right + 1, right + 6)) {
                val bad = bytes.copyOf().also { ByteBuffer.wrap(it).putInt(at, wrong) }
                val problem = runCatching { SketchFile.read(bad) }.exceptionOrNull()
                assertTrue("$wrong at $at: $problem", problem == null || problem is DamagedDrawing || problem is NewerDrawing)
            }
        }
        val random = java.util.Random(11)
        repeat(3_000) {
            val bad = bytes.copyOf()
            repeat(3) { bad[4 + random.nextInt(bad.size - 4)] = random.nextInt(256).toByte() }
            val problem = runCatching { SketchFile.read(bad) }.exceptionOrNull()
            assertTrue("$problem", problem == null || problem is DamagedDrawing || problem is NewerDrawing)
        }
    }

    @Test
    fun sharingAndKeepingPassTheOriginalOn() {
        val later = SketchParts.add(bytes, 40, canSkip = true, ByteArray(33) { it.toByte() })
        val received = open(shared(later))
        assertArrayEquals(later, received.original)
        val picture = store.add(received)
        assertArrayEquals(later, store.read(picture))
        assertArrayEquals(later, open(SketchShare.write(store.sketch(picture), null)).original)
        assertArrayEquals(later, open(SketchShare.write(store.sketch(picture), "river lamp stone"), "river lamp stone").original)
        val draft = SketchParts.add(
            SketchFile.write(sketch, isDraft = true, saved = Sketch(listOf(line))),
            40,
            canSkip = true,
            ByteArray(3)
        )
        assertThrows(NewerDrawing::class.java) { SketchShare.write(SketchFile.read(draft), null) }
    }

    @Test
    fun onlyDrawingsThatNeedItCarryTheNewMark() {
        fun mark(sketch: Sketch) = store.add(sketch).also { assertEquals(it, Picture.read(it.write())) }.write()[0]
        assertEquals('2', mark(Sketch(listOf(line, circle), paper = Paper.Squares)))
        assertEquals('4', mark(Sketch(listOf(line, fill))))
        assertEquals('4', mark(Sketch(listOf(line), board = Color.RED)))
        assertTrue(Picture.read(store.add(sketch).write())!!.isSketch)
    }
}
