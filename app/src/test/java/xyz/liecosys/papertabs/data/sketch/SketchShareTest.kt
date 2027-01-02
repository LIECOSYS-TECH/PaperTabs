// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.app.Application
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.security.WrongPassphraseException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchShareTest {
    private val png = ByteArrayOutputStream().also {
        Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()
    private val sketch = Sketch(
        listOf(
            Fill(1, 0xFFD93025.toInt(), listOf(doubleArrayOf(0.0, 0.0, 50.0, 0.0, 50.0, 50.0, 0.0, 50.0))),
            Ink(2, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0)),
            Words(3, 0.0, 60.0, "Secret plan", 12.0, BLACK_INK, 80.0, 16.0),
            Photo(4, 0.0, 90.0, 40.0, 30.0, SketchImage(png, 40, 30))
        ),
        listOf(Spot(1.0, 2.0, 3.0, 1)), Paper.Squares, 0xFFFBE9A0.toInt()
    )

    private fun open(file: ByteArray, passphrase: String? = null) =
        SketchShare.read(SketchShare.load(file.inputStream()), passphrase).sketch

    private fun assertSame(got: Sketch) {
        assertEquals(sketch.items.map { it.id to it::class }, got.items.map { it.id to it::class })
        assertEquals("Secret plan", (got.items[2] as Words).text)
        assertEquals(sketch.board, got.board)
        assertEquals(Paper.Squares, got.paper)
        assertEquals(1, got.spots.size)
    }

    private fun forged(sketch: Sketch): ByteArray {
        val head = SketchShare.write(this.sketch, null).copyOf(SketchShare.HEAD_BYTES)
        val body = SketchFile.write(sketch)
        return head + java.security.MessageDigest.getInstance("SHA-256").digest(head + body) + body
    }

    private inline fun <reified T : Throwable> refuses(what: String, work: () -> Unit) {
        val problem = runCatching(work).exceptionOrNull()
        assertTrue("$what: $problem", problem is T)
    }

    @Test
    fun anOpenFileComesBackAndEveryChangeIsNoticed() {
        val file = SketchShare.write(sketch, null)
        assertSame(open(file))
        for (at in file.indices step 37) {
            val bad = file.copyOf().also { it[at] = (it[at].toInt() xor 4).toByte() }
            assertTrue("byte $at", runCatching { open(bad) }.isFailure)
        }
        refuses<DamagedDrawing>("cut off") { open(file.copyOf(file.size - 5)) }
        refuses<DamagedDrawing>("something else") { open(ByteArray(500)) }
        refuses<NewerDrawing>("newer") { open(file.copyOf().also { it[5] = 2 }) }
    }

    @Test
    fun aLockedFileOpensOnlyWithItsPassphrase() {
        val file = SketchShare.write(sketch, "four random words here")
        assertFalse(String(file, Charsets.ISO_8859_1).contains("Secret plan"))
        assertSame(open(file, "four random words here"))
        refuses<WrongPassphraseException>("wrong") { open(file, "four random words hera") }
        refuses<WrongPassphraseException>("changed") {
            open(file.copyOf().also { it[it.size - 1] = (it.last().toInt() xor 1).toByte() }, "four random words here")
        }
        refuses<WrongPassphraseException>("changed salt") {
            open(file.copyOf().also { it[20] = (it[20].toInt() xor 1).toByte() }, "four random words here")
        }
        refuses<IllegalArgumentException>("too much memory") { open(file.copyOf().also { it[8] = 0x7F }, "four random words here") }
        assertFalse(file.contentEquals(SketchShare.write(sketch, "four random words here")))
    }

    @Test
    fun hostileDrawingsAreRefused() {
        fun refused(what: String, bad: Sketch) {
            refuses<DrawingTooBig>("$what, on the way out") { SketchShare.write(bad, null) }
            refuses<DamagedDrawing>(what) { open(forged(bad)) }
        }
        val ink = sketch.items[1]
        refused("empty", Sketch())
        refused("a picture that lies about its size", Sketch(listOf(Photo(1, 0.0, 0.0, 4.0, 3.0, SketchImage(png, 4, 3)))))
        refused("not a picture", Sketch(listOf(Photo(1, 0.0, 0.0, 4.0, 3.0, SketchImage(ByteArray(90), 40, 30)))))
        refused("the same number twice", Sketch(listOf(ink, ink)))
        refused("far away", Sketch(listOf(Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 1e12, 0.0)))))
        refused("wide", Sketch(listOf(Ink(1, BLACK_INK, 1e200, false, doubleArrayOf(0.0, 0.0, 1.0, 0.0)))))
        refused("too many points", Sketch(listOf(Ink(1, BLACK_INK, 3.0, false, DoubleArray(1_700_000)))))
        refused("a text without end", Sketch(listOf(Words(1, 0.0, 0.0, "a".repeat(5_000), 12.0, BLACK_INK, 80.0, 16.0))))
        refused("a see-through board", sketch.with(board = 0x00FFFFFF))
    }

    @Test
    fun aBoardThatIsJustFullCanStillBeSent() {
        val full = Sketch(
            listOf(
                Ink(1, BLACK_INK, 3.0, false, DoubleArray(SketchFile.MOST_POINTS * 2 - 2)),
                Ink(2, BLACK_INK, 3.0, false, DoubleArray(90_000))
            )
        )
        assertEquals(2, open(SketchShare.write(full, null)).items.size)
    }

    @Test
    fun drawingsWithoutTheNewThingsStayReadableForOlderVersions() {
        val old = SketchFile.write(Sketch(listOf(sketch.items[1])))
        assertEquals("PTB1", String(old.copyOf(4)))
        assertEquals("PTB3", String(SketchFile.write(sketch).copyOf(4)))
    }

    @Test
    fun exportedPhotosAreReadOnlyAsLargeAsNeeded() {
        assertEquals(1, SketchExport.sampleFor(1_200, 1_400.0))
        assertEquals(4, SketchExport.sampleFor(8_192, 300.0))
        assertEquals(2, SketchExport.sampleFor(8_192, 1_400.0))
        assertEquals(4, SketchExport.sampleFor(8_192, 10.0))
    }
}
