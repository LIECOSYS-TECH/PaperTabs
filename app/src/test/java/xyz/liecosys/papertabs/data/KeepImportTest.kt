// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.board.FileImport
import xyz.liecosys.papertabs.ui.board.importMessage

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeepImportTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() = waitForVault(app)

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun picture() = ByteArrayOutputStream().also {
        Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private fun zip(vararg files: Pair<String, ByteArray>): Uri {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        val uri = Uri.parse("content://files/takeout.zip")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { bytes.toByteArray().inputStream() }
        return uri
    }

    private fun import(uri: Uri) = offMain { FileImport.from(app, app.repository).run(listOf(uri), null) { _, _ -> } }

    @Test
    fun keepNotesArriveWithFoldersBoxesPicturesAndDates() {
        val list = """{"color":"GREEN","isTrashed":false,"isPinned":true,"isArchived":false,"title":"Shopping",
            "listContent":[{"text":"Milk","isChecked":true},{"text":"Bread","isChecked":false}],
            "labels":[{"name":"Home"}],"userEditedTimestampUsec":1700000000000000,"createdTimestampUsec":1600000000000000}"""
        val photo = """{"color":"DEFAULT","isTrashed":false,"isPinned":false,"isArchived":true,"title":"","textContent":"Look",
            "attachments":[{"filePath":"a.jpeg","mimetype":"image/jpeg"},{"filePath":"lost.png","mimetype":"image/png"}],
            "userEditedTimestampUsec":1500000000000000}"""
        val binned = """{"isTrashed":true,"title":"Old","textContent":"gone"}"""
        val report = import(
            zip(
                "Takeout/Keep/a.jpg" to picture(),
                "Takeout/Keep/Shopping.json" to list.toByteArray(),
                "Takeout/Keep/Shopping.html" to "<p>".toByteArray(),
                "Takeout/Keep/photo.json" to photo.toByteArray(),
                "Takeout/Keep/old.json" to binned.toByteArray(),
                "Takeout/Keep/broken.json" to "{".toByteArray(),
                "Takeout/archive_info.json" to """{"about":"this file"}""".toByteArray()
            )
        )
        val notes = offMain { app.repository.getAllNotesOnce() }.associateBy { it.note.title }
        assertEquals(setOf("Shopping", ""), notes.keys)
        val folders = offMain { app.repository.getAllFoldersOnce() }.associate { it.id to it.name }
        val shopping = notes.getValue("Shopping")
        assertEquals("Home", folders[shopping.note.folderId])
        assertTrue(shopping.note.isPinned)
        assertEquals("#C8E6CE", shopping.note.colorHex)
        assertEquals(1_600_000_000_000L, shopping.note.createdAt)
        assertEquals(1_700_000_000_000L, shopping.note.updatedAt)
        assertEquals(listOf("Milk" to true, "Bread" to false), shopping.sortedLines().map { it.text to it.isChecked })
        val look = notes.getValue("")
        assertEquals("Archive", folders[look.note.folderId])
        assertFalse(look.note.isPinned)
        assertEquals(listOf(NoteLineEntity.TYPE_TEXT, NoteLineEntity.TYPE_PICTURE), look.sortedLines().map { it.lineType })
        assertEquals(2, report.noteIds.size)
        assertEquals(3, report.chosen)
        assertEquals(2, report.problems.size)
        assertEquals("Imported 2 of 3", importMessage(app.resources, report))
    }

    @Test
    fun anotherZipFileIsRefusedInPlainWords() {
        val report = import(zip("photos/one.txt" to "hello".toByteArray()))
        assertEquals(0, report.noteIds.size)
        assertEquals("No Google Keep notes in this .zip file", report.problems.single().reason)
        assertTrue(offMain { app.repository.getAllNotesOnce() }.isEmpty())
    }
}
