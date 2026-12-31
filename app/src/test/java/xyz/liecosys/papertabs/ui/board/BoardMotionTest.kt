package xyz.liecosys.papertabs.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.setNoteFolder
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.components.PaperFolds
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
class BoardMotionTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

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
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(title: String, folder: Long?) = offMain {
        val id = app.repository.createNewNote()
        app.repository.saveNote(id, title, "#CBE1F5", listOf(NoteLineEntity(noteId = id, text = "text")))
        if (folder != null) app.repository.setNoteFolder(id, folder)
    }

    private lateinit var model: MainBoardViewModel

    private fun open(count: Int) {
        repeat(count) { note("Note $it", null) }
        AppSettings.setBoardSort(app, "MANUAL")
        model = stopAtEnd(MainBoardViewModel(app.repository))
        rule.setContent { PaperTabsTheme { PaperSheetProvider(pill = true) { MainBoardScreen(model, {}, {}) } } }
        rule.waitFor(20_000) { model.uiState.value.notes.size == count }
        rule.waitForIdle()
    }

    private fun handles() = rule.onAllNodesWithContentDescription("Drag to reorder", useUnmergedTree = true)

    private fun boundsOf(title: String) = rule.onNodeWithText(title).fetchSemanticsNode().boundsInRoot

    private fun order() = model.uiState.value.notes.map { it.note.title }

    private fun tapTrash() {
        val inBar = rule.onAllNodesWithText("Trash").fetchSemanticsNodes().indexOfFirst {
            it.boundsInRoot.width > 0f && it.boundsInRoot.left >= 0f
        }
        rule.onAllNodesWithText("Trash")[inBar].performClick()
    }

    private fun frames(count: Int) = repeat(count) { rule.mainClock.advanceTimeByFrame() }

    @Test
    fun aSecondFingerDoesNotTakeTheDragOver() {
        open(6)
        val titles = order()
        val first = boundsOf(titles[0])
        val other = handles()[3].fetchSemanticsNode().boundsInRoot.center
        val start = handles()[0].fetchSemanticsNode().boundsInRoot.center
        rule.mainClock.autoAdvance = false
        rule.onRoot().performTouchInput { down(0, start) }
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().performTouchInput { moveBy(0, Offset(10f, 40f)) }
        rule.onRoot().performTouchInput { down(1, other) }
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().performTouchInput { moveBy(1, Offset(0f, 40f)) }
        frames(10)
        assertTrue(boundsOf(titles[0]).top > first.top + 20f)
        rule.onRoot().performTouchInput { up(1) }
        rule.onRoot().performTouchInput { up(0) }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(titles, order())
        assertEquals(first.top, boundsOf(titles[0]).top, 1f)
    }

    @Test
    fun aDroppedCardGlidesHomeInsteadOfJumping() {
        open(4)
        val title = order()[0]
        val home = boundsOf(title).top
        rule.mainClock.autoAdvance = false
        handles()[0].performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
        repeat(4) {
            rule.onRoot().performTouchInput { moveBy(Offset(0f, 15f)) }
            frames(4)
        }
        val held = boundsOf(title).top
        rule.onRoot().performTouchInput { up() }
        frames(3)
        val after = boundsOf(title).top
        assertTrue("$home $after $held", after > home + 5f)
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(home, boundsOf(title).top, 1f)
        rule.mainClock.autoAdvance = true
    }

    @Test
    fun deletedCardsFlyIntoTheMessageAndComeBackWithUndo() {
        open(3)
        val title = order()[1]
        rule.onNodeWithText(title).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        tapTrash()
        frames(3)
        assertEquals(1, PaperFolds.folds.size)
        rule.mainClock.advanceTimeBy(2_000)
        assertTrue(PaperFolds.folds.isEmpty())
        rule.mainClock.autoAdvance = true
        rule.waitFor(20_000) { model.uiState.value.notes.size == 2 }
        rule.onNodeWithText("Undo").performClick()
        rule.waitFor(20_000) { model.uiState.value.notes.size == 3 && model.broughtBack.value.isEmpty() }
        rule.onNodeWithText(title).assertIsDisplayed()
    }

    @Test
    fun nothingFliesOnAfterTheAppWasLeft() {
        open(2)
        rule.onNodeWithText(order()[0]).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        tapTrash()
        frames(3)
        rule.runOnUiThread { AppLockSession.hide() }
        assertTrue(PaperFolds.folds.isEmpty())
        rule.mainClock.autoAdvance = true
    }

    @Test
    fun thePlusTurnsIntoTheCloseButtonInTheSamePlace() {
        open(2)
        val plus = rule.onNodeWithContentDescription("New note").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithText("Search notes").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("New note").assertDoesNotExist()
        assertEquals(plus, rule.onNodeWithContentDescription("Close search").fetchSemanticsNode().boundsInRoot)
        rule.onNode(hasSetTextAction()).performTextInput("Note 1")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close search").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("New note").assertExists()
        assertEquals("", model.searchText.value)
        assertEquals(2, model.uiState.value.notes.size)
    }

    @Test
    fun cardsChangeFromListToGridWithoutLosingTheirText() {
        open(3)
        val before = boundsOf(order()[0])
        rule.runOnIdle { AppSettings.isListView.set(app, !AppSettings.isListView.value) }
        rule.waitForIdle()
        assertTrue(boundsOf(order()[0]).width != before.width)
        order().forEach { rule.onNodeWithText(it).assertIsDisplayed() }
    }
}
