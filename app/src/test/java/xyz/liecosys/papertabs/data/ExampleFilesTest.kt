// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import android.app.Application
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.security.BackupCipher
import xyz.liecosys.papertabs.data.security.BackupJson
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Form
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.Side
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.SketchShare
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.data.sketch.Words
import xyz.liecosys.papertabs.data.voice.VoiceFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExampleFilesTest {
    private val sums = mapOf(
        "backup-v5.ptabs" to "575f44581e9dbbda3de7416f11d70559b45df97bc9017465c3ed9d0b03ab384a",
        "backup-v6.ptabs" to "1df228547e6263358b3c4bea64f32ef840e4a99e9ccadeb412b83333969d88fb",
        "backup-v7.ptabs" to "11ccccb98b558e8c752107f5662e37aa03824d06b89f0f25eecf7dcca711805c",
        "backup-v8.ptabs" to "3e64ccaca19fef3e515fda01db5aeae6be6360f6eef852623174a374712b4a3e",
        "drawing-1.ptb" to "3e248ed78e5e47b96a52b6e2abed4e227edde569cd8752ba27af71652c9f26a0",
        "drawing-2.ptb" to "48c54859524829e355126a4284c8d27d0a0480eb74031d9e472dbb1e6007d3e1",
        "drawing-3-more.ptb" to "196cafbc27af04ec80d163d3f74f0da7d77b6cc1c999473538d6e08e09915e03",
        "drawing-3.ptb" to "3c1e492da3cf72a696194d0fe88a1ec21ea49efdb75a7c111ea216b1a91abc3a",
        "drawing-locked.ptdraw" to "fe15016a50e05225500966e742ca9d08c262c9055452a972ef470d8a3d4abca5",
        "drawing-open.ptdraw" to "314e0d030d45b39d5148f7ff9c6f0c5fb0b21f98835562ad665ca61d1ff60f45"
    )
    private val folder = File(checkNotNull(javaClass.getResource("/formats")).toURI())
    private val store = PictureStore(ApplicationProvider.getApplicationContext())

    private fun file(name: String) = File(folder, name).readBytes()

    private fun assertWhole(stored: StoredSketch, isNew: Boolean) {
        assertFalse(stored.isPartial || stored.isDraft)
        val sketch: Sketch = stored.sketch
        assertEquals((1L..if (isNew) 11L else 10L).toList(), sketch.items.map { it.id })
        assertEquals(Form.entries.toList(), sketch.items.filterIsInstance<Shape>().map { it.form })
        assertEquals(listOf(Dash.Dashed, Dash.Dotted), listOf((sketch.items[0] as Ink).dash, (sketch.items[2] as Shape).dash))
        assertEquals(1, sketch.items[0].rubs.size)
        assertEquals("Made-up plan", (sketch.items[8] as Words).text)
        assertEquals(1, sketch.spots.single().number)
        assertEquals(isNew, sketch.items.last() is Fill)
        assertEquals(if (isNew) 0xFFFBE9A0.toInt() else 0, sketch.board)
    }

    private fun assertOpens(version: Int) {
        val bytes = file("backup-v$version.ptabs")
        val from = bytes.inputStream()
        val backup = BackupCipher.decrypt(checkNotNull(BackupCipher.readHead(from)), "correct horse battery staple")
        backup.pictures.forEach { store.put(it.blob, from, it.size, it.sha256) }
        assertEquals(version, backup.version)
        val note = backup.notes.single()
        assertEquals("Example" to "Made-up text", note.title to note.lines.first().text)
        val pictures = note.lines.mapNotNull { it.picture }.map { checkNotNull(Picture.read(it)) }
        assertEquals(minOf(version - 4, 3), pictures.size)
        assertEquals(0x89.toByte(), checkNotNull(store.read(pictures[0]))[0])
        if (version > 5) assertWhole(store.sketch(pictures[1]), isNew = version > 7)
        if (version > 6) {
            val voice = pictures[2]
            assertEquals(2_300L, voice.voice?.durationMs)
            val sound = VoiceFile(store, voice.blob, Base64.decode(voice.key, Base64.NO_WRAP))
            assertEquals(100, sound.chunks().sumOf { sound.read(it).size })
        }
    }

    @Test
    fun noExampleWasEverReplacedOrForgotten() {
        val now = folder.listFiles().orEmpty().associate {
            it.name to PictureStore.hex(MessageDigest.getInstance("SHA-256").digest(it.readBytes()))
        }
        assertEquals(sums, now.toSortedMap())
        (5..BackupJson.CURRENT_VERSION).forEach { assertTrue("backup $it", "backup-v$it.ptabs" in now) }
        val newest = SketchFile.write(Sketch(board = 0xFF000000.toInt()))[3] - '0'.code
        (1..newest).forEach { assertTrue("drawing $it", "drawing-$it.ptb" in now) }
    }

    @Test
    fun everyBackupSinceVersionFiveOpens() = (5..BackupJson.CURRENT_VERSION).forEach(::assertOpens)

    @Test
    fun everyDrawingOpens() {
        assertWhole(SketchFile.read(file("drawing-1.ptb")), isNew = false)
        assertWhole(SketchFile.read(file("drawing-2.ptb")), isNew = true)
        assertWhole(SketchFile.read(file("drawing-3.ptb")), isNew = true)
        assertEquals(Paper.Squares, SketchFile.read(file("drawing-1.ptb")).sketch.paper)
    }

    @Test
    fun lockedGroupedTurnedAndNamedThingsOpen() {
        val bytes = file("drawing-3-more.ptb")
        val stored = SketchFile.read(bytes)
        assertFalse(stored.isPartial)
        val (line, shape, words) = stored.sketch.items.map { it.extra }
        assertTrue(line.isLocked)
        assertEquals(listOf(7L, 7L), listOf(shape.group, words.group))
        assertEquals(
            listOf(0.5, 200, true, true, true, Side.End, "comic"),
            listOf(words.angle, words.strength, words.isBold, words.isWrapped, words.isMirrored, words.side, words.font)
        )
        assertEquals(listOf("", "Kitchen"), stored.sketch.spots.map { it.name })
        assertArrayEquals(bytes, SketchFile.write(stored.sketch))
    }

    @Test
    fun everySharedDrawingOpens() {
        assertWhole(SketchShare.read(SketchShare.load(file("drawing-open.ptdraw").inputStream()), null), isNew = true)
        assertWhole(SketchShare.read(SketchShare.load(file("drawing-locked.ptdraw").inputStream()), "river lamp stone"), isNew = true)
    }

    @Test
    fun drawingsForOlderVersionsAreStillWrittenByteForByte() {
        val first = file("drawing-1.ptb")
        assertArrayEquals(first, SketchFile.write(SketchFile.read(first).sketch))
        val third = file("drawing-3.ptb")
        assertArrayEquals(third, SketchFile.write(SketchFile.read(third).sketch))
    }
}
