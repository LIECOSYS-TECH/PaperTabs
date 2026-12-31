package xyz.liecosys.papertabs.ui.editor

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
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
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.NoteGoneException
import xyz.liecosys.papertabs.data.repository.cleanupExpiredDestructNotes
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.repository.observeAllNotes
import xyz.liecosys.papertabs.data.repository.permanentlyDelete
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenNoteTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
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

    private fun note(vararg texts: String): Long = offMain {
        app.repository.createNewNote().also { id ->
            app.repository.saveNote(
                id, "List", "#CBE1F5",
                texts.map { NoteLineEntity(noteId = id, text = it, isChecklist = true, lineType = NoteLineEntity.TYPE_CHECKBOX) }
            )
        }
    }

    private fun open(id: Long): NoteEditorViewModel {
        val editor = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("loaded") { editor.uiState.value.isLoaded }
        return editor
    }

    private fun stored(id: Long) = offMain { app.repository.getNoteWithLines(id) }!!.sortedLines()

    @Test
    fun ticksFromTheWidgetSurviveTyping() {
        val id = note("milk", "bread", "eggs")
        val editor = open(id)
        val lines = stored(id)
        offMain {
            app.repository.setWidgetLineChecked(id, lines[0].id, true)
            app.repository.setWidgetLineChecked(id, lines[1].id, true)
        }
        editor.updateLineText(editor.uiState.value.lines[2].clientKey, "eggs!")
        waitUntil("saved", runTimers = true) { stored(id)[2].text == "eggs!" }
        assertEquals(listOf(true, true, false), stored(id).map { it.isChecked })
        waitUntil("shown") { editor.uiState.value.lines.map { it.isChecked } == listOf(true, true, false) }
        editor.undo()
        waitUntil("undone", runTimers = true) { stored(id)[2].text == "eggs" }
        assertEquals(listOf(true, true, false), stored(id).map { it.isChecked })
    }

    @Test
    fun aNoteThatIsDueClosesAndIsGone() {
        val id = note("secret")
        val editor = open(id)
        editor.updateLineText(editor.uiState.value.lines[0].clientKey, "secret two")
        editor.setDestruct(System.currentTimeMillis() + 1_500, 0)
        waitUntil("closed", runTimers = true) { editor.uiState.value.closed == NoteClosed.SelfDestructed }
        assertTrue(editor.uiState.value.lines.isEmpty())
        assertEquals("", editor.uiState.value.title)
        assertFalse(editor.uiState.value.canUndo)
        editor.undo()
        editor.updateTitle("typed too late")
        assertEquals("", editor.uiState.value.title)
        waitUntil("deleted") { offMain { dao.getNote(id) } == null }
    }

    @Test
    fun aNoteTrashedElsewhereClosesTheEditor() {
        val id = note("a")
        val editor = open(id)
        offMain { app.repository.moveToTrash(id) }
        waitUntil("closed", runTimers = true) { editor.uiState.value.closed == NoteClosed.InTrash }
        assertTrue(editor.uiState.value.lines.isEmpty())
        assertEquals("a", stored(id).single().text)
    }

    @Test
    fun anExpiredNoteIsHiddenEverywhereBeforeItsAlarm() {
        val kept = note("kept")
        val id = note("due")
        offMain { dao.setDestruct(id, System.currentTimeMillis() + 3_600_000, null) }
        assertEquals(2, offMain { app.repository.observeAllNotes().first() }.size)
        offMain { dao.setDestruct(id, System.currentTimeMillis() - 1, null) }
        assertNull(offMain { app.repository.getNoteWithLines(id) })
        assertEquals(listOf(kept), offMain { app.repository.observeAllNotes().first() }.map { it.note.id })
        assertEquals(listOf(kept), offMain { app.repository.getAllNotesOnce() }.map { it.note.id })
        assertEquals(kept, offMain { dao.getMostRecentNoteWithLines() }?.note?.id)
        assertTrue(open(id).uiState.value.notFoundError)
        offMain { app.repository.cleanupExpiredDestructNotes() }
        assertNull(offMain { dao.getNote(id) })
    }

    @Test
    fun theBoardDropsAnExpiredNoteWithoutAnyChange() {
        val id = note("due")
        offMain { dao.setDestruct(id, System.currentTimeMillis() + 1_200, null) }
        offMain { app.repository.observeAllNotes().first { notes -> notes.none { it.note.id == id } } }
    }

    @Test
    fun savingANoteThatIsGoneFails() {
        val id = note("a")
        offMain { app.repository.permanentlyDelete(id) }
        assertThrows(NoteGoneException::class.java) {
            offMain { app.repository.saveNote(id, "T", "#CBE1F5", listOf(NoteLineEntity(noteId = id, text = "b"))) }
        }
    }
}
