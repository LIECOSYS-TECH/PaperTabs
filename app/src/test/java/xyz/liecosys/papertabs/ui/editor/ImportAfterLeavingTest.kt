// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.app.KeyguardManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.FakeVoiceMachine
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.security.AppLockSession

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImportAfterLeavingTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private lateinit var machine: FakeVoiceMachine

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun setUp() {
        waitForVault(app)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        AppLockSession.unlock()
        machine = FakeVoiceMachine.install()
    }

    @After
    fun forget() {
        LockedNoteVault.wipe(app)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note() = offMain {
        app.repository.createNewNote().also { id ->
            app.repository.saveNote(id, "Trip", "#CBE1F5", listOf(NoteLineEntity(noteId = id, text = "before", lineOrder = 0)))
        }
    }

    private fun png(width: Int): Uri = Uri.fromFile(File(app.cacheDir, "$width.png").also { file ->
        file.outputStream().use { Bitmap.createBitmap(width, 10, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    })

    private fun lines(id: Long) = offMain { app.repository.getNoteWithLines(id) }!!.sortedLines()

    private fun pictures(id: Long) = lines(id).mapNotNull { it.picture?.let(Picture::read) }

    private fun opened(id: Long, store: ViewModelStore) = NoteEditorViewModel(id, app.repository).also { model ->
        store.put("note", model)
        waitUntil("loaded") { model.uiState.value.isLoaded }
    }

    @Test
    fun aLongAudioFileArrivesInTheClosedNote() {
        val id = note()
        val store = ViewModelStore()
        val model = opened(id, store)
        machine.isFileHeld = true
        model.importAudio(app, listOf(Uri.parse("content://media/one"), Uri.parse("content://media/two")), null)
        store.clear()
        machine.isFileHeld = false
        waitUntil("both arrived", timeoutMs = 10_000, runTimers = true) { pictures(id).size == 2 }
        pictures(id).forEach { assertNotNull(it.voice) }
        assertEquals("before", lines(id).first().text)
    }

    @Test
    fun picturesArriveInTheClosedNoteInTheirOrder() {
        val id = note()
        val store = ViewModelStore()
        val model = opened(id, store)
        val uris = (1..3).map { png(10 * it) }
        model.importPictures(app, uris, false, null, null)
        store.clear()
        waitUntil("all arrived", timeoutMs = 10_000, runTimers = true) { pictures(id).size == 3 }
        assertEquals(listOf(10, 20, 30), pictures(id).map { it.width })
    }

    @Test
    fun aLockedNoteGetsItsPicturesAfterTheNextUnlock() {
        LockedNoteVault.unseal(app)
        val id = note()
        offMain { app.repository.setLocked(id, true) }
        LockedNoteVault.seal()
        val held = ViewModelStore()
        val model = NoteEditorViewModel(id, app.repository).also { held.put("note", it) }
        waitUntil("asks") { model.uiState.value.requiresUnlock }
        model.importPictures(app, listOf(png(10)), false, null, null)
        held.clear()
        waitUntil("kept", timeoutMs = 10_000, runTimers = true) { xyz.liecosys.papertabs.data.voice.VoiceInbox.isWaitingFor(app, id) }
        val kept = app.getSharedPreferences("papertabs_voice_waiting", 0).all.values.single().toString()
        assertEquals("nothing readable is kept", false, kept.contains("\"key\"") || kept.contains("width"))
        LockedNoteVault.unseal(app)
        xyz.liecosys.papertabs.data.voice.VoiceInbox.deliver(app)
        waitUntil("arrived", timeoutMs = 10_000, runTimers = true) { pictures(id).size == 1 }
    }

    private fun withPicture(id: Long): NoteEditorViewModel {
        val model = opened(id, ViewModelStore().also { stores += it })
        model.importPictures(app, listOf(png(10)), false, null, null)
        waitUntil("added", runTimers = true) { model.uiState.value.lines.any { it.isPicture } }
        offMain { app.repository.saves.awaitIdle() }
        return model
    }

    private val stores = ArrayList<ViewModelStore>()

    @Test
    fun undoBringsAPictureBackAfterTheNoteClosed() {
        val id = note()
        val model = withPicture(id)
        val removed = model.deleteLine(model.uiState.value.lines.first { it.isPicture }.clientKey)
        model.leave()
        stores.last().clear()
        offMain { app.repository.saves.awaitIdle() }
        assertEquals(0, pictures(id).size)
        assertEquals(true, model.putLinesBack(removed))
        waitUntil("back", runTimers = true) { pictures(id).size == 1 }
        assertEquals("before", lines(id).first().text)
    }

    @Test
    fun undoBringsBackTheDeletedLineAndLeavesNewerTypingAlone() {
        val model = withPicture(note())
        val removed = model.deleteLine(model.uiState.value.lines.first { it.isPicture }.clientKey)
        model.updateLineText(model.uiState.value.lines.first().clientKey, "typed later")
        assertEquals(true, model.putLinesBack(removed))
        assertEquals("typed later", model.uiState.value.lines.first().text)
        assertEquals(1, model.uiState.value.lines.count { it.isPicture })
    }

    @Test
    fun aNewNoteWhoseOnlyPictureWasDeletedGoesToTrashWithIt() {
        val id = offMain { app.repository.createNewNote() }
        val model = withPicture(id)
        model.deleteLine(model.uiState.value.lines.first { it.isPicture }.clientKey)
        val left = model.leave()
        assertEquals(true, left is NoteLeft.Trashed)
        offMain { app.repository.saves.awaitIdle() }
        assertEquals(1, pictures(id).size)
    }

    @Test
    fun picturesForALockedNoteSurviveThatTheAppStops() {
        LockedNoteVault.unseal(app)
        val id = note()
        offMain { app.repository.setLocked(id, true) }
        LockedNoteVault.seal()
        val model = NoteEditorViewModel(id, app.repository).also {
            ViewModelStore().apply { put("note", it) }.also { store -> stores += store }
        }
        waitUntil("asks") { model.uiState.value.requiresUnlock }
        model.importPictures(app, listOf(png(10)), false, null, null)
        waitUntil("kept", timeoutMs = 10_000, runTimers = true) { xyz.liecosys.papertabs.data.voice.VoiceInbox.isWaitingFor(app, id) }
        LockedNoteVault.unseal(app)
        model.reveal()
        waitUntil("arrived once", timeoutMs = 10_000, runTimers = true) {
            model.uiState.value.lines.count { it.isPicture } == 1 && !xyz.liecosys.papertabs.data.voice.VoiceInbox.isWaitingFor(app, id)
        }
        assertEquals(1, pictures(id).size)
    }

    @Test
    fun goingBackFromANewNoteWaitsForItsFile() {
        val id = offMain { app.repository.createNewNote() }
        val store = ViewModelStore()
        val model = opened(id, store)
        machine.isFileHeld = true
        model.importAudio(app, listOf(Uri.parse("content://media/one")), null)
        assertEquals(NoteLeft.Kept, model.leave())
        store.clear()
        machine.isFileHeld = false
        waitUntil("arrived", timeoutMs = 10_000, runTimers = true) { pictures(id).size == 1 }
    }

    @Test
    fun aNewNoteWhoseFileFailsGoesAway() {
        val id = offMain { app.repository.createNewNote() }
        val store = ViewModelStore()
        val model = opened(id, store)
        machine.isFileHeld = true
        model.importAudio(app, listOf(Uri.parse("content://media/broken")), null)
        model.leave()
        store.clear()
        machine.isFileHeld = false
        waitUntil("removed", timeoutMs = 10_000, runTimers = true) { offMain { app.repository.getNoteRow(id) } == null }
    }

    @Test
    fun aLongImportSaysSoUntilItIsDone() {
        val model = opened(note(), ViewModelStore().also { stores += it })
        fun loading() = PaperSonarController.toasts.value.any { it.tone == SonarTone.LOADING && !it.leaving && it.message == "Adding audio\u2026" }
        machine.isFileHeld = true
        model.importAudio(app, listOf(Uri.parse("content://media/one")), null)
        waitUntil("says so", runTimers = true) { loading() }
        machine.isFileHeld = false
        waitUntil("added", timeoutMs = 10_000, runTimers = true) { model.uiState.value.lines.any { it.isPicture } }
        waitUntil("gone", runTimers = true) { !loading() }
    }
}
