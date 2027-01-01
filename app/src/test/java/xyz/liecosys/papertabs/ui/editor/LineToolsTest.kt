package xyz.liecosys.papertabs.ui.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.LocalPageOpening
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LineToolsTest {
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
        AppSettings.autoSortChecked.set(app, false)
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

    private fun plain(text: String) = NoteLineEntity(noteId = 0, text = text)
    private fun types(viewModel: NoteEditorViewModel) = viewModel.uiState.value.lines.map { it.lineType }
    private fun cursor(text: String) = field(text).fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange)

    @Test
    fun theToolbarMenuChangesAndDeletesTheLineWithTheCursor() {
        val viewModel = open(plain("milk"), plain("eggs"))
        field("eggs").performClick()
        rule.waitForIdle()
        rule.runOnIdle { viewModel.clearPendingFocus() }
        rule.onNodeWithContentDescription("Line type").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Bullets").performClick()
        rule.waitForIdle()
        assertEquals(listOf(NoteLineEntity.TYPE_TEXT, NoteLineEntity.TYPE_BULLET), types(viewModel))
        field("milk").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Line type").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete line").performClick()
        rule.waitForIdle()
        assertEquals(listOf("eggs"), shown(viewModel))
        rule.runOnIdle { viewModel.undo() }
        assertEquals(listOf("milk", "eggs"), shown(viewModel))
    }

    @Test
    fun tickedLinesMoveOnlyAfterTheLastTick() {
        AppSettings.autoSortChecked.set(app, true)
        val viewModel = open(box("a"), box("b"), box("c"), box("d"))
        rule.runOnUiThread {
            listOf("a", "b").forEach { text ->
                viewModel.toggleLineChecked(viewModel.uiState.value.lines.first { it.text == text }.clientKey)
            }
        }
        assertEquals(listOf("x a", "x b", "c", "d"), shown(viewModel))
        waitUntil("sorted", runTimers = true) { shown(viewModel) == listOf("c", "d", "x b", "x a") }
        rule.waitForIdle()
        repeat(3) { rule.onNodeWithContentDescription("Add line").performClick(); rule.waitForIdle() }
        assertEquals(listOf("c", "d", "", "x b", "x a"), shown(viewModel))
    }

    @Test
    fun leavingSortsAtOnce() {
        AppSettings.autoSortChecked.set(app, true)
        val viewModel = open(box("a"), box("b"))
        rule.runOnIdle {
            viewModel.toggleLineChecked(viewModel.uiState.value.lines[0].clientKey)
            viewModel.leave()
        }
        assertEquals(listOf("b", "x a"), shown(viewModel))
    }

    @Test
    fun aTypedMarkMakesAListAndBackspaceBringsItBack() {
        val viewModel = open(plain(""))
        fun type(text: String) = rule.onNode(hasSetTextAction() and isFocused()).performTextInput(text)
        rule.onAllNodes(hasSetTextAction())[1].performClick()
        rule.waitForIdle()
        type("-")
        type(" ")
        rule.waitForIdle()
        assertEquals(listOf(NoteLineEntity.TYPE_BULLET), types(viewModel))
        assertEquals(listOf(""), shown(viewModel))
        rule.onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Backspace) }
        rule.waitForIdle()
        assertEquals(listOf("- "), shown(viewModel))
        assertEquals(listOf(NoteLineEntity.TYPE_TEXT), types(viewModel))
        rule.runOnIdle { viewModel.undo() }
        rule.waitForIdle()
        type("milk")
        rule.waitForIdle()
        assertEquals(listOf("milk"), shown(viewModel))
        assertEquals(listOf(NoteLineEntity.TYPE_BULLET), types(viewModel))
    }

    @Test
    fun arrowsAndTabRunThroughTheNote() {
        open(plain("first"), plain("second"), plain("third"))
        field("second").performClick()
        field("second").performTextInputSelection(TextRange(3))
        fun press(key: Key, on: String) {
            field(on).performKeyInput { pressKey(key) }
            rule.waitForIdle()
        }
        press(Key.DirectionUp, "second")
        field("first").assertIsFocused()
        press(Key.DirectionDown, "first")
        field("second").assertIsFocused()
        field("second").performTextInputSelection(TextRange(0))
        press(Key.DirectionLeft, "second")
        field("first").assertIsFocused()
        assertEquals(TextRange(5), cursor("first"))
        press(Key.DirectionRight, "first")
        field("second").assertIsFocused()
        assertEquals(TextRange(0), cursor("second"))
        press(Key.Tab, "second")
        field("third").assertIsFocused()
        press(Key.Tab, "third")
        assertEquals("third", field("third").fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text)
        field("third").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
        rule.waitForIdle()
        field("second").assertIsFocused()
        field("first").performClick()
        press(Key.DirectionUp, "first")
        field("Title").assertIsFocused()
        press(Key.DirectionDown, "Title")
        field("first").assertIsFocused()
    }

    @Test
    fun aTapOnThePaperBelowGoesOnWriting() {
        val viewModel = open(plain("first"), box("milk"))
        rule.onRoot().performTouchInput { click(Offset(width * 0.5f, height * 0.75f)) }
        rule.waitForIdle()
        assertEquals(listOf("first", "milk", ""), shown(viewModel))
        rule.onRoot().performTouchInput { click(Offset(width * 0.5f, height * 0.75f)) }
        rule.waitForIdle()
        assertEquals(listOf("first", "milk", ""), shown(viewModel))
        rule.onNode(hasSetTextAction() and isFocused()).assertExists()
    }

    @Test
    fun aLineCanBeMovedWithTalkBack() {
        val viewModel = open(plain("first"), plain("second"))
        fun actions(text: String) = field(text).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Move down", "Line type", "Delete line"), actions("first").map { it.label })
        assertEquals(listOf("Move up", "Line type", "Delete line"), actions("second").map { it.label })
        rule.runOnIdle { actions("first")[0].action() }
        assertEquals(listOf("second", "first"), shown(viewModel))
    }

    @Test
    fun theFolderShowsUnderTheTitleAndCanBeChanged() {
        val viewModel = open(plain("first"))
        offMain { app.repository.createFolder("Work") }
        rule.onNodeWithContentDescription("Folder: No folder").performClick()
        rule.waitForIdle()
        rule.waitFor { runCatching { rule.onNodeWithText("Work").assertExists() }.isSuccess }
        rule.onNodeWithText("Work").performClick()
        rule.waitFor { viewModel.uiState.value.folderId != null }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Folder: Work").assertExists()
    }

    private fun left(text: String) = field(text).fetchSemanticsNode().positionInRoot.x

    @Test
    fun titlePlainTextAndFooterShareOneEdge() {
        open(plain("plain"), box("box"))
        val edge = left("Title")
        assertEquals(edge, left("plain"), 1f)
        assertEquals(edge, rule.onNodeWithContentDescription("Add line").fetchSemanticsNode().positionInRoot.x, 1f)
        assertTrue(left("box") > edge)
    }

    @Test
    fun everyLineShowsItsHandleAwayFromTheEdgeOfTheScreen() {
        open(plain("plain"), box("box"), plain("last"))
        val handles = rule.onAllNodesWithContentDescription("Reorder line").fetchSemanticsNodes()
        assertEquals(3, handles.size)
        assertTrue(handles.all { it.boundsInRoot.left >= with(rule.density) { 12.dp.toPx() } })
    }

    @Test
    fun aHeldHandleMovesItsLine() {
        val viewModel = open(plain("first"), plain("second"), plain("third"))
        val handle = rule.onAllNodesWithContentDescription("Reorder line").fetchSemanticsNodes().first().boundsInRoot.center
        val step = field("second").fetchSemanticsNode().boundsInRoot.center.y - field("first").fetchSemanticsNode().boundsInRoot.center.y
        rule.mainClock.autoAdvance = false
        rule.onRoot().performTouchInput { down(handle) }
        rule.mainClock.advanceTimeBy(700)
        repeat(12) {
            rule.onRoot().performTouchInput { moveBy(Offset(0f, step * 1.2f / 12)) }
            rule.mainClock.advanceTimeBy(32)
        }
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(listOf("second", "first", "third"), shown(viewModel))
    }

    @Test
    fun aLongTitleWrapsAndEnterGoesToTheFirstLine() {
        val viewModel = open(plain("first"))
        val one = field("Title").fetchSemanticsNode().size.height
        field("Title").performClick()
        field("Title").performTextInput(" that is long enough to need a second row and even a third one")
        rule.waitForIdle()
        val title = viewModel.uiState.value.title
        assertTrue(field(title).fetchSemanticsNode().size.height > one * 3 / 2)
        field(title).performTextInput("\n")
        rule.waitForIdle()
        assertEquals(title, viewModel.uiState.value.title)
        assertEquals(listOf("first"), shown(viewModel))
        field("first").assertIsFocused()
        field(title).performClick()
        field(title).performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(title, viewModel.uiState.value.title)
        field("first").assertIsFocused()
    }

    @Test
    fun theCursorWaitsUntilThePageIsMostlyOpen() {
        waitForVault(app)
        val id = offMain { app.repository.createNewNote() }
        val viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("loaded") { viewModel.uiState.value.isLoaded }
        val opening = mutableFloatStateOf(0.3f)
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    CompositionLocalProvider(LocalPageOpening provides opening) {
                        NoteEditorScreen(viewModel, onNavigateBack = {}, onBackUp = {}, onDuplicated = {}, onDeleted = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNode(isFocused()).assertDoesNotExist()
        opening.floatValue = 0.7f
        rule.waitFor { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun aDueNoteBurnsAsItLeavesAndTakesNoMoreTyping() {
        waitForVault(app)
        val id = offMain {
            app.repository.createNewNote().also { app.repository.saveNote(it, "Title", "#CBE1F5", listOf(plain("milk").copy(noteId = it))) }
        }
        val viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("loaded") { viewModel.uiState.value.isLoaded }
        val closed = mutableListOf<NoteClosed>()
        val burn = PageBurn()
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    CompositionLocalProvider(LocalPageBurn provides burn) {
                        NoteEditorScreen(
                            viewModel,
                            onNavigateBack = {},
                            onBackUp = {},
                            onDuplicated = {},
                            onDeleted = {},
                            onClosed = { closed += it }
                        )
                    }
                    BurnAbovePages(burn)
                }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle { viewModel.setDestruct(System.currentTimeMillis() + 2_500, 0) }
        waitUntil("closed", runTimers = true) { viewModel.uiState.value.closed != null }
        rule.mainClock.autoAdvance = false
        repeat(6) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeByFrame()
        }
        rule.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals(listOf(NoteClosed.SelfDestructed), closed)
        assertTrue(burn.page != null)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(burn.page == null)
        rule.waitFor { offMain { app.repository.getNoteRow(id) } == null }
    }
}
