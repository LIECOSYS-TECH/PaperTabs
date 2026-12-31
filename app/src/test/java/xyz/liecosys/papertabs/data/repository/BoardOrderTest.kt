package xyz.liecosys.papertabs.data.repository

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.security.BackupNote
import xyz.liecosys.papertabs.data.security.BackupPayload
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.editor.NoteEditorViewModel
import xyz.liecosys.papertabs.ui.editor.NoteLeft
import xyz.liecosys.papertabs.ui.editor.appendLineAtEnd
import xyz.liecosys.papertabs.ui.editor.beginLineDrag
import xyz.liecosys.papertabs.ui.editor.deleteNote
import xyz.liecosys.papertabs.ui.editor.endLineDrag
import xyz.liecosys.papertabs.ui.editor.flushSave
import xyz.liecosys.papertabs.ui.editor.leave
import xyz.liecosys.papertabs.ui.editor.moveLineDuringDrag

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BoardOrderTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val repo get() = app.repository
    private val dao get() = app.database.noteDao()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun setUp() = waitForVault(app)

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(title: String, vararg lines: String, folder: Long? = null): Long = offMain {
        repo.createNewNote(folder).also { id ->
            repo.saveNote(id, title, "#CBE1F5", lines.map { NoteLineEntity(noteId = id, text = it) })
        }
    }

    private fun titles() = offMain { repo.getAllNotesOnce() }.map { it.note.title }
    private fun open(id: Long, repository: NoteRepository = repo) = stopAtEnd(NoteEditorViewModel(id, repository)).also { editor ->
        waitUntil("loaded") { editor.uiState.value.isLoaded }
    }

    private fun storedTexts(id: Long) = offMain { dao.getNoteWithLines(id)?.let { repo.getNoteWithLines(id) } }
        ?.sortedLines()?.map { it.text }

    private fun finish(left: NoteLeft?) {
        val trashed = left as NoteLeft.Trashed
        waitUntil("trashed") { trashed.written.isCompleted }
        assertTrue(offMain { trashed.written.await() })
    }

    @Test
    fun newNotesComeFirstAndACopyComesAfterItsOriginal() {
        val a = note("a")
        note("b")
        note("c")
        assertEquals(listOf("c", "b", "a"), titles())
        val b = offMain { repo.getAllNotesOnce() }.first { it.note.title == "b" }.note.id
        offMain { repo.duplicateNote(b) }
        assertEquals(listOf("c", "b", "b (copy)", "a"), titles())
        offMain { repo.duplicateNote(a) }
        assertEquals(listOf("c", "b", "b (copy)", "a", "a (copy)"), titles())
    }

    @Test
    fun aRestoredBackupKeepsItsOrderOnTop() {
        note("two", "x")
        note("one", "x")
        val notes = offMain { repo.getAllNotesOnce() }
        val payload = BackupPayload(
            notes = notes.map { BackupNote(it.note.title, "#CBE1F5", false, createdAt = 1, updatedAt = 1, lines = emptyList()) }
        )
        note("newest", "x")
        offMain { repo.importBackupPayload(payload) }
        assertEquals(listOf("one", "two", "newest", "one", "two"), titles())
    }

    @Test
    fun aLineKeepsItsTextWhenTheOrderChangesDuringASave() {
        val id = note("title", "one")
        val gate = CompletableDeferred<Unit>()
        var waiting = false
        val slow = NoteRepository(app.database, object : NoteDao by dao {
            override suspend fun getNoteTitle(noteId: Long): String? {
                waiting = true
                gate.await()
                return dao.getNoteTitle(noteId)
            }
        }, app)
        val editor = open(id, slow)
        editor.appendLineAtEnd()
        editor.updateLineText(editor.uiState.value.lines[1].clientKey, "two")
        editor.appendLineAtEnd()
        editor.updateLineText(editor.uiState.value.lines[2].clientKey, "three")
        editor.flushSave()
        waitUntil("save waits") { waiting }
        editor.beginLineDrag()
        editor.moveLineDuringDrag(2, 0)
        editor.endLineDrag(cancelled = false)
        gate.complete(Unit)
        waitUntil("ids", runTimers = true) { editor.uiState.value.lines.all { it.dbId > 0 } }
        editor.updateLineText(editor.uiState.value.lines[0].clientKey, "three!")
        editor.flushSave()
        waitUntil("saved", runTimers = true) { storedTexts(id) == listOf("three!", "one", "two") }
        assertEquals(3, editor.uiState.value.lines.map { it.dbId }.toSet().size)
    }

    @Test
    fun deletingKeepsTheLastWords() {
        val id = note("title", "one")
        val editor = open(id)
        editor.updateLineText(editor.uiState.value.lines[0].clientKey, "one and more")
        finish(editor.deleteNote())
        offMain { repo.restoreFromTrash(id) }
        assertEquals(listOf("one and more"), storedTexts(id))
    }

    @Test
    fun anEmptiedNoteGoesToTrashWithTheTextItHad() {
        val id = note("title", "one", "two")
        val editor = open(id)
        editor.updateTitle("")
        editor.uiState.value.lines.forEach { editor.updateLineText(it.clientKey, "") }
        editor.flushSave()
        waitUntil("stored empty", runTimers = true) { storedTexts(id) == listOf("", "") }
        finish(editor.leave())
        val row = offMain { repo.getNoteWithLines(id) }!!
        assertTrue(row.note.deletedAt != null)
        assertEquals("title", row.note.title)
        assertEquals(listOf("one", "two"), storedTexts(id))
    }

    @Test
    fun aNoteThatWasNeverWrittenLeavesNothingBehind() {
        listOf<(NoteEditorViewModel) -> NoteLeft?>({ it.leave() }, { it.deleteNote() }).forEach { leave ->
            val id = offMain { repo.createNewNote() }
            assertEquals(NoteLeft.Removed, leave(open(id)))
            waitUntil("gone") { offMain { dao.getNote(id) } == null }
        }
    }

    @Test
    fun aCleanStartRemovesOldBlankNotesAndMissingFolders() {
        val blank = offMain { repo.createNewNote() }
        val fresh = offMain { repo.createNewNote() }
        val written = note("title", "text")
        val withReminder = offMain { repo.createNewNote() }
        offMain {
            listOf(blank, written, withReminder).forEach { id -> dao.insertNote(dao.getNote(id)!!.copy(createdAt = 1, updatedAt = 1)) }
            dao.setReminderMoment(withReminder, 5)
            dao.setNoteFolder(written, 99)
        }
        offMain { repo.tidyUp() }
        assertNull(offMain { dao.getNote(blank) })
        assertEquals(setOf(fresh, written, withReminder), offMain { dao.getAllNoteIdsOnce() }.toSet())
        assertNull(offMain { dao.getNote(written) }!!.folderId)
    }

    @Test
    fun aMissingFolderIsNeverUsed() {
        val id = note("a", folder = 77)
        assertNull(offMain { dao.getNote(id) }!!.folderId)
        val folder = offMain { repo.createFolder("Work") }
        offMain { repo.setNoteFolder(id, folder) }
        assertEquals("The folder is gone.", runCatching { offMain { repo.setNoteFolder(id, 77) } }.exceptionOrNull()?.message)
        assertEquals(folder, offMain { dao.getNote(id) }!!.folderId)
    }

    @Test
    fun aDeletedFolderComesBackWithItsNotes() {
        val work = offMain { repo.createFolder("Work") }
        val bills = offMain { repo.createFolder("Bills", work) }
        val inWork = note("a", folder = work)
        val inBills = note("b", folder = bills)
        NotesGo.entries.forEach { go ->
            val deleted = offMain { repo.deleteFolder(work, go) }
            assertEquals(0, offMain { repo.getAllFoldersOnce() }.size)
            assertEquals(if (go == NotesGo.ToTrash) 0 else 2, titles().size)
            offMain { repo.restoreFolder(deleted) }
            assertEquals(setOf("Work", "Bills"), offMain { repo.getAllFoldersOnce() }.map { it.name }.toSet())
            assertEquals(work, offMain { dao.getNote(inWork) }!!.folderId)
            assertEquals(bills, offMain { dao.getNote(inBills) }!!.folderId)
            assertEquals(2, titles().size)
        }
    }
}
