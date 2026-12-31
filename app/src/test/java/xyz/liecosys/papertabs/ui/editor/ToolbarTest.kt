package xyz.liecosys.papertabs.ui.editor

import android.content.ClipboardManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi-keysexposed-qwerty")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ToolbarTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private lateinit var viewModel: NoteEditorViewModel

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun unlock() {
        waitForVault(app)
        AppLockSession.unlock()
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun open(lines: Int, onBack: () -> Unit = {}) {
        val id = offMain {
            app.repository.createNewNote().also { id ->
                app.repository.saveNote(
                    id,
                    "Title",
                    "#CBE1F5",
                    List(lines) {
                        NoteLineEntity(
                            noteId = id,
                            text = "line $it",
                            lineOrder = it,
                            isChecklist = true,
                            lineType = NoteLineEntity.TYPE_CHECKBOX
                        )
                    }
                )
            }
        }
        viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("loaded") { viewModel.uiState.value.isLoaded }
        rule.setContent {
            PaperTabsTheme { PaperSheetProvider { NoteEditorScreen(viewModel, onBack, {}, {}, {}) } }
        }
        rule.waitForIdle()
    }

    private fun field(text: String) = rule.onNode(hasSetTextAction() and hasText(text))
    private fun press(label: String) {
        rule.onNodeWithContentDescription(label).performClick()
        rule.waitForIdle()
    }

    @Test
    fun aNarrowScreenKeepsLockInTheMenu() {
        open(1)
        rule.onNodeWithContentDescription("Lock note").assertDoesNotExist()
        press("More options")
        rule.onNodeWithText("Lock note").assertIsDisplayed()
        rule.onNodeWithText("Delete note").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w372dp-h780dp-xhdpi")
    fun aWideEnoughScreenHasLockAtTheBottomOnly() {
        open(1)
        rule.onNodeWithContentDescription("Lock note").assertIsDisplayed()
        press("More options")
        rule.onNodeWithText("Lock note").assertDoesNotExist()
        rule.onNodeWithText("Duplicate").assertIsDisplayed()
    }

    @Test
    fun undoGoesToTheLineItChangedAndKeepsTyping() {
        open(60)
        field("line 1").performClick()
        field("line 1").performTextInputSelection(TextRange(6))
        field("line 1").performTextInput("!")
        rule.waitForIdle()
        viewModel.toggleLineChecked(viewModel.uiState.value.lines[55].clientKey)
        rule.waitForIdle()
        press("Undo")
        rule.onNode(hasSetTextAction() and isFocused()).assertIsDisplayed()
        field("line 55").assertIsDisplayed().assertIsFocused()
        press("Undo")
        field("line 1").assertIsDisplayed().assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi-keyshidden-nokeys")
    fun undoWithoutAKeyboardDoesNotOpenIt() {
        open(60)
        viewModel.toggleLineChecked(viewModel.uiState.value.lines[55].clientKey)
        rule.waitForIdle()
        press("Undo")
        field("line 55").assertIsDisplayed()
        rule.onNode(hasSetTextAction() and isFocused()).assertDoesNotExist()
        assertNull(viewModel.uiState.value.pendingFocusKey)
    }

    @Test
    fun aSheetTakesTheKeyboardAndGivesTheCursorBack() {
        open(3)
        field("line 1").performClick()
        field("line 1").performTextInputSelection(TextRange(2))
        press("More options")
        field("line 1").assertIsFocused()
        rule.onNodeWithText("Note info").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and isFocused()).assertDoesNotExist()
        rule.onNodeWithText("Close").performClick()
        rule.waitFor(10_000) {
            rule.waitForIdle()
            runCatching { field("line 1").assertIsFocused() }.isSuccess
        }
        field("line 1").performTextInput("X")
        rule.waitForIdle()
        assertEquals("liXne 1", viewModel.uiState.value.lines[1].text)
    }

    @Test
    fun leavingLetsGoOfTheKeyboardFirst() {
        var wasFocused: Boolean? = null
        open(2) { wasFocused = runCatching { rule.onNode(isFocused()).fetchSemanticsNode() }.isSuccess }
        field("line 1").performClick()
        press("Back")
        assertEquals(false, wasFocused)
    }

    @Test
    fun movingToANewFolderCreatesItAndMovesTheNote() {
        open(1)
        press("More options")
        rule.onNodeWithText("Move to folder").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("New folder").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("Recipes")
        rule.onNodeWithText("Create").performClick()
        waitUntil("moved") { viewModel.uiState.value.folderId != null }
        waitUntil("written") {
            offMain { app.repository.getNoteRow(viewModel.uiState.value.noteId)?.folderId } == viewModel.uiState.value.folderId
        }
    }

    @Test
    fun theChangedPlaceIsFoundInEveryKindOfChange() {
        open(1)
        fun lines(vararg texts: Pair<Long, String>) = texts.map { EditableLine(clientKey = it.first, text = it.second) }
        val before = lines(1L to "milk", 2L to "eggs", 3L to "tea")
        fun spot(after: List<EditableLine>) = changedSpot(before, after)?.let { it.key to it.offset }
        assertNull(spot(before))
        assertEquals(2L to 2, spot(lines(1L to "milk", 2L to "egs", 3L to "tea")))
        assertEquals(1L to 4, spot(lines(1L to "milk", 3L to "tea")))
        assertEquals(3L to 3, spot(lines(3L to "tea")))
        assertEquals(4L to 3, spot(lines(1L to "milk", 4L to "jam", 2L to "eggs", 3L to "tea")))
    }

    @Test
    fun anEmptyNoteCannotBeSharedAndTextCanBeCopied() {
        open(1)
        rule.runOnIdle {
            viewModel.updateTitle("")
            viewModel.updateLineText(viewModel.uiState.value.lines[0].clientKey, " ")
        }
        press("More options")
        rule.onNodeWithText("Share or export").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Copy text").assertDoesNotExist()
        rule.runOnIdle { viewModel.updateLineText(viewModel.uiState.value.lines[0].clientKey, "milk") }
        rule.waitForIdle()
        rule.onNodeWithText("Share or export").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Copy text").performClick()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        rule.waitFor { clipboard.primaryClip?.getItemAt(0)?.text?.toString() == "\u2610 milk" }
    }
}
