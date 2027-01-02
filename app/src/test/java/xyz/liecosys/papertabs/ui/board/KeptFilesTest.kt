// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.NewNote
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.importNotes
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeptFilesTest {
    class Files : ContentProvider() {
        lateinit var file: File
        var deleted = 0

        override fun onCreate() = true
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            if (method == "android:deleteDocument") {
                deleted++
                file.delete()
            }
            return Bundle()
        }
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val uri = Uri.parse("content://kept.files/document/backup")
    private lateinit var files: Files
    private lateinit var board: MainBoardViewModel

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        waitUntil("first check") { app.repository.reminders.lastCheck() != null }
        AppSettings.init(app)
        files = Robolectric.buildContentProvider(Files::class.java).create(ProviderInfo().apply { authority = "kept.files" }).get()
        board = stopAtEnd(MainBoardViewModel(app.repository))
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun saveThatBreaks(before: ByteArray) {
        val picture = app.repository.pictures.add(ByteArray(5_000) { 7 }, 10, 10)
        offMain {
            app.repository.importNotes(
                listOf(NewNote("Photo", listOf(QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = picture.write())))),
                null
            )
        }
        board.backup.prepare("correct horse battery staple", true)
        waitUntil("ready", timeoutMs = 60_000) { board.backup.stage.value is BackupStage.Ready }
        app.repository.pictures.file(picture.blob).delete()
        files.file = File(app.cacheDir, "chosen.ptabs").also { it.writeBytes(before) }
        board.backup.save(app, uri)
        waitUntil("failed", timeoutMs = 60_000) { board.backup.stage.value is BackupStage.Failed }
    }

    @Test
    fun aFailedSaveKeepsAFileThatWasAlreadyThere() {
        saveThatBreaks(ByteArray(900) { 3 })
        assertEquals(0, files.deleted)
        assertTrue(files.file.exists())
    }

    @Test
    fun aFailedSaveRemovesTheFileItCreated() {
        saveThatBreaks(ByteArray(0))
        assertEquals(1, files.deleted)
        assertFalse(files.file.exists())
    }
}
