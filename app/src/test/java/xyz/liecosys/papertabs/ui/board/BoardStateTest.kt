package xyz.liecosys.papertabs.ui.board

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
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
        val model = MainBoardViewModel(app.repository)
        return StateRestorationTester(rule).apply {
            setContent {
                PaperTabsTheme { PaperSheetProvider { MainBoardScreen(model, SnackbarHostState(), {}, {}) } }
            }
            rule.waitUntil(20_000) { model.uiState.value.notes.size == 2 && model.uiState.value.folders.isNotEmpty() }
        }
    }

    @Test
    fun theOpenFolderSurvivesOpeningANote() {
        val screen = board()
        rule.onNodeWithText("Outside").assertExists()
        rule.onNodeWithContentDescription("Folders & Menu").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("Work").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Outside").assertDoesNotExist()
        screen.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithText("Inside").assertExists()
        rule.onNodeWithText("Outside").assertDoesNotExist()
    }

    private fun dragFirstCard(holdMs: Long): Pair<List<Long>, List<Long>> {
        repeat(12) { note("Note $it", null) }
        val model = MainBoardViewModel(app.repository)
        rule.setContent { PaperTabsTheme { PaperSheetProvider { MainBoardScreen(model, SnackbarHostState(), {}, {}) } } }
        rule.waitUntil(20_000) { model.uiState.value.notes.size == 12 }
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
        rule.onNodeWithContentDescription("Search notes").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertIsFocused()
    }
}
