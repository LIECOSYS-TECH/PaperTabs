package xyz.liecosys.papertabs.data.repository

import android.app.KeyguardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SaveNoteTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val dao get() = app.database.noteDao()
    private val color = "#CBE1F5"

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun waitForStart() = waitForVault(app)

    @After
    fun forget() {
        LockedNoteVault.seal()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun stored(id: Long) = offMain { dao.getLinesForNote(id) }.sortedBy { it.lineOrder }
    private fun read(id: Long) = offMain { app.repository.getNoteWithLines(id) }!!.sortedLines()
    private fun save(id: Long, lines: List<NoteLineEntity>, title: String = "Title") =
        offMain { app.repository.saveNote(id, title, color, lines) }

    private fun noteOf(count: Int): Long {
        val id = offMain { app.repository.createNewNote() }
        save(id, List(count) { NoteLineEntity(noteId = id, text = "line $it") })
        return id
    }

    @Test
    fun oneChangedLineIsOneEncryption() {
        val id = noteOf(200)
        val before = stored(id)
        val title = offMain { dao.getNoteTitle(id) }
        save(id, read(id).mapIndexed { i, line -> if (i == 120) line.copy(text = "changed") else line })
        val after = stored(id)
        assertEquals(listOf(120), before.indices.filter { before[it].text != after[it].text })
        assertEquals(before.map { it.id }, after.map { it.id })
        assertEquals(title, offMain { dao.getNoteTitle(id) })
        assertEquals("changed", read(id)[120].text)
    }

    @Test
    fun movedLineGetsItsOrderAndKeepsItsText() {
        val id = noteOf(20)
        val before = stored(id).associate { it.id to it.text }
        val moved = read(id).toMutableList().apply { add(0, removeAt(19)) }
        save(id, moved)
        val after = stored(id)
        assertEquals(moved.map { it.id }, after.map { it.id })
        assertEquals((0 until 20).toList(), after.map { it.lineOrder })
        assertEquals(before, after.associate { it.id to it.text })
        assertEquals("line 19", read(id).first().text)
    }

    @Test
    fun lockedNoteStaysWrappedWhenSaved() {
        shadowOf(app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).setIsDeviceSecure(true)
        LockedNoteVault.unseal(app)
        val id = noteOf(5)
        offMain { app.repository.setLocked(id, true) }
        val before = stored(id)
        save(id, read(id).mapIndexed { i, line -> if (i == 2) line.copy(text = "new secret") else line })
        val after = stored(id)
        assertTrue(after.all { LockedNoteVault.isWrapped(it.text) })
        assertEquals(1, before.indices.count { before[it].text != after[it].text })
        assertEquals("new secret", read(id)[2].text)
    }

    @Test
    fun hugeLineIsSplitOnTheWayIn() {
        val id = noteOf(1)
        val text = "some words ".repeat(25_000)
        save(id, listOf(NoteLineEntity(noteId = id, text = text), NoteLineEntity(noteId = id, text = "after")))
        val lines = read(id)
        assertEquals(4, lines.size)
        assertEquals(text, lines.dropLast(1).joinToString("") { it.text })
        assertEquals("after", lines.last().text)
    }

    private fun plantHugeLine(locked: Boolean): Pair<Long, String> {
        val id = noteOf(3)
        val text = "abcdefghi ".repeat(if (locked) 150_000 else 190_000)
        val line = stored(id)[1]
        var cipher = NoteCryptoVault.getInstance(app).encrypt(text, "note:$id:line")
        if (locked) {
            LockedNoteVault.unseal(app)
            offMain { app.repository.setLocked(id, true) }
            cipher = LockedNoteVault.wrap(cipher, "note:$id:line")!!
        }
        assertTrue(cipher.length > 2_500_000)
        offMain { dao.updateLineTexts(listOf(line.copy(text = cipher))) }
        return id to text
    }

    private fun forgetCheck() = app.getSharedPreferences("papertabs_prefs", 0).edit().clear().commit()

    private fun assertRepaired(id: Long, text: String) {
        val lines = read(id)
        assertTrue(lines.all { it.text.length <= LongText.MAX_LINE_CHARS })
        assertEquals("line 0", lines.first().text)
        assertEquals("line 2", lines.last().text)
        assertEquals(text, lines.subList(1, lines.size - 1).joinToString("") { it.text })
        assertEquals(lines.indices.toList(), lines.map { it.lineOrder })
    }

    @Test
    fun hugeStoredLineIsRepairedAtStart() {
        val (id, text) = plantHugeLine(locked = false)
        forgetCheck()
        offMain { app.repository.makeReadable() }
        assertRepaired(id, text)
    }

    @Test
    fun hugeLockedLineIsReadableAtStartAndRepairedAfterTheUnlock() {
        shadowOf(app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).setIsDeviceSecure(true)
        val (id, text) = plantHugeLine(locked = true)
        LockedNoteVault.seal()
        forgetCheck()
        offMain { app.repository.makeReadable() }
        assertTrue(offMain { app.repository.getAllNotesOnce() }.single { it.note.id == id }.isSealed)
        LockedNoteVault.unseal(app)
        offMain { app.repository.migrateLockedNotes() }
        assertRepaired(id, text)
        assertTrue(stored(id).all { LockedNoteVault.isWrapped(it.text) })
    }

    @Test
    fun firstBoardShowsAPreviewAndThenEverything() {
        val id = noteOf(400)
        val seen = offMain { NoteRepository(app.database, dao, app).observeAllNotes().take(2).toList() }
            .map { board -> board.single { it.note.id == id }.sortedLines().map { it.text } }
        assertEquals(List(400) { if (it < 8) "line $it" else "…" }, seen[0])
        assertEquals(List(400) { "line $it" }, seen[1])
    }

    @Test
    fun oldNotesGetAnIdentifierOnce() {
        val id = noteOf(1)
        offMain { app.database.openHelper.writableDatabase.execSQL("UPDATE notes SET uuid = NULL") }
        offMain { app.repository.fillNewFields() }
        val first = offMain { dao.getNoteWithLines(id) }!!.note.uuid
        assertNotNull(first)
        offMain { app.repository.fillNewFields() }
        assertEquals(first, offMain { dao.getNoteWithLines(id) }!!.note.uuid)
    }

    private fun seen(lines: List<NoteLineEntity>) = lines.map { NoteRepository.SeenLine(it.id, it.text, it.isChecked, it.picture) }

    @Test
    fun aSaveKeepsWhatTheEditorNeverSaw() {
        val id = noteOf(3)
        val known = read(id)
        offMain {
            app.repository.saveNote(id, "Title", color, known.take(1) + NoteLineEntity(noteId = id, text = "from outside") + known.drop(1))
        }
        var saw = 0
        val ids = offMain {
            app.repository.saveNote(
                id,
                "Title",
                color,
                listOf(known[0], known[2].copy(text = "typed")),
                seen = seen(known),
                onUnseen = { saw++ }
            )
        }
        assertEquals(listOf("line 0", "from outside", "typed"), read(id).map { it.text })
        assertEquals(listOf(known[0].id, known[2].id), ids)
        assertEquals(1, saw)
    }

    @Test
    fun aSaveKeepsATickFromTheWidget() {
        val id = offMain { app.repository.createNewNote() }
        save(id, List(2) { NoteLineEntity(noteId = id, text = "item $it", isChecklist = true, lineType = NoteLineEntity.TYPE_CHECKBOX) })
        val known = read(id)
        offMain { app.repository.setWidgetLineChecked(id, known[0].id, true) }
        offMain { app.repository.saveNote(id, "Title", color, listOf(known[0], known[1].copy(isChecked = true)), seen = seen(known)) }
        assertEquals(listOf(true, true), read(id).map { it.isChecked })
    }
}
