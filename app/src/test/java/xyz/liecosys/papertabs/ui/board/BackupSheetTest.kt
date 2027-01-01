package xyz.liecosys.papertabs.ui.board

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.security.BackupCipher
import xyz.liecosys.papertabs.data.security.BackupSettings
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

private const val PASS = "correct horse battery staple"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackupSheetTest {
    @get:Rule
    val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val uri = Uri.parse("content://files/backup.ptabs")
    private lateinit var board: MainBoardViewModel

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        AppSettings.init(app)
        board = stopAtEnd(MainBoardViewModel(app.repository))
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    @Test
    fun theSheetShowsWhatIsInTheBackupBeforeItRestores() {
        val notes = List(3) { index ->
            NoteWithLines(
                NoteEntity(id = index + 1L, title = "Note $index", colorHex = "#CBE1F5"),
                listOf(NoteLineEntity(noteId = index + 1L, text = "text"))
            )
        }
        val file = BackupCipher.encrypt(
            notes, PASS, listOf(FolderEntity(id = 1, name = "Work", createdAt = 0)), BackupSettings(isListView = true)
        )
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(file) }
        var isClosed by mutableStateOf(false)
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    if (!isClosed) {
                        BackupRestoreDialog(board, onDismiss = { isClosed = true }, onOpenNote = {}, onOpenFolder = {}, startWith = uri)
                    }
                }
            }
        }
        rule.onNode(hasSetTextAction()).performTextInput(PASS)
        rule.onNodeWithText("Next").performClick()
        waitUntil("the file is open", runTimers = true, timeoutMs = 60_000) { board.backup.stage.value is BackupStage.Opened }
        rule.waitForIdle()
        rule.onNodeWithText("3 notes \u00B7 1 folder", substring = true).assertIsDisplayed()
        assertEquals(0, offMain { app.repository.getActiveNoteCountOnce() })
        rule.onNodeWithText("Restore").performClick()
        waitUntil("the sheet closes", runTimers = true, timeoutMs = 60_000) {
            rule.waitForIdle()
            isClosed
        }
        assertEquals(3, offMain { app.repository.getActiveNoteCountOnce() })
        assertTrue(offMain { app.repository.getAllFoldersOnce() }.any { it.name == "Work" })
    }

    @Test
    fun aLockKeepsTheFileAndHidesThePassphrase() {
        val file = BackupCipher.encrypt(
            listOf(NoteWithLines(NoteEntity(id = 1, title = "N", colorHex = "#CBE1F5"), listOf(NoteLineEntity(noteId = 1, text = "t")))),
            PASS
        )
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(file) }
        var closed = 0
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    BackupRestoreDialog(board, onDismiss = { closed++ }, onOpenNote = {}, onOpenFolder = {}, startWith = uri)
                }
            }
        }
        rule.onNode(hasSetTextAction()).performTextInput(PASS)
        rule.runOnIdle { xyz.liecosys.papertabs.ui.components.PaperSheetRegistry.closeForLock() }
        rule.waitForIdle()
        assertEquals(0, closed)
        rule.onNode(hasSetTextAction()).assertIsDisplayed()
        rule.onNodeWithText("Next").performClick()
        waitUntil("the file is open", runTimers = true, timeoutMs = 60_000) { board.backup.stage.value is BackupStage.Opened }
    }

    @Test
    fun theSheetStaysAndSaysWhereTheBackupIs() {
        offMain { app.repository.createNewNote().also { app.repository.saveNote(it, "One", "#CBE1F5", listOf(NoteLineEntity(noteId = it, text = "a"))) } }
        var isClosed by mutableStateOf(false)
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    if (!isClosed) BackupRestoreDialog(board, onDismiss = { isClosed = true }, onOpenNote = {}, onOpenFolder = {}, startWith = uri)
                }
            }
        }
        val out = java.io.ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(uri, out)
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(out.toByteArray()) }
        rule.runOnIdle { board.backup.prepare(PASS) }
        waitUntil("ready", runTimers = true, timeoutMs = 60_000) { board.backup.stage.value is BackupStage.Ready }
        rule.runOnIdle { board.backup.save(app, uri) }
        waitUntil("saved", runTimers = true, timeoutMs = 60_000) { board.backup.stage.value is BackupStage.Saved }
        rule.waitForIdle()
        assertEquals(false, isClosed)
        rule.onNodeWithText("Backup saved and checked").assertIsDisplayed()
        rule.onNodeWithText("Copy it somewhere else.", substring = true).assertIsDisplayed()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Done").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals(true, isClosed)
    }
}
