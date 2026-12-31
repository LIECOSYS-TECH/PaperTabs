package xyz.liecosys.papertabs.widget

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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
                WidgetSetup(9, isBoard = false, onSave = { id, alpha, theme -> saved = Triple(id, alpha, theme) }, load = { notes })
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
}
