// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import android.net.Uri
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.VoiceInfo
import xyz.liecosys.papertabs.data.security.BackupCipher
import xyz.liecosys.papertabs.data.security.BackupLine
import xyz.liecosys.papertabs.data.security.BackupPayload
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.RestoreChoice
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.editor.NoteEditorViewModel
import xyz.liecosys.papertabs.ui.editor.deleteLine
import xyz.liecosys.papertabs.ui.editor.saveThen
import xyz.liecosys.papertabs.ui.editor.undo
import xyz.liecosys.papertabs.ui.pictures.AddPicture
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

private const val PASSPHRASE = "correct horse battery staple"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
class KeptThingsTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val repo get() = app.repository

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() = waitForVault(app)

    @After
    fun forget() {
        AppSettings.fullPictures.set(app, false)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun lines(id: Long) = offMain { repo.getNoteWithLines(id) }!!.sortedLines()

    private fun note(vararg lines: NoteLineEntity): Long = offMain {
        repo.createNewNote().also { id ->
            repo.saveNote(id, "Trip", "#CBE1F5", lines.mapIndexed { index, line -> line.copy(noteId = id, lineOrder = index) })
        }
    }

    private fun picture(written: String) = NoteLineEntity(noteId = 0, text = "", lineType = NoteLineEntity.TYPE_PICTURE, picture = written)

    private fun editor(id: Long) = stopAtEnd(NoteEditorViewModel(id, repo)).also { model ->
        waitUntil("loaded") { model.uiState.value.isLoaded }
    }

    @Test
    fun aNestedFolderIsMadeAgainInsideItsOwn() {
        val outer = offMain { repo.createFolder("Work") }
        val inner = offMain { repo.createFolder("Plans", outer) }
        val id = note(NoteLineEntity(noteId = 0, text = "a"))
        offMain {
            repo.setNoteFolder(id, inner)
            repo.moveToTrash(id)
            repo.deleteFolder(outer, NotesGo.ToTrash)
        }
        assertEquals("only its own name is shown", "Plans", offMain { repo.getNoteWithLines(id) }!!.goneFolder)
        val path = offMain { repo.restoreFromTrash(id) }!!
        offMain { repo.putBackInto(path, listOf(id)) }
        val folders = offMain { repo.getAllFoldersOnce() }
        val made = folders.single { it.name == "Plans" }
        assertEquals("Work", folders.single { it.id == made.parentId }.name)
        assertEquals(made.id, offMain { repo.getNoteRow(id) }!!.folderId)
    }

    @Test
    fun theTimeMarksOfAVoiceNoteFollowItsLinesIntoACopyAndABackup() {
        val voice = repo.pictures.add(ByteArray(64), 1, 1)
        val id = note(NoteLineEntity(noteId = 0, text = "said here"), picture(voice.write()))
        val said = lines(id)[0].uuid!!
        val marked = voice.copy(voice = VoiceInfo(9_000, moments = mapOf(said to 4_000L)))
        val rows = lines(id)
        offMain { repo.saveNote(id, "Trip", "#CBE1F5", rows.map { if (it.picture == null) it else it.copy(picture = marked.write()) }) }
        fun check(copy: Long) {
            val now = lines(copy)
            assertTrue(now[0].uuid != said)
            assertEquals(mapOf(now[0].uuid to 4_000L), Picture.read(now[1].picture!!)!!.voice!!.moments)
        }
        check(offMain { repo.duplicateNote(id) }!!.noteId)
        val before = offMain { repo.getAllNotesOnce() }.map { it.note.id }.toSet()
        val note = offMain { repo.getNoteWithLines(id) }!!
        val file = BackupPayload(
            notes = listOf(BackupCipher.decrypt(BackupCipher.encrypt(listOf(note), PASSPHRASE), PASSPHRASE).notes.single().let { dto ->
                dto.copy(lines = note.sortedLines().map { BackupLine(it.text, false, false, it.lineType, it.uuid, it.picture) })
            }),
            folders = emptyList()
        )
        offMain { repo.importBackupPayload(file, RestoreChoice(onlyMissing = false)) }
        offMain { repo.getAllNotesOnce() }.map { it.note.id }.filter { it !in before }.forEach(::check)
    }

    @Test
    fun aPictureThatUndoCanBringBackIsKeptUntilTheNoteIsClosed() {
        val shared = repo.pictures.add(ByteArray(64), 4, 4)
        val first = note(picture(shared.write()), NoteLineEntity(noteId = 0, text = "a"))
        val second = offMain { repo.duplicateNote(first) }!!.noteId
        val model = editor(first)
        model.deleteLine(model.uiState.value.lines.first { it.isPicture }.clientKey)
        offMain { model.saveThen { } }
        waitUntil("gone from the first") { lines(first).none { it.picture != null } }
        offMain { repo.permanentlyDelete(second) }
        assertTrue(repo.pictures.file(shared.blob).isFile)
        model.undo()
        assertTrue(model.uiState.value.lines.any { it.isPicture })
        assertTrue(repo.pictures.file(shared.blob).isFile)
    }

    @Test
    fun aNoteNeverGetsMoreLinesThanItCanHold() {
        val model = editor(note(NoteLineEntity(noteId = 0, text = "kept")))
        val before = model.uiState.value.lines
        model.updateTitle((0..TextLimits.LINES + 1).joinToString("\n") { "$it" })
        assertEquals(before, model.uiState.value.lines)
        assertTrue(model.wasRefused)
        assertEquals("Trip", model.uiState.value.title)
    }

    @Test
    fun aPhotoWaitingForItsSizeSurvivesANewScreen() {
        AppSettings.fullPictures.set(app, true)
        val file = File(app.cacheDir, "shot.jpg").apply { writeText("x") }
        var dropped: List<Uri>? = listOf(Uri.fromFile(file))
        var added: Pair<List<Uri>, Boolean>? = null
        val screen = StateRestorationTester(rule)
        screen.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    AddPicture(false, {}, dropped, { dropped = null }, {}, {}, {}) { uris, isFull, _ -> added = uris to isFull }
                }
            }
        }
        rule.waitForIdle()
        assertNull(dropped)
        screen.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithText(app.getString(xyz.liecosys.papertabs.R.string.add_full_quality)).performClick()
        rule.waitForIdle()
        assertEquals(listOf(Uri.fromFile(file)) to true, added)
        assertFalse(added!!.first.isEmpty())
    }
}
