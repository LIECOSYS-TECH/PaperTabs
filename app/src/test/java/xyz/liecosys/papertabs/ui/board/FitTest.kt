package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FitTest {
    @get:Rule
    val rule = createComposeRule()

    private val now = System.currentTimeMillis()
    private fun card(note: NoteEntity, lines: Int) = rule.setContent {
        PaperTabsTheme {
            Box(Modifier.width(158.dp)) {
                PaperNoteCard(
                    noteWithLines = NoteWithLines(
                        note,
                        List(lines) {
                            NoteLineEntity(
                                id = it + 1L,
                                noteId = 1,
                                text = "Line $it of a long note",
                                isChecklist = true,
                                lineType = NoteLineEntity.TYPE_CHECKBOX,
                                lineOrder = it
                            )
                        }
                    ),
                    isDragging = false,
                    onClick = {}
                )
            }
        }
    }

    @Test
    fun aLongNoteStillShowsEveryBadge() {
        card(
            NoteEntity(id = 1, title = "Long", colorHex = "#CBE1F5", reminderAt = now + 200_000_000, destructAt = now + 300_000_000),
            lines = 30
        )
        val width = rule.onRoot().getBoundsInRoot().right
        listOf(
            rule.onNodeWithContentDescription("Self-destruct timer", useUnmergedTree = true),
            rule.onNodeWithContentDescription("Reminder", useUnmergedTree = true),
            rule.onNodeWithText("0/30 done", useUnmergedTree = true)
        )
            .forEach {
                it.assertIsDisplayed()
                assertTrue(it.getBoundsInRoot().right <= width)
            }
    }

    @Test
    fun aLockedNoteShowsThatItHasATimer() {
        card(NoteEntity(id = 1, title = "Secret", colorHex = "#CBE1F5", isLocked = true, destructAt = now + 300_000_000), lines = 0)
        rule.onNodeWithContentDescription("Self-destruct timer").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi", fontScale = 2f)
    fun aTallSheetScrollsAndKeepsItsButtons() {
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    PaperAlertDialog(
                        onDismissRequest = {},
                        title = { Text("Title") },
                        text = { Column { repeat(30) { Text("Row $it") } } },
                        confirmButton = { Text("Confirm") },
                        dismissButton = { Text("Cancel") }
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Confirm").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Row 29").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Confirm").assertIsDisplayed()
    }

    @Test
    fun fifteenFoldersLeaveCancelInReach() {
        var moved: Long? = null
        val folders = List(15) { FolderEntity(id = it + 1L, name = "Folder $it", sortOrder = it) } +
            FolderEntity(id = 99, name = "Inside zero", parentId = 1)
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider { MoveToFolderSheet(folders, CurrentFolder(null), { id, _ -> moved = id }, {}, {}) }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Inside zero").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(99L, moved) }
    }

    @Test
    fun subfoldersFollowTheirOwnParent() {
        val folders = listOf(
            FolderEntity(id = 1, name = "a"),
            FolderEntity(id = 2, name = "b"),
            FolderEntity(id = 3, name = "in a", parentId = 1),
            FolderEntity(id = 4, name = "lost", parentId = 77)
        )
        assertEquals(listOf("a", "in a", "b", "lost"), folderRows(folders).map { it.folder.name })
    }
}
