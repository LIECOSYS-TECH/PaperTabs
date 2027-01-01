package xyz.liecosys.papertabs.ui.board

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import xyz.liecosys.papertabs.data.repository.createFolder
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
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
class BoardStateTest {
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

    private fun board(): StateRestorationTester {
        val folder = offMain { app.repository.createFolder("Work") }
        note("Inside", folder)
        note("Outside", null)
        val model = stopAtEnd(MainBoardViewModel(app.repository))
        return StateRestorationTester(rule).apply {
            setContent {
                PaperTabsTheme { PaperSheetProvider { MainBoardScreen(model, {}, {}) } }
            }
            rule.waitFor(20_000) { model.uiState.value.notes.size == 2 && model.uiState.value.folders.isNotEmpty() }
        }
    }

    @Test
    fun theOpenFolderSurvivesOpeningANote() {
        val screen = board()
        rule.onNodeWithText("Outside").assertExists()
        rule.onNodeWithContentDescription("Open menu").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("Work").filter(hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Outside").assertDoesNotExist()
        screen.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithText("Inside").assertExists()
        rule.onNodeWithText("Outside").assertDoesNotExist()
    }

    private fun dragFirstCard(holdMs: Long): Pair<List<Long>, List<Long>> {
        repeat(12) { note("Note $it", null) }
        AppSettings.setBoardSort(app, "MANUAL")
        val model = stopAtEnd(MainBoardViewModel(app.repository))
        rule.setContent { PaperTabsTheme { PaperSheetProvider { MainBoardScreen(model, {}, {}) } } }
        rule.waitFor(20_000) { model.uiState.value.notes.size == 12 }
        rule.waitForIdle()
        fun order() = model.uiState.value.notes.map { it.note.id }
        val before = order()
        val handle = rule.onAllNodesWithContentDescription("Drag to reorder", useUnmergedTree = true)[0]
        rule.mainClock.autoAdvance = false
        handle.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(holdMs)
        repeat(20) {
            rule.onRoot().performTouchInput { moveBy(Offset(0f, 20f)) }
            rule.mainClock.advanceTimeBy(32)
        }
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        return before to order()
    }

    @Test
    fun aCardMovesAfterItWasHeld() {
        val (before, after) = dragFirstCard(600)
        assertNotEquals(before, after)
        rule.onNodeWithText("1 selected").assertDoesNotExist()
    }

    @Test
    fun aQuickSwipeOnTheHandleMovesNoCard() {
        val (before, after) = dragFirstCard(50)
        assertEquals(before, after)
    }

    @Test
    fun searchOpensWithTheCursorInIt() {
        board()
        rule.onNodeWithText("Search notes").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertIsFocused()
    }

    private lateinit var back: OnBackPressedDispatcher

    private fun boardWithBack(): MainBoardViewModel {
        val folder = offMain { app.repository.createFolder("Work") }
        repeat(2) { note("Inside $it", folder) }
        note("Outside", null)
        val model = stopAtEnd(MainBoardViewModel(app.repository))
        rule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            PaperTabsTheme { PaperSheetProvider { MainBoardScreen(model, {}, {}) } }
        }
        rule.waitFor(20_000) { model.uiState.value.notes.size == 3 && model.uiState.value.folders.isNotEmpty() }
        rule.waitForIdle()
        return model
    }

    private fun goBack() {
        rule.runOnIdle { back.onBackPressed() }
        rule.waitForIdle()
    }

    private fun openWork() {
        rule.onNodeWithContentDescription("Open menu").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("Work").filter(hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun isDrawerOpen() = rule.onNodeWithText("Folders").fetchSemanticsNode().positionInRoot.x >= 0f

    @Test
    fun backClosesTheDrawerThenTheFolder() {
        boardWithBack()
        openWork()
        rule.onNodeWithText("Outside").assertDoesNotExist()
        rule.onNodeWithContentDescription("Open menu").performClick()
        rule.waitForIdle()
        assertTrue(isDrawerOpen())
        goBack()
        assertFalse(isDrawerOpen())
        rule.onNodeWithText("Outside").assertDoesNotExist()
        goBack()
        rule.onNodeWithText("Outside").assertExists()
    }

    @Test
    fun allSelectsOnlyWhatIsShown() {
        boardWithBack()
        openWork()
        rule.onNodeWithContentDescription("More options").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Select notes").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("All").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("2 selected").assertExists()
    }

    @Test
    fun searchStaysWhileSelectingAndHiddenNotesAreDropped() {
        val model = boardWithBack()
        rule.onNodeWithText("Search notes").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("Inside")
        rule.waitFor { model.searchHits.value.query == "Inside" }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("More options").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Select notes").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Search: Inside").assertExists()
        rule.onNodeWithText("All").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("2 selected").assertExists()
        rule.runOnIdle { model.searchText.value = "Inside 1" }
        rule.waitFor { model.searchHits.value.query == "Inside 1" }
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertExists()
        goBack()
        rule.onNodeWithText("1 selected").assertDoesNotExist()
        assertEquals("Inside 1", model.searchText.value)
        goBack()
        assertEquals("", model.searchText.value)
    }

    @Test
    fun searchAndSelectionSurviveOpeningANote() {
        val screen = board()
        rule.onNodeWithText("Search notes").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("Outs")
        rule.waitFor { rule.onAllNodesWithText("Inside", substring = true).fetchSemanticsNodes().isEmpty() }
        screen.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasText("Outs")).assertExists()
        rule.waitFor { rule.onAllNodesWithText("Inside", substring = true).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Inside").assertDoesNotExist()
    }

    @Test
    fun aTapOnEmptySpaceClosesAnEmptySearchAndATapOnACardOpensIt() {
        note("Only one", null)
        val model = stopAtEnd(MainBoardViewModel(app.repository))
        val opened = mutableListOf<Long>()
        rule.setContent {
            PaperTabsTheme { PaperSheetProvider { MainBoardScreen(model, { opened += it }, {}) } }
        }
        rule.waitFor(20_000) { model.uiState.value.notes.size == 1 }
        rule.onNodeWithText("Search notes").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Only one").performClick()
        rule.waitForIdle()
        assertEquals(1, opened.size)
        rule.onNode(hasSetTextAction()).assertExists()
        rule.onRoot().performTouchInput { click(Offset(width * 0.3f, height * 0.7f)) }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun backEndsTheSelectionThenTheSearchThenTheFilterThenTheFolder() {
        val model = boardWithBack()
        openWork()
        rule.onNodeWithContentDescription("More options").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Sort and filter").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Reminders").performClick()
        goBack()
        goBack()
        rule.onNodeWithText("No notes match this filter").assertExists()
        goBack()
        rule.onNodeWithText("Inside 0").assertExists()
        rule.onNodeWithText("Outside").assertDoesNotExist()
        rule.onNodeWithText("Search in Work").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("inside")
        rule.waitFor { model.searchHits.value.query == "inside" }
        rule.waitForIdle()
        rule.onNodeWithText("Inside 0", substring = true).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertExists()
        goBack()
        rule.onNodeWithText("1 selected").assertDoesNotExist()
        assertEquals("inside", model.searchText.value)
        goBack()
        assertEquals("", model.searchText.value)
        rule.onNodeWithText("Outside").assertDoesNotExist()
        goBack()
        rule.onNodeWithText("Outside").assertExists()
    }
}
