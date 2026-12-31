package xyz.liecosys.papertabs.ui.board

import android.database.sqlite.SQLiteFullException
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.repository.setNoteFolder
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.security.AppLockSession

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BoardChangesTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val screen = CoroutineScope(Dispatchers.Main.immediate)
    private lateinit var board: MainBoardViewModel

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun setUp() {
        waitForVault(app)
        AppLockSession.unlock()
    }

    @After
    fun forget() {
        screen.cancel()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(title: String): Long = offMain {
        app.repository.createNewNote().also { id ->
            app.repository.saveNote(id, title, "#CBE1F5", listOf(NoteLineEntity(noteId = id, text = "text")))
        }
    }

    private fun open(count: Int, dao: NoteDao = app.database.noteDao()) {
        board = stopAtEnd(MainBoardViewModel(NoteRepository(app.database, dao, app)))
        screen.launch { board.uiState.collect {} }
        waitUntil("board") { board.uiState.value.notes.size == count }
    }

    private fun shown(id: Long): NoteEntity? = board.uiState.value.notes.firstOrNull { it.note.id == id }?.note
    private fun stored(id: Long): NoteEntity = offMain { app.database.noteDao().getNote(id) }!!

    @Test
    fun theBoardDoesNotWaitForTheTrash() {
        note("a")
        val old = note("old")
        offMain { app.repository.moveToTrash(old) }
        val gate = CompletableDeferred<Unit>()
        val dao = app.database.noteDao()
        open(1, object : NoteDao by dao {
            override fun observeTrashedNotesWithLines() = dao.observeTrashedNotesWithLines().onStart { gate.await() }
        })
        assertTrue(board.uiState.value.isLoaded)
        assertFalse(board.uiState.value.isTrashLoaded)
        gate.complete(Unit)
        waitUntil("trash") { board.uiState.value.isTrashLoaded }
        assertEquals(listOf(old), board.uiState.value.trashedNotes.map { it.note.id })
    }

    @Test
    fun twoQuickChangesDoNotUndoEachOther() {
        val id = note("a")
        val gate = CompletableDeferred<Unit>()
        val dao = app.database.noteDao()
        open(1, object : NoteDao by dao {
            override suspend fun bulkUpdateColor(noteIds: List<Long>, colorHex: String) {
                gate.await()
                dao.bulkUpdateColor(noteIds, colorHex)
            }
        })
        val seen = mutableListOf<Pair<Boolean, String>>()
        board.bulkSetPinned(setOf(id), true)
        board.bulkUpdateColor(setOf(id), "#F5C6D6")
        waitUntil("both shown") { shown(id)?.isPinned == true && shown(id)?.colorHex == "#F5C6D6" }
        screen.launch { board.uiState.collect { shown(id)?.let { seen += it.isPinned to it.colorHex } } }
        waitUntil("pin stored") { stored(id).isPinned }
        assertFalse(stored(id).colorHex == "#F5C6D6")
        gate.complete(Unit)
        waitUntil("colour stored") { stored(id).colorHex == "#F5C6D6" }
        repeat(50) { waitUntil("settle", runTimers = true) { true }; Thread.sleep(2) }
        assertEquals(setOf(true to "#F5C6D6"), seen.toSet())
    }

    @Test
    fun undoPutsEveryNoteBackWhereItWas() {
        val work = offMain { app.repository.createFolder("Work") }
        val home = offMain { app.repository.createFolder("Home") }
        val a = note("a")
        val b = note("b")
        offMain { app.repository.setNoteFolder(a, work) }
        offMain { app.repository.setPinned(b, true) }
        open(2)
        waitUntil("folders") { shown(a)?.folderId == work && shown(b)?.isPinned == true }
        val undoMove = board.bulkSetNoteFolder(setOf(a, b), home)
        waitUntil("moved") { stored(a).folderId == home && stored(b).folderId == home }
        undoMove()
        waitUntil("moved back") { stored(a).folderId == work && stored(b).folderId == null }
        val undoPin = board.bulkSetPinned(setOf(a, b), true)
        undoPin()
        waitUntil("pins back") { !stored(a).isPinned && stored(b).isPinned }
        val undoTrash = board.bulkMoveToTrash(setOf(a, b))
        waitUntil("hidden") { board.uiState.value.notes.isEmpty() }
        undoTrash()
        waitUntil("back") { board.uiState.value.notes.size == 2 }
        val undoDelete = board.deleteFolder(work, NotesGo.ToTrash)
        waitUntil("folder gone") { board.uiState.value.folders.size == 1 && shown(a) == null }
        undoDelete()
        waitUntil("folder back") { board.uiState.value.folders.size == 2 && shown(a)?.folderId == work }
    }

    @Test
    fun aFailedChangeNamesTheNoteAndCanBeTriedAgain() {
        val id = note("Groceries")
        val dao = app.database.noteDao()
        var isFull = true
        open(1, object : NoteDao by dao {
            override suspend fun bulkSetPinned(noteIds: List<Long>, isPinned: Boolean) {
                if (isFull) throw SQLiteFullException()
                dao.bulkSetPinned(noteIds, isPinned)
            }
        })
        board.bulkSetPinned(setOf(id), true)
        waitUntil("message") { PaperSonarController.toasts.value.any { "Groceries" in it.message } }
        waitUntil("back") { shown(id)?.isPinned == false }
        isFull = false
        PaperSonarController.toasts.value.first { "Groceries" in it.message }.onAction!!()
        waitUntil("stored") { stored(id).isPinned }
    }

    @Test
    fun theDroppedOrderStaysUntilItIsStored() {
        val ids = List(4) { note("n$it") }.reversed()
        val gate = CompletableDeferred<Unit>()
        val dao = app.database.noteDao()
        open(4, object : NoteDao by dao {
            override suspend fun updateSortOrders(orders: List<Pair<Long, Int>>) {
                gate.await()
                dao.updateSortOrders(orders)
            }
        })
        fun order() = board.uiState.value.notes.map { it.note.id }
        assertEquals(ids, order())
        board.moveNoteInDrag(ids[3], ids[0])
        board.commitDragOrder()
        val first = listOf(ids[3], ids[0], ids[1], ids[2])
        waitUntil("first") { order() == first }
        board.moveNoteInDrag(ids[2], ids[3])
        val second = listOf(ids[2], ids[3], ids[0], ids[1])
        waitUntil("second") { order() == second }
        gate.complete(Unit)
        waitUntil("first stored") { offMain { dao.getAllNotesWithLinesOnce() }.map { it.note.id } == first }
        repeat(20) { waitUntil("settle", runTimers = true) { true } }
        assertEquals(second, order())
        board.commitDragOrder()
        waitUntil("second stored") { offMain { dao.getAllNotesWithLinesOnce() }.map { it.note.id } == second }
        assertTrue(order() == second)
    }
}
