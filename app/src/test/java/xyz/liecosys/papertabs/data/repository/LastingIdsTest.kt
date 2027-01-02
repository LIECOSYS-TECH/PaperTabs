// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.knownUuid
import xyz.liecosys.papertabs.data.security.BackupCipher
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.RestoreChoice
import xyz.liecosys.papertabs.ui.editor.NoteEditorViewModel
import xyz.liecosys.papertabs.ui.editor.deleteLine
import xyz.liecosys.papertabs.ui.editor.undo

private const val PASSPHRASE = "correct horse battery staple"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LastingIdsTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val repo get() = app.repository
    private val dao get() = app.database.noteDao()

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

    private fun stored(id: Long) = offMain { dao.getLinesForNote(id) }
    private fun ids(id: Long) = stored(id).map { it.uuid }
    private fun read(id: Long) = offMain { repo.getNoteWithLines(id) }!!.sortedLines()
    private fun save(id: Long, lines: List<NoteLineEntity>) = offMain { repo.saveNote(id, "Title", "#CBE1F5", lines) }
    private fun noteOf(vararg texts: String): Long {
        val id = offMain { repo.createNewNote() }
        save(id, texts.map { NoteLineEntity(noteId = id, text = it) })
        return id
    }

    private fun allDifferent(ids: List<String?>) {
        assertTrue("$ids", ids.all { it != null && knownUuid(it) == it })
        assertEquals("$ids", ids.size, ids.toSet().size)
    }

    @Test
    fun savingAgainKeepsEveryIdWhateverComesIn() {
        val id = noteOf("a", "b", "c")
        val before = ids(id)
        allDifferent(before)
        save(id, read(id).map { it.copy(text = it.text + "!", uuid = null) })
        assertEquals(before, ids(id))
        save(id, read(id).map { it.copy(text = it.text + "?", uuid = "00000000-0000-4000-8000-000000000000") })
        assertEquals(before, ids(id))
        save(id, read(id).reversed())
        assertEquals(before.reversed(), ids(id))
    }

    @Test
    fun anIdUsedTwiceInOneNoteIsReplaced() {
        val id = noteOf("a")
        val first = read(id).single()
        save(id, listOf(first, first.copy(id = 0L, text = "b"), first.copy(text = "c")))
        val after = ids(id)
        assertEquals(first.uuid, after[0])
        allDifferent(after)
    }

    @Test
    fun aVeryLongLineKeepsItsIdOnlyInTheFirstPart() {
        val id = noteOf("a")
        val line = read(id).single()
        save(id, listOf(line.copy(text = "x".repeat(LongText.MAX_LINE_CHARS * 2 + 10))))
        val after = ids(id)
        assertEquals(3, after.size)
        assertEquals(line.uuid, after[0])
        allDifferent(after)
    }

    @Test
    fun aCopyHasOnlyNewIds() {
        val id = noteOf("a", "b")
        val copy = offMain { repo.duplicateNote(id) }!!.noteId
        allDifferent(ids(id) + ids(copy))
        assertNotEquals(offMain { dao.getNote(id) }!!.uuid, offMain { dao.getNote(copy) }!!.uuid)
    }

    @Test
    fun missingIdsAreFilledOnceAndThenStay() {
        val id = noteOf("a", "b")
        val folder = offMain { repo.createFolder("Home") }
        assertNotNull(offMain { dao.getFolderById(folder) }!!.uuid)
        offMain {
            app.database.openHelper.writableDatabase.run {
                execSQL("UPDATE note_lines SET uuid = NULL")
                execSQL("UPDATE folders SET uuid = NULL")
            }
        }
        assertTrue(ids(id).all { it == null })
        offMain { repo.fillNewFields() }
        val filled = ids(id)
        allDifferent(filled + offMain { dao.getFolderById(folder) }!!.uuid)
        offMain { repo.fillNewFields() }
        assertEquals(filled, ids(id))
    }

    @Test
    fun undoBringsADeletedLineBackWithItsId() {
        val id = noteOf("a", "b", "c")
        val before = ids(id)
        val editor = stopAtEnd(NoteEditorViewModel(id, repo))
        waitUntil("loaded") { editor.uiState.value.isLoaded }
        editor.deleteLine(editor.uiState.value.lines[1].clientKey)
        waitUntil("deleted", runTimers = true) { stored(id).size == 2 }
        editor.undo()
        waitUntil("back", runTimers = true) { stored(id).size == 3 }
        assertEquals(before, ids(id))
    }

    @Test
    fun aLineWrittenInTheEditorKeepsItsIdThroughDeleteAndUndo() {
        val id = noteOf("a")
        val editor = stopAtEnd(NoteEditorViewModel(id, repo))
        waitUntil("loaded") { editor.uiState.value.isLoaded }
        val key = editor.uiState.value.lines.single().clientKey
        editor.breakListLine(key, "a\nb", 2)
        waitUntil("two", runTimers = true) { stored(id).size == 2 }
        val before = ids(id)
        allDifferent(before)
        waitUntil("known", runTimers = true) { editor.uiState.value.lines.all { it.uuid != null } }
        editor.deleteLine(editor.uiState.value.lines[1].clientKey)
        waitUntil("one", runTimers = true) { stored(id).size == 1 }
        editor.undo()
        waitUntil("two again", runTimers = true) { stored(id).size == 2 }
        assertEquals(before, ids(id))
    }

    private fun backup() = BackupCipher.decrypt(
        offMain { BackupCipher.encrypt(repo.getAllNotesOnce(), PASSPHRASE, repo.getAllFoldersOnce(), null) }, PASSPHRASE
    )

    @Test
    fun aRestoreOnAnEmptyPhoneKeepsAllIds() {
        val folder = offMain { repo.createFolder("Home") }
        val id = noteOf("a", "b")
        offMain { repo.setNoteFolder(id, folder) }
        val lines = ids(id)
        val note = offMain { dao.getNote(id) }!!.uuid
        val home = offMain { dao.getFolderById(folder) }!!.uuid
        val file = backup()
        offMain { dao.permanentlyDeleteById(id); dao.deleteFoldersByIds(listOf(folder)) }
        offMain { repo.importBackupPayload(file, RestoreChoice(onlyMissing = false)) }
        val back = offMain { repo.getAllNotesOnce() }.single()
        assertEquals(note, back.note.uuid)
        assertEquals(lines, back.sortedLines().map { it.uuid })
        assertEquals(home, offMain { dao.getAllFoldersOnce() }.single().uuid)
    }

    @Test
    fun restoringBesideTheOriginalsNeverRepeatsAnId() {
        offMain { repo.createFolder("Home") }
        val id = noteOf("a", "b")
        val before = ids(id)
        val file = backup()
        offMain { repo.importBackupPayload(file, RestoreChoice(onlyMissing = false)) }
        val notes = offMain { repo.getAllNotesOnce() }
        assertEquals(2, notes.size)
        assertEquals(before, ids(id))
        allDifferent(notes.map { it.note.uuid })
        allDifferent(notes.flatMap { note -> note.lines.map { it.uuid } })
        allDifferent(offMain { dao.getAllFoldersOnce() }.map { it.uuid })
    }

    @Test
    fun onlyWhatIsMissingKnowsAnEditedNoteAndARenamedFolder() {
        val folder = offMain { repo.createFolder("Home") }
        val id = noteOf("a", "b")
        val file = backup()
        save(id, read(id).map { it.copy(text = it.text + " edited") })
        offMain { repo.renameFolder(folder, "House") }
        assertEquals(0, offMain { repo.countMissing(file) })
        val result = offMain { repo.importBackupPayload(file, RestoreChoice(onlyMissing = true)) }
        assertEquals(0 to 0, result.imported to result.folders)
        val old = file.copy(notes = file.notes.map { note -> note.copy(uuid = null, lines = note.lines.map { it.copy(uuid = null) }) })
        assertEquals(1, offMain { repo.countMissing(old) })
    }

    @Test
    fun theWritingConnectionErasesWhatIsDeleted() {
        val mode = offMain {
            app.database.withTransaction {
                app.database.openHelper.writableDatabase.query("PRAGMA secure_delete").use { it.moveToFirst(); it.getInt(0) }
            }
        }
        assertEquals(1, mode)
    }

    @Test
    fun aDeletedNoteLeavesNothingInTheLog() {
        val id = noteOf("a")
        val log = java.io.File(app.getDatabasePath(app.database.openHelper.databaseName!!).path + "-wal")
        assertTrue(log.length() > 0L)
        offMain { repo.permanentlyDelete(id) }
        assertNull(offMain { dao.getNote(id) })
        assertEquals(0L, log.length())
    }
}
