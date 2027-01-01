package xyz.liecosys.papertabs.ui.trash

import android.app.KeyguardManager
import android.util.Base64
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.createNoteFromQuickCaptureLines
import xyz.liecosys.papertabs.data.repository.deleteFolder
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.repository.restoreFolder
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.pictures.VoiceInfo
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.board.readTrashed
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w360dp-h780dp-xhdpi")
class TrashTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val repo get() = app.repository
    private val dao get() = app.database.noteDao()
    private lateinit var model: MainBoardViewModel
    private var opened: Long? = null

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
        PaperSonarController.toasts.value.forEach { PaperSonarController.remove(it.uid) }
        LockedNoteVault.wipe(app)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(title: String, folder: Long? = null, vararg lines: String = arrayOf("text of $title")): Long = offMain {
        repo.createNewNote(folder).also { id ->
            repo.saveNote(
                id,
                title,
                "#CBE1F5",
                lines.mapIndexed { index, line -> NoteLineEntity(noteId = id, text = line, lineOrder = index) }
            )
        }
    }

    private fun show(count: Int) {
        model = stopAtEnd(MainBoardViewModel(repo))
        rule.setContent { PaperTabsTheme { PaperSheetProvider(pill = true) { TrashScreen(model, {}, { opened = it }) } } }
        rule.waitFor { model.uiState.value.trashedNotes.size == count }
        rule.waitForIdle()
    }

    private fun messages() = PaperSonarController.toasts.value.map { it.message }
    private fun folderNames() = offMain { repo.getAllFoldersOnce() }.map { it.name }
    private fun row(id: Long) = offMain { dao.getNote(id) }!!

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun aLinkInADeletedNoteOpensACardWithoutEditing() {
        val id = note("Old", null, "liecosys.com is the site")
        offMain { repo.moveToTrash(id) }
        show(1)
        rule.onNodeWithText("Old").performClick()
        rule.waitFor { model.reading.value != null }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        rule.onNodeWithText("liecosys.com is the site").performTouchInput { click(androidx.compose.ui.geometry.Offset(20f, height / 2f)) }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        rule.onNodeWithText("liecosys.com").assertIsDisplayed()
        rule.onNodeWithText("Open").assertIsDisplayed()
        rule.onNodeWithText("Edit").assertDoesNotExist()
    }

    @Test
    fun aNoteKnowsTheFolderItWasDeletedWith() {
        val work = offMain { repo.createFolder("Work") }
        val early = note("early", work)
        val plan = note("plan", work, "first line", "second line")
        offMain { repo.moveToTrash(early) }
        offMain { repo.deleteFolder(work, NotesGo.ToTrash) }
        assertFalse("Work" in row(plan).trashedFolderName.orEmpty())
        show(2)
        rule.onNodeWithText("plan").performClick()
        rule.waitFor { model.reading.value != null }
        rule.waitForIdle()
        rule.onNodeWithText("second line").assertExists()
        rule.onNodeWithText("Was in \u201CWork\u201D", substring = true).assertExists()
        rule.onNodeWithText("Restore").performClick()
        rule.waitFor { messages().any { it == "Restored without a folder. Its folder \u201CWork\u201D is gone." } }
        assertNull(model.reading.value)
        assertNull(row(plan).deletedAt)
        assertNull(row(plan).trashedFolderName)
        rule.runOnIdle { PaperSonarController.toasts.value.first { it.actionLabel == "Make it again" }.onAction!!() }
        rule.waitFor { folderNames() == listOf("Work") && row(plan).folderId != null }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Restore early").performClick()
        rule.waitFor { row(early).deletedAt == null }
        assertEquals(row(plan).folderId, row(early).folderId)
        rule.waitFor { "Note restored" in messages() }
        rule.runOnIdle { PaperSonarController.toasts.value.first { it.actionLabel == "Open" }.onAction!!() }
        assertEquals(early, opened)
    }

    @Test
    fun undoingTheDeletedFolderForgetsItsName() {
        val work = offMain { repo.createFolder("Work") }
        val early = note("early", work)
        offMain { repo.moveToTrash(early) }
        val deleted = offMain { repo.deleteFolder(work, NotesGo.ToUnfiled) }
        assertNotNull(row(early).trashedFolderName)
        offMain { repo.restoreFolder(deleted) }
        assertNull(row(early).trashedFolderName)
        assertEquals(work, row(early).folderId)
        assertNotNull(row(early).deletedAt)
    }

    @Test
    fun holdingSelectsSeveral() {
        val ids = List(4) { note("Note $it") }
        ids.forEach { offMain { repo.moveToTrash(it) } }
        show(4)
        rule.onNodeWithText("Note 0").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText("Note 1").performClick()
        rule.onNodeWithText("2 selected").assertExists()
        rule.onNodeWithText("Restore").performClick()
        rule.waitFor { "2 notes restored" in messages() }
        assertEquals(setOf(ids[0], ids[1]), offMain { dao.getAllNotesWithLinesOnce() }.map { it.note.id }.toSet())
        rule.waitForIdle()
        rule.onNodeWithText("Note 2").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText("All").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete for good").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete 2 notes for good?").assertExists()
        rule.onNodeWithText("Delete for good").performClick()
        rule.waitFor { "2 notes deleted for good" in messages() }
        assertNull(offMain { dao.getNote(ids[2]) })
        assertNotNull(offMain { dao.getNote(ids[0]) })
    }

    @Test
    fun searchComesWithTheEleventhNote() {
        val ids = List(11) { note("Note $it") }
        ids.forEach { offMain { repo.moveToTrash(it) } }
        show(11)
        rule.onNodeWithText("Search Trash").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("note 7")
        rule.waitForIdle()
        rule.onNodeWithText("Note 7").assertExists()
        rule.onNodeWithText("Note 8").assertDoesNotExist()
        rule.onNode(hasSetTextAction()).performTextInput("7")
        rule.waitForIdle()
        rule.onNodeWithText("Nothing in Trash for", substring = true).assertExists()
    }

    @Test
    fun aFewNotesNeedNoSearch() {
        val id = note("Only")
        offMain { repo.moveToTrash(id) }
        show(1)
        rule.onNodeWithText("Search Trash").assertDoesNotExist()
    }

    @Test
    fun aLockedNoteIsReadOnlyWithItsKeyAndGoesWhenTheAppIsLeft() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        LockedNoteVault.unseal(app)
        val id = note("Diary", null, "secret")
        offMain { repo.setLocked(id, true) }
        offMain { repo.moveToTrash(id) }
        show(1)
        rule.onNodeWithText("Private note").performClick()
        rule.waitForIdle()
        assertNull(model.reading.value)
        rule.runOnIdle { model.readTrashed(id) }
        rule.waitFor { model.reading.value != null }
        rule.waitForIdle()
        rule.onNodeWithText("secret").assertExists()
        rule.runOnIdle { AppLockSession.hide() }
        assertNull(model.reading.value)
        rule.runOnIdle { model.readTrashed(id) }
        rule.waitForIdle()
        Thread.sleep(300)
        rule.waitForIdle()
        assertNull(model.reading.value)
        assertTrue(messages().isEmpty())
    }

    @Test
    fun aDeletedNoteWithoutTextSaysWhatItHolds() {
        val picture = Picture("a".repeat(32), Base64.encodeToString(ByteArray(64), Base64.NO_WRAP), 1, 1, 9)
        val kinds = listOf(picture, picture.copy(blob = "b".repeat(32), isSketch = true), picture.copy(blob = "c".repeat(32), voice = VoiceInfo(1_000L, "012")))
        offMain {
            kinds.forEach { kind ->
                val line = QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = kind.write())
                repo.moveToTrash(repo.createNoteFromQuickCaptureLines("", listOf(line), "#CBE1F5"))
            }
            repo.moveToTrash(repo.createNoteFromQuickCaptureLines("", emptyList(), "#CBE1F5"))
        }
        show(4)
        listOf("Picture", "Drawing", "Voice note", "Empty note").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithContentDescription("Restore Drawing").assertExists()
    }
}
