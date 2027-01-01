package xyz.liecosys.papertabs.ui.editor

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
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
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TypingTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun open(vararg lines: NoteLineEntity): NoteEditorViewModel {
        waitForVault(app)
        val id = offMain {
            app.repository.createNewNote().also { id ->
                app.repository.saveNote(id, "Title", "#CBE1F5", lines.map { it.copy(noteId = id) })
            }
        }
        val viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("loaded") { viewModel.uiState.value.isLoaded }
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    NoteEditorScreen(viewModel, onNavigateBack = {}, onBackUp = {}, onDuplicated = {}, onDeleted = {})
                }
            }
        }
        rule.waitForIdle()
        return viewModel
    }

    private fun box(text: String, ticked: Boolean = false) =
        NoteLineEntity(noteId = 0, text = text, isChecklist = true, isChecked = ticked, lineType = NoteLineEntity.TYPE_CHECKBOX)

    private fun field(text: String) = rule.onNode(hasSetTextAction() and hasText(text))
    private fun shown(viewModel: NoteEditorViewModel) =
        viewModel.uiState.value.lines.map { (if (it.isChecked) "x " else "") + it.text }

    @Test
    fun enterInTheMiddleThenBackspaceThenUndo() {
        val viewModel = open(box("hello world", ticked = true))
        field("hello world").performClick()
        field("hello world").performTextInputSelection(TextRange(5))
        field("hello world").performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("x hello", "x world"), shown(viewModel))
        field("world").assertIsFocused()
        field("world").performTextInput("my ")
        rule.waitForIdle()
        assertEquals(listOf("x hello", "x my world"), shown(viewModel))
        field("my world").performTextInputSelection(TextRange(0))
        field("my world").performKeyInput { pressKey(Key.Backspace) }
        rule.waitForIdle()
        assertEquals(listOf("x hellomy world"), shown(viewModel))
        field("hellomy world").performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) } }
        rule.waitForIdle()
        assertEquals(listOf("x hello", "x my world"), shown(viewModel))
    }

    @Test
    fun enterReplacesTheSelectionFirst() {
        val viewModel = open(box("milk and eggs"))
        field("milk and eggs").performClick()
        field("milk and eggs").performTextInputSelection(TextRange(4, 9))
        field("milk and eggs").performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("milk", "eggs"), shown(viewModel))
    }

    @Test
    fun aHardDeleteAtTheEndPullsUpTheLineBelow() {
        val viewModel = open(box("milk"), box("eggs"))
        field("milk").performClick()
        field("milk").performTextInputSelection(TextRange(4))
        field("milk").performKeyInput { pressKey(Key.Delete) }
        rule.waitForIdle()
        assertEquals(listOf("milkeggs"), shown(viewModel))
    }

    @Test
    fun threeRowsBecomeThreeBoxesAndATapChangesNothing() {
        val viewModel = open(NoteLineEntity(noteId = 0, text = "milk\neggs\nbread", isChecklist = false, isChecked = false, lineOrder = 0))
        field("milk\neggs\nbread").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Line type").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Change all rows").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Checklist").performClick()
        rule.waitForIdle()
        assertEquals(listOf("milk", "eggs", "bread"), shown(viewModel))
        assertEquals(1, types(viewModel).distinct().size)
        field("eggs").performClick()
        rule.waitForIdle()
        assertEquals(listOf("milk", "eggs", "bread"), shown(viewModel))
    }

    @Test
    fun oldListLinesWithBreaksOpenAsSeparateItems() {
        assertEquals(listOf("milk", "eggs"), shown(open(box("milk\neggs"))))
    }

    @Test
    fun deletingAndTypingAgainWithoutAFrameKeepsTheText() {
        val viewModel = open(box("milk"))
        val key = viewModel.uiState.value.lines.first().clientKey
        rule.runOnIdle {
            viewModel.updateLineText(key, "")
            viewModel.updateLineText(key, "milk")
        }
        rule.waitForIdle()
        assertEquals(listOf("milk"), shown(viewModel))
    }

    @Test
    fun aListPastedIntoTheTitleGoesBelowIt() {
        val viewModel = open(box("old"))
        field("Title").performTextReplacement("Shopping\nMonday\n- [ ] milk")
        rule.waitForIdle()
        assertEquals("Shopping", viewModel.uiState.value.title)
        assertEquals(listOf("Monday", "milk", "old"), shown(viewModel))
    }

    @Test
    fun deletedDoneItemsComeBackEvenAfterMoreTyping() {
        val viewModel = open(box("milk", ticked = true), box("eggs"), box("bread", ticked = true))
        val removed = viewModel.clearCompletedChecklistLines()
        assertEquals(2, removed.size)
        assertEquals(listOf("eggs"), shown(viewModel))
        viewModel.updateLineText(viewModel.uiState.value.lines.first().clientKey, "six eggs")
        viewModel.putLinesBack(removed)
        assertEquals(listOf("x milk", "six eggs", "x bread"), shown(viewModel))
        viewModel.putLinesBack(removed)
        assertEquals(3, shown(viewModel).size)
    }

    private fun plain(text: String) = NoteLineEntity(noteId = 0, text = text, lineOrder = 0)

    private fun types(viewModel: NoteEditorViewModel) = viewModel.uiState.value.lines.map { it.lineType }

    @Test
    fun aMarkAfterEnterTurnsOnlyThatRow() {
        val viewModel = open(plain("Shopping\nend"))
        field("Shopping\nend").performClick()
        field("Shopping\nend").performTextInputSelection(TextRange(8))
        field("Shopping\nend").performTextInput("\n")
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("-")
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput(" ")
        rule.waitForIdle()
        assertEquals(listOf("Shopping", "", "end"), shown(viewModel))
        assertEquals(listOf(NoteLineEntity.TYPE_TEXT, NoteLineEntity.TYPE_BULLET, NoteLineEntity.TYPE_TEXT), types(viewModel))
        rule.onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Backspace) }
        rule.waitForIdle()
        assertEquals(listOf("Shopping\n- \nend"), shown(viewModel))
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("milk")
        rule.waitForIdle()
        assertEquals(listOf("Shopping\n- milk\nend"), shown(viewModel))
    }

    @Test
    fun theLineTypeChangesOnlyTheRowWithTheCursor() {
        val viewModel = open(plain("milk\neggs\nbread"))
        field("milk\neggs\nbread").performClick()
        field("milk\neggs\nbread").performTextInputSelection(TextRange(7))
        rule.onNodeWithContentDescription("Line type").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Checklist").performClick()
        rule.waitForIdle()
        assertEquals(listOf("milk", "eggs", "bread"), shown(viewModel))
        assertEquals(listOf(NoteLineEntity.TYPE_TEXT, NoteLineEntity.TYPE_CHECKBOX, NoteLineEntity.TYPE_TEXT), types(viewModel))
        field("eggs").assertIsFocused()
        field("eggs").performTextInput("X")
        rule.waitForIdle()
        assertEquals(listOf("milk", "egXgs", "bread"), shown(viewModel))
        field("egXgs").performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) } }
        field("eggs").performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) } }
        rule.waitForIdle()
        assertEquals(listOf("milk\neggs\nbread"), shown(viewModel))
    }

    @Test
    fun theHandleStandsWhereTheLineStarts() {
        open(box("milk"), box("\u062F\u0648\u062F\u06BE"))
        val handles = rule.onAllNodesWithContentDescription("Reorder line", useUnmergedTree = true).fetchSemanticsNodes()
        val middle = rule.onRoot().fetchSemanticsNode().size.width / 2f
        assertEquals(listOf(true, false), handles.sortedBy { it.boundsInRoot.top }.map { it.boundsInRoot.center.x < middle })
    }
}
