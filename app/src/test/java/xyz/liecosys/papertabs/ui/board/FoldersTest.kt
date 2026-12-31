package xyz.liecosys.papertabs.ui.board

import android.database.sqlite.SQLiteFullException
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w360dp-h780dp-xhdpi")
class FoldersTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val repo get() = app.repository
    private lateinit var model: MainBoardViewModel
    private var openedTrash = false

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

    private fun show(dao: NoteDao = app.database.noteDao()) {
        model = stopAtEnd(MainBoardViewModel(NoteRepository(app.database, dao, app)))
        rule.setContent {
            PaperTabsTheme { PaperSheetProvider(pill = true) { MainBoardScreen(model, {}, {}, onOpenTrash = { openedTrash = true }) } }
        }
        rule.waitFor { model.uiState.value.isLoaded }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Open menu").performClick()
        rule.waitForIdle()
    }

    private fun names() = offMain { repo.getAllFoldersOnce() }.map { it.name }
    private fun field() = rule.onNode(hasSetTextAction())
    private fun menuOf(name: String) {
        rule.onNodeWithContentDescription("Options for $name").performClick()
        rule.waitForIdle()
    }

    private fun drag(name: String, by: Float) {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText(name).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
        repeat(20) {
            rule.onRoot().performTouchInput { moveBy(Offset(0f, by / 20)) }
            rule.mainClock.advanceTimeBy(32)
        }
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
    }

    @Test
    fun aFolderCanBeDraggedAndStaysThere() {
        val work = offMain { repo.createFolder("Work") }
        offMain { repo.createFolder("Bills", work) }
        offMain { repo.createFolder("Home") }
        offMain { repo.createFolder("Ideas") }
        show()
        drag("Ideas", -600f)
        rule.waitFor { names().filter { it != "Bills" } == listOf("Ideas", "Work", "Home") }
        rule.waitForIdle()
        val tops = listOf("Ideas", "Work", "Bills", "Home").map { rule.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops.sorted(), tops)
        assertEquals(work, offMain { repo.getAllFoldersOnce() }.first { it.name == "Bills" }.parentId)
    }

    @Test
    fun holdingAFolderStillOpensItsMenuAndTheMenuMovesIt() {
        listOf("One", "Two", "Three").forEach { offMain { repo.createFolder(it) } }
        show()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Three").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Move down").assertDoesNotExist()
        rule.onNodeWithText("Move up").performClick()
        rule.waitFor { names() == listOf("One", "Three", "Two") }
        rule.waitForIdle()
        val actions = rule.onNodeWithText("One").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Move down"), actions.map { it.label })
        rule.runOnIdle { actions.single().action() }
        rule.waitFor { names() == listOf("Three", "One", "Two") }
    }

    @Test
    fun anOrderThatIsNotSavedGoesBack() {
        listOf("One", "Two").forEach { offMain { repo.createFolder(it) } }
        val dao = app.database.noteDao()
        show(object : NoteDao by dao {
            override suspend fun setFolderOrder(folderId: Long, sortOrder: Int) = throw SQLiteFullException()
        })
        menuOf("Two")
        rule.onNodeWithText("Move up").performClick()
        rule.waitFor { PaperSonarController.toasts.value.any { it.message == "Couldn't save the order of the folders" } }
        rule.mainClock.advanceTimeBy(4_000)
        rule.waitForIdle()
        val tops = listOf("One", "Two").map { rule.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops.sorted(), tops)
    }

    @Test
    fun doneMakesTheFolderAndTheSameNameIsRefused() {
        show()
        rule.onNodeWithContentDescription("New folder").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Create").assertIsNotEnabled()
        field().performTextInput("Work")
        field().performImeAction()
        rule.waitFor { names() == listOf("Work") }
        rule.waitForIdle()
        field().assertDoesNotExist()
        rule.onNodeWithContentDescription("New folder").performClick()
        rule.waitForIdle()
        field().performTextInput("work ")
        rule.waitForIdle()
        rule.onNodeWithText("You already have a folder called Work.", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Create").assertIsNotEnabled()
        field().performTextReplacement("Two\nlines")
        rule.waitForIdle()
        rule.onNodeWithText("Create").assertIsEnabled().performClick()
        rule.waitFor { names() == listOf("Work", "Two lines") }
    }

    @Test
    fun renameSelectsTheWholeName() {
        offMain { repo.createFolder("Work") }
        show()
        menuOf("Work")
        rule.onNodeWithText("Rename").performClick()
        rule.waitForIdle()
        assertEquals(TextRange(0, 4), field().fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange))
        field().performTextInput("Office")
        field().performImeAction()
        rule.waitFor { names() == listOf("Office") }
    }

    @Test
    fun aFolderThatIsNotSavedKeepsTheTypedName() {
        val dao = app.database.noteDao()
        var isFull = true
        show(object : NoteDao by dao {
            override suspend fun updateFolderName(folderId: Long, encryptedName: String) {
                if (isFull) throw SQLiteFullException()
                dao.updateFolderName(folderId, encryptedName)
            }
        })
        rule.onNodeWithContentDescription("New folder").performClick()
        rule.waitForIdle()
        field().performTextInput("Work")
        rule.onNodeWithText("Create").performClick()
        rule.waitFor { PaperSonarController.toasts.value.any { it.message == "Couldn't save the folder. Try again." } }
        rule.waitForIdle()
        assertEquals("Work", field().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text)
        assertEquals(emptyList<String>(), names())
        isFull = false
        rule.onNodeWithText("Create").performClick()
        rule.waitFor { names() == listOf("Work") }
    }

    @Test
    fun aFailedDeleteChangesNothing() {
        val work = offMain { repo.createFolder("Work") }
        val id = offMain { repo.createNewNote(work) }
        val dao = app.database.noteDao()
        show(object : NoteDao by dao {
            override suspend fun deleteFoldersByIds(folderIds: List<Long>) = throw SQLiteFullException()
        })
        rule.runOnIdle { model.trashFolder(work, NotesGo.ToTrash) }
        rule.waitFor { PaperSonarController.toasts.value.any { it.message == "Couldn't delete the folder. Nothing was changed." } }
        val note = offMain { dao.getNote(id) }!!
        assertEquals(work, note.folderId)
        assertNull(note.deletedAt)
        assertNull(note.trashedFolderName)
    }

    @Test
    fun anEmptyFolderAsksAShortQuestion() {
        offMain { repo.createFolder("Work") }
        show()
        menuOf("Work")
        rule.onNodeWithText("Delete").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("It's empty.").assertExists()
        rule.onNodeWithText("Keep the notes, without a folder").assertDoesNotExist()
        rule.onNodeWithText("Delete").performClick()
        rule.waitFor { names().isEmpty() }
    }

    @Test
    fun trashIsInTheMenuWithItsCount() {
        val id = offMain { repo.createNewNote() }
        offMain { repo.moveToTrash(id) }
        show()
        rule.waitFor { model.uiState.value.trashedNotes.size == 1 }
        rule.waitForIdle()
        rule.onNodeWithText("Trash").performClick()
        rule.waitForIdle()
        assertEquals(true, openedTrash)
        val starts = listOf("All notes", "No folder", "Reminders & timers", "Trash")
            .map { rule.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x }
        assertEquals(1, starts.distinct().size)
    }
}
