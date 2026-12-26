package xyz.liecosys.papertabs.data.repository

import android.app.KeyguardManager
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadyNotesTest {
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
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
    }

    @After
    fun forget() {
        LockedNoteVault.wipe(app)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(name: String, count: Int): Long = offMain {
        repo.createNewNote().also { id ->
            repo.saveNote(id, name, "#CBE1F5", List(count) { NoteLineEntity(noteId = id, text = "$name line $it", lineOrder = it) })
        }
    }

    private fun board(): List<NoteWithLines> = offMain { repo.observeAllNotes().first { notes -> notes.none { it.isPreview } } }

    @Test
    fun oneChangedLineAmongSixThousandIsTheOnlyOneReadAgain() {
        val ids = List(60) { note("n$it", 100) }
        DecryptCache.clear()
        val before = board().associateBy { it.note.id }
        assertEquals(6_000, before.values.sumOf { it.lines.size })
        val line = offMain { dao.getLinesForNote(ids[7]) }[50]
        val changed = NoteCryptoVault.getInstance(app).encrypt("changed", "note:${ids[7]}:line")
        offMain { dao.updateLineTexts(listOf(line.copy(text = changed))) }
        val after = board().associateBy { it.note.id }
        ids.filter { it != ids[7] }.forEach { assertSame(before[it], after[it]) }
        val old = before.getValue(ids[7]).lines.associateBy { it.id }
        val readAgain = after.getValue(ids[7]).lines.filter { it.text !== old.getValue(it.id).text }
        assertEquals(listOf("changed"), readAgain.map { it.text })
    }

    @Test
    fun nothingStaysReadyAfterItIsCleared() {
        note("a", 3)
        board()
        assertEquals(1, DecryptCache.board.now().notes.size)
        val before = DecryptCache.board.now()
        LockedNoteVault.seal()
        assertTrue(DecryptCache.board.now().notes.isEmpty())
        DecryptCache.board.keep(before, before.notes.values.toList())
        assertTrue(DecryptCache.board.now().notes.isEmpty())
    }

    @Test
    fun whatWasReadAheadIsNotReadAgain() {
        LockedNoteVault.unseal(app)
        val id = note("a", 3)
        val secret = note("secret", 3)
        offMain { repo.setLocked(secret, true) }
        DecryptCache.clear()
        offMain { repo.readBoardAhead() }
        val ready = DecryptCache.board.now().notes
        assertTrue(ready.getValue(secret).shown.lines.all { it.text.isEmpty() })
        assertSame(ready.getValue(id).shown, board().single { it.note.id == id })
    }

    @Test
    fun theBoardNeverReadsTheLinesOfALockedNote() {
        LockedNoteVault.unseal(app)
        val id = note("secret", 3)
        offMain { repo.setLocked(id, true) }
        DecryptCache.clear()
        val shown = board().single()
        assertEquals("secret", shown.note.title)
        assertTrue(shown.isSealed)
        assertTrue(shown.lines.all { it.text.isEmpty() })
        assertFalse(offMain { repo.getNoteWithLines(id) }!!.isSealed)
    }

    @Test
    fun theCacheKeepsNoLongTextsAndNoStoredTextInItsKeys() {
        val key = DecryptCache.keyOf("note:1:line", "stored")
        assertFalse("stored" in key)
        assertEquals(key, DecryptCache.keyOf("note:1:line", "stored"))
        assertFalse(key == DecryptCache.keyOf("note:2:line", "stored"))
        DecryptCache.put(key, "x".repeat(DecryptCache.LONGEST_VALUE))
        assertNotNull(DecryptCache.get(key))
        val long = DecryptCache.keyOf("note:1:line", "long")
        DecryptCache.put(long, "x".repeat(DecryptCache.LONGEST_VALUE + 1))
        assertNull(DecryptCache.get(long))
    }
}
