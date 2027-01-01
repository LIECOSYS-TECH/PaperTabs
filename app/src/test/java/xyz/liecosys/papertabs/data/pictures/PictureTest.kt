package xyz.liecosys.papertabs.data.pictures

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.duplicateNote
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.permanentlyDelete
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.UnsealResult
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.exportedOf
import xyz.liecosys.papertabs.ui.editor.NoteEditorViewModel
import xyz.liecosys.papertabs.ui.editor.NoteLeft
import xyz.liecosys.papertabs.ui.editor.addPictures
import xyz.liecosys.papertabs.ui.editor.deleteLine
import xyz.liecosys.papertabs.ui.editor.leave
import xyz.liecosys.papertabs.ui.editor.undo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PictureTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val dao get() = app.database.noteDao()
    private val repo get() = app.repository
    private val bytes = ByteArray(5_000) { (it % 251).toByte() }

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun setUp() {
        waitForVault(app)
        shadowOf(app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).setIsDeviceSecure(true)
    }

    @After
    fun forget() {
        LockedNoteVault.wipe(app)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun picture() = repo.pictures.add(bytes, 100, 80)

    private fun noteWith(picture: Picture, locked: Boolean = false): Long = offMain {
        repo.createNewNote().also {
            repo.saveNote(
                it, "Title", "#CBE1F5",
                listOf(NoteLineEntity(noteId = it, lineType = NoteLineEntity.TYPE_PICTURE, picture = picture.write()))
            )
            if (locked) repo.setLocked(it, true)
        }
    }

    private fun stored(id: Long) = offMain { dao.getLinesForNote(id) }.single().text

    private fun shown(id: Long) = offMain { repo.getNoteWithLines(id) }!!.lines.single()

    private fun open(id: Long) = stopAtEnd(NoteEditorViewModel(id, repo))
        .also { editor -> waitUntil("loaded") { editor.uiState.value.isLoaded } }

    @Test
    fun aPictureIsKeptEncryptedAndComesBack() {
        val picture = picture()
        val id = noteWith(picture)
        assertTrue(stored(id).startsWith("PTPIC:${picture.blob}:PTV3:"))
        assertFalse(stored(id).contains(picture.key))
        assertEquals(picture.write(), shown(id).picture)
        assertEquals("", shown(id).text)
        val file = repo.pictures.file(picture.blob).readBytes()
        assertFalse(String(file, Charsets.ISO_8859_1).contains(String(bytes.copyOf(64), Charsets.ISO_8859_1)))
        assertArrayEquals(bytes, repo.pictures.read(picture))
    }

    @Test
    fun aDamagedFileIsRefused() {
        val picture = picture()
        val file = repo.pictures.file(picture.blob)
        file.writeBytes(file.readBytes().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() })
        assertNull(repo.pictures.read(picture))
    }

    @Test
    fun aLockedNoteLocksItsPictureTwice() {
        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
        val picture = picture()
        val id = noteWith(picture, locked = true)
        assertTrue(stored(id).startsWith("PTPIC:${picture.blob}:PTL1:"))
        assertEquals(picture.write(), shown(id).picture)
        LockedNoteVault.seal()
        assertNull(shown(id).picture)
        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
        offMain { repo.setLocked(id, false) }
        assertTrue(stored(id).startsWith("PTPIC:${picture.blob}:PTV3:"))
    }

    @Test
    fun deletingForeverRemovesTheFileButNotOneACopyStillUses() {
        val picture = picture()
        val id = noteWith(picture)
        val copy = offMain { repo.duplicateNote(id) }!!.noteId
        offMain { repo.permanentlyDelete(id) }
        assertTrue(repo.pictures.file(picture.blob).exists())
        assertArrayEquals(bytes, repo.pictures.read(Picture.read(shown(copy).picture!!)!!))
        offMain { repo.permanentlyDelete(copy) }
        assertFalse(repo.pictures.file(picture.blob).exists())
    }

    @Test
    fun aNoteWithOnlyAPictureIsNotThrownAway() {
        val id = noteWith(picture())
        val editor = open(id)
        assertEquals(NoteLeft.Kept, editor.leave())
        assertTrue(offMain { repo.saves.awaitIdle(5_000) })
        assertNotNull(shown(id).picture)
    }

    @Test
    fun addingKeepsALineToWriteInAndDeletingCanBeUndone() {
        val id = offMain { repo.createNewNote() }
        val editor = open(id)
        val picture = picture()
        editor.addPictures(listOf(picture.write()), null)
        val lines = editor.uiState.value.lines
        assertEquals(listOf(true, false), lines.map { it.isPicture })
        assertFalse(editor.backspaceAtLineStart(lines[1].clientKey, isSettled = true) && editor.uiState.value.lines.none { it.isPicture })
        val key = editor.uiState.value.lines.first { it.isPicture }.clientKey
        editor.deleteLine(key)
        assertTrue(editor.uiState.value.lines.none { it.isPicture })
        editor.undo()
        assertEquals(picture.write(), editor.uiState.value.lines.first { it.isPicture }.picture)
    }

    @Test
    fun whatIsWrittenAboutAPictureReadsBack() {
        val whole = picture().copy(strokes = listOf(Stroke(-65536, 0.01f, true, listOf(0.1f, 0.2f, 0.3f, 0.4f))), left = 0.25f, turns = 3)
        assertEquals(whole, Picture.read(whole.write()))
        var turning = whole.copy(top = 0.1f, right = 0.9f, bottom = 0.8f)
        repeat(4) {
            val (x, y) = turning.originalPoint(0.3f, 0.7f)
            val (u, v) = turning.shownPoint(x, y)
            assertEquals(0.3f, u, 0.001f)
            assertEquals(0.7f, v, 0.001f)
            turning = turning.turned()
        }
        assertEquals(0.25f, turning.left, 0.001f)
    }

    @Test
    fun takingAPictureInShrinksItAndDropsWhatTheCameraWrote() {
        val jpeg = ByteArrayOutputStream().also {
            Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
        }.toByteArray()
        val secret = "Exif\u0000\u0000SECRET-PLACE".toByteArray()
        val tagged = jpeg.copyOf(2) + byteArrayOf(
            0xFF.toByte(),
            0xE1.toByte(),
            0,
            (secret.size + 2).toByte()
        ) + secret + jpeg.copyOfRange(2, jpeg.size) +
            "TRAILING-SECRET".toByteArray()
        listOf(false to 2560, true to 4000).forEach { (isFull, width) ->
            val ready = PictureImport.ready(ImageDecoder.createSource(ByteBuffer.wrap(tagged)), isFull)
            assertEquals(width, ready.width)
            assertEquals(width, BitmapFactory.decodeByteArray(ready.bytes, 0, ready.bytes.size).width)
            val written = String(ready.bytes, Charsets.ISO_8859_1)
            assertFalse(written.contains("SECRET"))
        }
    }

    @Test
    fun aPngStaysAPngWithItsClearParts() {
        val png = ByteArrayOutputStream().also {
            Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val ready = PictureImport.ready(ImageDecoder.createSource(ByteBuffer.wrap(png)), false)
        assertEquals('P'.code.toByte(), ready.bytes[1])
        assertEquals(0, BitmapFactory.decodeByteArray(ready.bytes, 0, ready.bytes.size).getPixel(3, 3))
        val exported = exportedOf(repo.pictures, repo.pictures.add(ready.bytes, ready.width, ready.height))!!
        assertEquals("png", exported.extension)
        assertArrayEquals(ready.bytes, java.io.ByteArrayOutputStream().also(exported.writeTo).toByteArray())
    }

    @Test
    fun theEraserClearsOnlyTheInkUnderIt() {
        val pen = Stroke(0xFFFF0000.toInt(), 0.2f, false, listOf(0f, 0.5f, 1f, 0.5f), weights = listOf(1f, 1f))
        val rubber = Stroke(0, 0.1f, false, listOf(0.5f, 0.42f), isEraser = true)
        val canvas = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        canvas.eraseColor(0xFF0000FF.toInt())
        PictureBitmaps.draw(Canvas(canvas), listOf(pen, rubber), 100f, 100f)
        assertEquals(0xFF0000FF.toInt(), canvas.getPixel(50, 42))
        assertEquals(0xFFFF0000.toInt(), canvas.getPixel(50, 55))
        assertEquals(0xFFFF0000.toInt(), canvas.getPixel(20, 42))
        val picture = Picture(
            "a".repeat(32),
            Base64.encodeToString(ByteArray(64), Base64.NO_WRAP),
            100,
            100,
            1,
            strokes = listOf(pen, rubber)
        )
        assertEquals(picture, Picture.read(picture.write()))
    }

    @Test
    fun aSmallCropLooksLikeTheSamePartOfTheWholePicture() {
        val whole = android.graphics.Bitmap.createBitmap(1_200, 800, android.graphics.Bitmap.Config.ARGB_8888)
        for (x in 0 until 1_200) for (y in 0 until 800) whole.setPixel(x, y, android.graphics.Color.rgb(x * 255 / 1_200, y * 255 / 800, 90))
        val bytes = java.io.ByteArrayOutputStream().also {
            whole.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val line = Stroke(0xFFFFFFFF.toInt(), 0.02f, false, listOf(0.1f, 0.5f, 0.9f, 0.5f))
        for (turns in 0..3) {
            val full = Picture("0".repeat(32), "", 1_200, 800, 1, turns = turns, strokes = listOf(line))
            val cut = full.copy(left = 0.4f, top = 0.4f, right = 0.6f, bottom = 0.6f)
            val expected = PictureBitmaps.render(bytes, full, 4_000)!!
            val seen = PictureBitmaps.render(bytes, cut, 4_000)!!
            assertEquals(expected.width / 5, seen.width)
            assertEquals(expected.height / 5, seen.height)
            for ((u, v) in listOf(0.1f to 0.1f, 0.9f to 0.2f, 0.3f to 0.8f, 0.5f to 0.5f)) {
                val a = seen.getPixel((u * seen.width).toInt(), (v * seen.height).toInt())
                val b = expected.getPixel(
                    (expected.width * 0.4f + u * seen.width).toInt(),
                    (expected.height * 0.4f + v * seen.height).toInt()
                )
                for (shift in listOf(0, 8, 16)) assertTrue(
                    "turns $turns at $u $v",
                    kotlin.math.abs((a shr shift and 255) - (b shr shift and 255)) < 6
                )
            }
        }
    }
}
