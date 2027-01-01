package xyz.liecosys.papertabs.ui

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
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
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.board.MainBoardScreen
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.components.LineDirection
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.timeToTap
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w360dp-h780dp-xhdpi")
class TalkBackTest {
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
        PaperSonarController.toasts.value.forEach { PaperSonarController.remove(it.uid) }
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(title: String, isChecked: Boolean) = offMain {
        val id = app.repository.createNewNote()
        app.repository.saveNote(
            id, title, "#CBE1F5",
            listOf(
                NoteLineEntity(
                    noteId = id,
                    text = "milk",
                    isChecklist = true,
                    isChecked = isChecked,
                    lineType = NoteLineEntity.TYPE_CHECKBOX
                )
            )
        )
        id
    }

    private fun card(title: String): SemanticsNode =
        rule.onNode(hasText(title) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).fetchSemanticsNode()

    private fun moves(title: String) =
        card(title).config.getOrNull(SemanticsActions.CustomActions).orEmpty().associateBy { it.label }

    private fun board(count: Int): MainBoardViewModel {
        val model = stopAtEnd(MainBoardViewModel(app.repository))
        rule.setContent { PaperTabsTheme { PaperSheetProvider { MainBoardScreen(model, {}, {}) } } }
        rule.waitFor(20_000) { model.uiState.value.notes.size == count }
        rule.waitForIdle()
        return model
    }

    @Test
    fun aCardIsOneItemThatSaysWhatIsTicked() {
        note("Shopping", isChecked = false)
        note("Done", isChecked = true)
        board(2)
        assertTrue("milk, not checked" in card("Shopping").config[SemanticsProperties.ContentDescription])
        assertTrue("milk, checked" in card("Done").config[SemanticsProperties.ContentDescription])
        assertNull(card("Shopping").config.getOrNull(SemanticsProperties.Selected))
    }

    @Test
    fun aCardMovesWithoutDragging() {
        listOf("One", "Two", "Three").forEach { note(it, isChecked = false) }
        AppSettings.setBoardSort(app, "MANUAL")
        val model = board(3)
        fun order() = model.uiState.value.notes.map { it.note.title }
        val before = order()
        assertEquals(setOf("Move down", "Tick milk"), moves(before.first()).keys)
        assertEquals(setOf("Move up", "Tick milk"), moves(before.last()).keys)
        rule.runOnIdle { moves(before.first()).getValue("Move down").action() }
        rule.waitFor(20_000) { order() == listOf(before[1], before[0], before[2]) }
        rule.waitFor(20_000) {
            offMain { app.repository.getAllNotesOnce() }.map { it.note.title } == listOf(before[1], before[0], before[2])
        }
    }

    @Test
    fun aBoxOnACardIsTickedWithoutTouchingIt() {
        note("Shopping", isChecked = false)
        board(1)
        rule.runOnIdle { moves("Shopping").getValue("Tick milk").action() }
        rule.waitFor(20_000) { "Untick milk" in moves("Shopping").keys }
        rule.waitFor(20_000) { offMain { app.repository.getAllNotesOnce() }.single().lines.single().isChecked }
    }

    @Test
    fun aTickSwitchesOnceAndSaysItsLine() {
        var isChecked by mutableStateOf(false)
        var taps = 0
        rule.setContent {
            PaperTabsTheme { PaperCheckbox(checked = isChecked, onCheckedChange = { taps++; isChecked = !isChecked }, label = "milk") }
        }
        rule.onNodeWithContentDescription("milk").assertIsOff().performClick().assertIsOn()
        assertEquals(1, taps)
        assertEquals(
            ToggleableState.On,
            rule.onNodeWithContentDescription("milk").fetchSemanticsNode().config[SemanticsProperties.ToggleableState]
        )
    }

    @Test
    fun nothingBehindASheetCanBeReached() {
        var isOpen by mutableStateOf(true)
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    Text("Behind")
                    if (isOpen) {
                        PaperAlertDialog(
                            onDismissRequest = { isOpen = false },
                            confirmButton = { Text("Yes") },
                            title = { Text("Question") }
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Behind").assertDoesNotExist()
        rule.onNode(hasText("Question") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).performSemanticsAction(SemanticsActions.Dismiss)
        rule.waitForIdle()
        rule.onNodeWithText("Question").assertDoesNotExist()
        rule.onNodeWithText("Behind").assertExists()
    }

    @Test
    fun aMessageIsReadWhole() {
        rule.setContent { PaperTabsTheme { PaperSheetProvider(pill = true) {} } }
        rule.runOnIdle { PaperSonarController.show("Note pinned", key = "pin") }
        rule.waitForIdle()
        rule.runOnIdle { PaperSonarController.show("Note unpinned", key = "pin", actionLabel = "Undo", onAction = {}) }
        rule.waitForIdle()
        val said = rule.onNodeWithContentDescription("Note unpinned").fetchSemanticsNode()
        assertTrue(said.config.contains(SemanticsProperties.LiveRegion))
        assertTrue(said.children.isEmpty())
        rule.onNodeWithText("Undo").assertExists()
        assertEquals(8000L, PaperSonarController.toasts.value.first().durationMs)
    }

    @Test
    fun undoWaitsAsLongAsThePhoneAsks() {
        val manager = app.getSystemService(AccessibilityManager::class.java)
        assertEquals(8000L, timeToTap(app, 8000L))
        shadowOf(manager).setInteractiveUiTimeout(30_000)
        assertEquals(30_000L, timeToTap(app, 8000L))
    }

    @Test
    fun aLineRunsTheWayItsFirstLetterDoes() {
        val seen = mutableMapOf<String, LayoutDirection>()
        val urdu = "\u062F\u0648\u062F\u06BE milk"
        rule.setContent {
            Column {
                listOf(urdu, "milk \u062F\u0648\u062F\u06BE", "123", "").forEach { text ->
                    LineDirection(text) { seen[text] = LocalLayoutDirection.current }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    LineDirection("...") { seen["rtl phone"] = LocalLayoutDirection.current }
                }
            }
        }
        rule.waitForIdle()
        assertEquals(LayoutDirection.Rtl, seen[urdu])
        assertEquals(1, seen.filterKeys { it != urdu }.values.count { it == LayoutDirection.Rtl })
        assertEquals(LayoutDirection.Rtl, seen["rtl phone"])
    }
}
