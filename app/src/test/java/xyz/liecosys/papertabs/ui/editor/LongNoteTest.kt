package xyz.liecosys.papertabs.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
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
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LongNoteTest {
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

    private fun open(count: Int, type: String = NoteLineEntity.TYPE_TEXT): NoteEditorViewModel {
        waitForVault(app)
        val id = offMain {
            app.repository.createNewNote().also { id ->
                app.repository.saveNote(
                    id, "Long", "#CBE1F5",
                    List(count) { NoteLineEntity(noteId = id, text = "line $it", lineType = type) }
                )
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

    private fun rows() = lineFields().size
    private fun lineFields() = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
        .filter { it.config[SemanticsProperties.EditableText].text.startsWith("line ") }
        .sortedBy { it.positionInRoot.y }
    private fun margin(rowOnScreen: Int): Offset {
        val row = lineFields()[rowOnScreen].boundsInRoot
        return Offset(with(rule.density) { 22.dp.toPx() }, row.center.y - list().fetchSemanticsNode().positionInRoot.y)
    }
    private fun list() = rule.onNode(hasScrollToIndexAction())
    private fun field(text: String): SemanticsNodeInteraction = rule.onNode(hasSetTextAction() and hasText(text))
    private fun texts(viewModel: NoteEditorViewModel) = viewModel.uiState.value.lines.map { it.text }

    @Test
    fun fiveThousandLinesKeepFewRowsAlive() {
        open(5_000)
        assertTrue("${rows()} rows", rows() in 5..59)
        list().performScrollToIndex(2_500)
        rule.onNodeWithText("line 2500").assertIsDisplayed()
        assertTrue("${rows()} rows", rows() in 5..59)
    }

    @Test
    fun typingInALineThatScrolledAwayComesBackToIt() {
        val viewModel = open(3_000)
        list().performScrollToIndex(1_500)
        field("line 1500").performClick()
        field("line 1500").assertIsFocused()
        list().performScrollToIndex(2_800)
        field("line 1500").assertIsFocused()
        field("line 1500").performTextInput("!")
        rule.waitFor(5_000) { texts(viewModel)[1_500].contains('!') }
        rule.waitForIdle()
        field(texts(viewModel)[1_500]).assertIsDisplayed()
    }

    @Test
    fun fastTypingLosesNoLetter() {
        val viewModel = open(3_000)
        list().performScrollToIndex(1_000)
        field("line 1000").performClick()
        viewModel.uiState.value.lines[1_000].let { line ->
            rule.runOnIdle { viewModel.updateLineText(line.clientKey, "") }
        }
        rule.waitForIdle()
        val typed = "the quick brown fox jumps over the lazy dog"
        typed.forEachIndexed { i, c ->
            (if (i == 0) rule.onNode(hasSetTextAction() and isFocused()) else field(typed.take(i)))
                .performTextInput(c.toString())
        }
        rule.waitForIdle()
        assertEquals(typed, texts(viewModel)[1_000])
    }

    @Test
    fun enterAtTheEndTenTimesKeepsTheNewLineInViewAndFocused() {
        val viewModel = open(300, NoteLineEntity.TYPE_BULLET)
        list().performScrollToIndex(301)
        field("line 299").performClick()
        repeat(10) { i ->
            rule.onNode(hasSetTextAction() and isFocused()).performTextInput("\n")
            rule.waitFor(5_000) { viewModel.uiState.value.lines.size == 301 + i && viewModel.uiState.value.pendingFocusKey == null }
            rule.waitForIdle()
            rule.onNode(hasSetTextAction() and isFocused()).assertIsDisplayed().performTextInput("new $i")
            rule.waitForIdle()
        }
        assertEquals(List(10) { "new $it" }, texts(viewModel).takeLast(10))
    }

    @Test
    fun addLineFromFarAwayFocusesTheNewLine() {
        val viewModel = open(1_000)
        rule.runOnIdle { viewModel.appendLineAtEnd() }
        rule.waitFor(5_000) { viewModel.uiState.value.pendingFocusKey == null }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and isFocused()).assertIsDisplayed()
        rule.runOnIdle { viewModel.undo() }
        rule.waitForIdle()
        assertEquals(1_000, viewModel.uiState.value.lines.size)
    }

    private fun dragWithARestlessFinger(viewModel: NoteEditorViewModel, rowOnScreen: Int, step: Float): IndexedValue<String> {
        rule.mainClock.autoAdvance = false
        val at = margin(rowOnScreen)
        list().performTouchInput { down(at) }
        rule.mainClock.advanceTimeBy(600)
        list().performTouchInput {
            moveBy(Offset(0f, step))
        }
        var travelled = 0f
        repeat(260) { i ->
            val move = if (travelled < 640f) kotlin.math.abs(step).also { travelled += it } else if (i % 2 == 0) 3f else -3f
            list().performTouchInput { moveBy(Offset(0f, if (step < 0) -move else move)) }
            rule.mainClock.advanceTimeBy(if (i % 3 == 0) 8 else 16)
        }
        list().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val lines = texts(viewModel)
        assertEquals(List(500) { "line $it" }.toSet(), lines.toSet())
        val originals = List(500) { "line $it" }
        return lines.withIndex().first { (_, text) -> originals - text == lines - text && text != originals[lines.indexOf(text)] }
    }

    @Test
    fun draggingUpPastTheEdgeScrollsWithARestlessFinger() {
        val viewModel = open(500)
        list().performScrollToIndex(250)
        val moved = dragWithARestlessFinger(viewModel, 6, -12f)
        assertTrue("$moved", moved.index < 225)
        rule.onNodeWithText(moved.value).assertIsDisplayed()
    }

    @Test
    fun draggingDownPastTheEdgeScrollsWithARestlessFinger() {
        val viewModel = open(500)
        list().performScrollToIndex(250)
        val moved = dragWithARestlessFinger(viewModel, 11, 12f)
        assertTrue("$moved", moved.index > 280)
        rule.onNodeWithText(moved.value).assertIsDisplayed()
    }

    @Test
    fun aQuickSwipeOnTheHandleScrollsInsteadOfDragging() {
        val viewModel = open(500)
        val before = texts(viewModel)
        val at = margin(8)
        list().performTouchInput { swipe(at, at - Offset(0f, 700f), durationMillis = 250) }
        rule.waitForIdle()
        assertEquals(before, texts(viewModel))
        rule.onNodeWithText("line 0").assertDoesNotExist()
    }

    @Test
    fun aFocusedLineKeepsClearOfTheBottomEdge() {
        open(500)
        list().performScrollToIndex(250)
        val bottom = list().fetchSemanticsNode().boundsInRoot.bottom
        val lowest = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            .filter { it.boundsInRoot.top < bottom - 8f }
            .maxBy { it.boundsInRoot.top }
            .config[SemanticsProperties.EditableText].text
        field(lowest).performTouchInput { click(topCenter) }
        rule.waitForIdle()
        val row = field(lowest).fetchSemanticsNode()
        val gap = bottom - row.positionInRoot.y - row.size.height
        assertTrue("$gap", gap >= with(rule.density) { 24.dp.toPx() })
    }
}
