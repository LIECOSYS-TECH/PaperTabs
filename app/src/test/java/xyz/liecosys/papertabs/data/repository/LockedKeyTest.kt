package xyz.liecosys.papertabs.data.repository

import android.app.KeyguardManager
import android.content.Context
import android.database.sqlite.SQLiteFullException
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.security.BackupCipher
import xyz.liecosys.papertabs.data.security.LockedKeyException
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.UnsealResult
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.reminder.RepeatRule
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.RestoreChoice
import xyz.liecosys.papertabs.ui.board.folderHoldsLockedNote
import xyz.liecosys.papertabs.ui.editor.NoteEditorViewModel
import xyz.liecosys.papertabs.ui.editor.NoteLeft
import xyz.liecosys.papertabs.ui.editor.deleteNote
import xyz.liecosys.papertabs.ui.editor.discardEdits
import xyz.liecosys.papertabs.ui.editor.duplicateNote
import xyz.liecosys.papertabs.ui.editor.flushSave
import xyz.liecosys.papertabs.ui.editor.saveThen
import xyz.liecosys.papertabs.ui.editor.setDestruct
import xyz.liecosys.papertabs.ui.editor.setLocked
import xyz.liecosys.papertabs.ui.editor.setReminder
import xyz.liecosys.papertabs.ui.editor.togglePin
import xyz.liecosys.papertabs.ui.editor.unlockAndSave
import xyz.liecosys.papertabs.ui.editor.wouldLoseEdits

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LockedKeyTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val dao get() = app.database.noteDao()
    private val repo get() = app.repository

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

    private fun note(text: String, locked: Boolean = false): Long = offMain {
        repo.createNewNote().also {
            repo.saveNote(it, "Title", "#CBE1F5", listOf(NoteLineEntity(noteId = it, text = text)))
            if (locked) repo.setLocked(it, true)
        }
    }

    private fun stored(id: Long) = offMain { dao.getLinesForNote(id) }.single().text

    private fun open(id: Long, repository: NoteRepository = repo) =
        stopAtEnd(NoteEditorViewModel(id, repository)).also { editor -> waitUntil("loaded") { editor.uiState.value.isLoaded } }

    @Test
    fun withoutTheKeyNothingIsLocked() {
        val id = note("plain")
        assertThrows(LockedKeyException::class.java) { offMain { repo.setLocked(id, true) } }
        assertFalse(offMain { repo.isNoteLocked(id) })
        val editor = open(id)
        var worked: Boolean? = null
        editor.setLocked(true) { worked = it }
        waitUntil("result") { worked != null }
        assertEquals(false, worked)
        assertFalse(editor.uiState.value.isLocked)
    }

    @Test
    fun aLockedNoteIsNeverSavedWithoutItsKey() {
        LockedNoteVault.unseal(app)
        val id = note("secret", locked = true)
        val editor = open(id)
        val before = stored(id)
        assertFalse(editor.wouldLoseEdits())
        LockedNoteVault.seal()
        editor.updateLineText(editor.uiState.value.lines.single().clientKey, "secret two")
        assertTrue(editor.wouldLoseEdits())
        editor.flushSave()
        waitUntil("asks to unlock") { editor.uiState.value.saveNeedsUnlock }
        assertEquals("secret two", editor.uiState.value.lines.single().text)
        assertNull(editor.uiState.value.saveError)
        assertEquals(before, stored(id))

        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
        editor.unlockAndSave()
        waitUntil("saved") { !editor.uiState.value.saveNeedsUnlock }
        assertTrue(LockedNoteVault.isWrapped(stored(id)))
        assertEquals("secret two", offMain { repo.getNoteWithLines(id) }!!.lines.single().text)
        assertFalse(editor.wouldLoseEdits())
    }

    @Test
    fun discardedEditsAreNotSaved() {
        LockedNoteVault.unseal(app)
        val id = note("secret", locked = true)
        val editor = open(id)
        val before = stored(id)
        LockedNoteVault.seal()
        editor.updateLineText(editor.uiState.value.lines.single().clientKey, "typo")
        editor.discardEdits()
        LockedNoteVault.unseal(app)
        editor.flushSave()
        waitUntil("idle") { true }
        assertEquals(before, stored(id))
    }

    @Test
    fun aRestoreNeverWeakensLockedNotes() {
        val notes = listOf("open" to false, "secret" to true).mapIndexed { index, (text, locked) ->
            NoteWithLines(
                NoteEntity(id = index + 1L, title = text, colorHex = "#CBE1F5", isLocked = locked),
                listOf(NoteLineEntity(noteId = index + 1L, text = text))
            )
        }
        val pass = "abacus-dimple-frosty-kettle"
        val payload = BackupCipher.decrypt(
            BackupCipher.encrypt(notes, pass, listOf(FolderEntity(id = 1, name = "F", createdAt = 0))),
            pass
        )
        assertThrows(LockedKeyException::class.java) { offMain { repo.importBackupPayload(payload) } }
        assertEquals(0, offMain { repo.getAllNotesOnce() }.size)
        assertEquals(0, offMain { repo.getAllFoldersOnce() }.size)

        assertEquals(
            ImportResult(1, lockedLeftOut = 1, folders = 1),
            offMain { repo.importBackupPayload(payload, RestoreChoice(skipLocked = true)) }
        )
        assertEquals("open", offMain { repo.getAllNotesOnce() }.single().note.title)

        LockedNoteVault.unseal(app)
        assertEquals(ImportResult(1, alreadyHere = 1), offMain { repo.importBackupPayload(payload) })
        val locked = offMain { repo.getAllNotesOnce() }.single { it.note.isLocked }
        assertTrue(LockedNoteVault.isWrapped(stored(locked.note.id)))
    }

    @Test
    fun aLostKeyIsReplacedOnlyWhenNothingDependsOnIt() {
        LockedNoteVault.unseal(app)
        val id = note("secret", locked = true)
        LockedNoteVault.seal()
        FakeAndroidKeyStore.keys.remove("papertabs_locked_root")
        assertTrue(LockedNoteVault.unseal(app) is UnsealResult.KeyLost)
        offMain { repo.permanentlyDelete(id) }
        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
        assertTrue(LockedNoteVault.isWrapped(stored(note("new", locked = true))))
    }

    @Test
    fun aHiccupOfTheKeyStoreNeverReplacesTheKey() {
        LockedNoteVault.unseal(app)
        LockedNoteVault.seal()
        val key = FakeAndroidKeyStore.keys["papertabs_locked_root"]
        FakeAndroidKeyStore.failure = { IllegalStateException("busy") }
        assertTrue(LockedNoteVault.unseal(app) is UnsealResult.KeyLost)
        FakeAndroidKeyStore.failure = null
        assertEquals(key, FakeAndroidKeyStore.keys["papertabs_locked_root"])
        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
    }

    private class FailingDao(private val inner: NoteDao) : NoteDao by inner {
        override suspend fun setPinned(noteId: Long, isPinned: Boolean): Unit = throw SQLiteFullException()
        override suspend fun setReminder(
            noteId: Long,
            reminderAt: Long?,
            repeat: String?,
            localTime: String?,
            zone: String?,
            shownAt: Long?,
            snoozeUntil: Long?
        ): Unit = throw SQLiteFullException()

        override suspend fun setDestruct(noteId: Long, destructAt: Long?, notifyMinutes: Int?): Unit = throw SQLiteFullException()
        override suspend fun softDeleteNoteById(noteId: Long, deletedAt: Long): Unit = throw SQLiteFullException()
        override suspend fun makeRoomAfter(sortOrder: Int): Unit = throw SQLiteFullException()
    }

    @Test
    fun aFailedChangeGoesBackAndSaysSo() {
        val editor = open(note("text"), NoteRepository(app.database, FailingDao(dao), app))
        val results = mutableListOf<Boolean>()
        editor.togglePin { worked, _ -> results += worked }
        editor.setReminder(ReminderPlan.of(System.currentTimeMillis() + 60_000, RepeatRule.DAILY)) { results += it }
        editor.setDestruct(System.currentTimeMillis() + 60_000, 5) { results += it }
        editor.duplicateNote({ results += true }) { results += false }
        waitUntil("four results", runTimers = true) { results.size == 4 }
        assertEquals(List(4) { false }, results)
        val state = editor.uiState.value
        assertFalse(state.isPinned)
        assertNull(state.reminderAt)
        assertNull(state.reminderRepeat)
        assertNull(state.destructAt)
        editor.updateLineText(state.lines.single().clientKey, "still works")
        assertEquals("still works", editor.uiState.value.lines.single().text)
        val left = editor.deleteNote() as NoteLeft.Trashed
        waitUntil("delete tried") { left.written.isCompleted }
        assertFalse(offMain { left.written.await() })
    }

    private class SlowDao(private val inner: NoteDao, private val gate: CompletableDeferred<Unit>) : NoteDao by inner {
        override suspend fun getLinesForNote(noteId: Long): List<NoteLineEntity> {
            gate.await()
            return inner.getLinesForNote(noteId)
        }
    }

    @Test
    fun aChangeMadeJustBeforeLeavingIsKept() {
        val id = note("text")
        val gate = CompletableDeferred<Unit>()
        val slow = NoteRepository(app.database, SlowDao(dao, gate), app)
        val store = ViewModelStore()
        val editor = ViewModelProvider(store, NoteEditorViewModel.Factory(id, slow))[NoteEditorViewModel::class.java]
        waitUntil("loaded") { editor.uiState.value.isLoaded }
        editor.updateLineText(editor.uiState.value.lines.single().clientKey, "text two")
        editor.togglePin()
        val at = System.currentTimeMillis() + 3_600_000
        editor.setReminder(ReminderPlan.of(at, null))
        store.clear()
        gate.complete(Unit)
        waitUntil("stored") { offMain { dao.getNote(id) }!!.let { it.isPinned && it.reminderAt == at } }
        assertEquals("text two", offMain { repo.getNoteWithLines(id) }!!.lines.single().text)
    }

    @Test
    fun lockedNotesAreFoundInSubfolders() {
        fun folder(id: Long, parent: Long?) = FolderEntity(id = id, name = "$id", parentId = parent, createdAt = 0)
        val folders = listOf(folder(3, 2), folder(2, 1), folder(1, null), folder(4, null))
        val notes = listOf(NoteWithLines(NoteEntity(id = 1, title = "", isLocked = true, folderId = 3), emptyList()))
        assertTrue(folderHoldsLockedNote(1, folders, notes))
        assertFalse(folderHoldsLockedNote(4, folders, notes))
    }

    @Test
    fun sealingWhileWrappingNeverStoresALineNobodyCanOpen() {
        LockedNoteVault.unseal(app)
        val text = "secret ".repeat(300)
        val made = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val writers = List(3) {
            kotlin.concurrent.thread {
                repeat(400) { runCatching { LockedNoteVault.wrapChecked(text, "note:1:line") }.onSuccess(made::add) }
            }
        }
        while (writers.any { it.isAlive }) {
            LockedNoteVault.seal()
            LockedNoteVault.unseal(app)
        }
        LockedNoteVault.unseal(app)
        assertTrue(made.isNotEmpty())
        assertTrue(made.all { LockedNoteVault.unwrap(it, "note:1:line") == text })
    }

    @Test
    fun aFailedSaveIsToldAndNothingTypedIsLost() {
        val id = note("one")
        var isFull = true
        val inner = dao
        val editor = open(id, NoteRepository(app.database, object : NoteDao by inner {
            override suspend fun saveNoteWithLines(
                noteId: Long, encryptedTitle: String, colorHex: String, updatedAt: Long, lines: List<NoteLineEntity>,
                stored: List<NoteLineEntity>
            ): List<Long> = if (isFull) throw IllegalStateException("full") else inner.saveNoteWithLines(noteId,
                encryptedTitle, colorHex, updatedAt, lines, stored)
        }, app))
        editor.updateLineText(editor.uiState.value.lines.single().clientKey, "two")
        var worked: Boolean? = null
        editor.saveThen { worked = it }
        waitUntil("answered") { worked != null }
        assertEquals(false, worked)
        assertTrue(editor.uiState.value.saveError != null)
        assertEquals("two", editor.uiState.value.lines.single().text)
        isFull = false
        worked = null
        editor.saveThen { worked = it }
        waitUntil("answered") { worked != null }
        assertEquals(true, worked)
        assertEquals("two", offMain { repo.getNoteWithLines(id) }!!.lines.single().text)
    }
}
