package xyz.liecosys.papertabs.ui.board

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import kotlinx.coroutines.cancel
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
import xyz.liecosys.papertabs.data.security.BackupCryptoManager
import xyz.liecosys.papertabs.data.security.BackupSettingsDto
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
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
        FontStyleStore.init(app)
        board = MainBoardViewModel(app.repository)
    }

    @After
    fun forget() {
        board.viewModelScope.cancel()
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
        val file = BackupCryptoManager.encryptBackup(
            notes, PASS, listOf(FolderEntity(id = 1, name = "Work", createdAt = 0)), BackupSettingsDto(isListView = true)
        )
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(file) }
        var isClosed by mutableStateOf(false)
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    if (!isClosed) BackupRestoreDialog(board, onDismiss = { isClosed = true }, onOpenNote = {}, onOpenFolder = {}, startWith = uri)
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
}
