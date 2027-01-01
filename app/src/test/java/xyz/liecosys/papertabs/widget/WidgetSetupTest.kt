package xyz.liecosys.papertabs.widget

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetSetupTest {
    @get:Rule
    val rule = createComposeRule()

    private val notes = listOf("Plan", "Groceries").mapIndexed { index, title ->
        val id = index + 1L
        BoardRow(NoteEntity(id = id, title = title, colorHex = "#F5C6D6"), NoteLineEntity(noteId = id, text = "line $id"), null)
    }

    @Test
    fun theLookCanChangeWithoutPickingTheNoteAgain() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        PaperNoteWidgetPrefs.setSelectedNoteId(context, 9, 2L)
        PaperNoteWidgetPrefs.setWidgetAlpha(context, 9, 0.25f)
        var saved: Triple<Long, Float, ThemeMode>? = null
        rule.setContent {
            PaperTabsTheme {
                WidgetSetup(9, isBoard = false, onSave = { id, alpha, theme, _ -> saved = Triple(id, alpha, theme) }, load = { notes })
            }
        }
        rule.waitFor { rule.onAllNodes(hasText("line 2")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("60%").assertIsDisplayed()
        rule.onNodeWithText("Dark").performClick()
        rule.onNodeWithText("Save").performClick()
        assertEquals(Triple(2L, 0.6f, ThemeMode.DARK), saved)
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Plan"))
        rule.onNodeWithText("Plan").performClick()
        rule.onNodeWithText("Save").performClick()
        assertEquals(1L, saved?.first)
    }

    @Test
    fun theSearchFindsWhatTheBoardFinds() {
        val many = (20L..40L).map { BoardRow(NoteEntity(id = it, title = "Note $it", colorHex = "#F5C6D6"), null, null) } + BoardRow(
            NoteEntity(id = 10, title = "Caf\u00E9 list", colorHex = "#F5C6D6"), NoteLineEntity(noteId = 10, text = "first"), null,
            listOf(NoteLineEntity(noteId = 10, text = "first"), NoteLineEntity(noteId = 10, text = "far below"))
        )
        rule.setContent { PaperTabsTheme { WidgetSetup(9, isBoard = false, onSave = { _, _, _, _ -> }, load = { many }) } }
        rule.waitFor { rule.onAllNodes(hasText("Note 20")).fetchSemanticsNodes().isNotEmpty() || rule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasSetTextAction())
        rule.onNode(hasSetTextAction()).performTextInput("below cafe")
        rule.waitForIdle()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Caf\u00E9 list"))
        rule.onNodeWithText("Note 20").assertDoesNotExist()
    }

    @Test
    fun aNoteWithOnlyATitleShowsNoMadeUpLine() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        PaperNoteWidgetPrefs.setSelectedNoteId(context, 9, 1L)
        val bare = listOf(BoardRow(NoteEntity(id = 1, title = "Only a title", colorHex = "#F5C6D6"), null, null))
        rule.setContent { PaperTabsTheme { WidgetSetup(9, isBoard = false, onSave = { _, _, _, _ -> }, load = { bare }) } }
        rule.waitFor { rule.onAllNodes(hasText("Only a title")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Fresh fruit").assertDoesNotExist()
    }
}
