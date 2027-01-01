package xyz.liecosys.papertabs.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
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
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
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
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w360dp-h780dp-xhdpi")
class BoardFindTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private lateinit var model: MainBoardViewModel
    private var opened: Long? = null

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

    private fun note(title: String, folder: Long? = null, lines: List<String> = listOf("text")): Long = offMain {
        val id = app.repository.createNewNote()
        app.repository.saveNote(
            id,
            title,
            "#CBE1F5",
            lines.mapIndexed { index, line -> NoteLineEntity(noteId = id, text = line, lineOrder = index) }
        )
        if (folder != null) app.repository.setNoteFolder(id, folder)
        id
    }

    private fun show(notes: Int) {
        model = stopAtEnd(MainBoardViewModel(app.repository))
        rule.setContent { PaperTabsTheme { PaperSheetProvider(pill = true) { MainBoardScreen(model, { opened = it }, {}) } } }
        rule.waitFor(20_000) { model.uiState.value.isLoaded && model.uiState.value.notes.size == notes }
        rule.waitForIdle()
    }

    private fun openFolder(name: String) {
        rule.onNodeWithContentDescription("Open menu").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText(name).filter(hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun search(text: String) {
        rule.onNodeWithText("Search", substring = true).performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput(text)
        rule.waitFor { model.searchHits.value.query == text }
        rule.waitForIdle()
    }

    @Test
    fun searchSaysWhereItLooksAndCanLookEverywhere() {
        val work = offMain { app.repository.createFolder("Work") }
        note("Invoice")
        note("Plan", work)
        show(2)
        openFolder("Work")
        rule.onNodeWithText("Search in Work").assertExists()
        search("invoice")
        rule.onNodeWithText("Nothing in Work for \u201Cinvoice\u201D").assertExists()
        rule.onNodeWithText("Search all notes").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("1 match").assertExists()
        rule.onNodeWithText("Invoice", substring = true).assertExists()
    }

    @Test
    fun anEmptyFolderOffersANoteThatGoesIntoIt() {
        val work = offMain { app.repository.createFolder("Work") }
        note("Elsewhere")
        show(1)
        openFolder("Work")
        rule.onNodeWithText("This folder is empty").assertExists()
        rule.onNodeWithText("New note").performClick()
        rule.waitFor(20_000) { opened != null }
        assertEquals(work, offMain { app.repository.getNoteRow(opened!!) }?.folderId)
    }

    @Test
    fun aFoundLineIsShownEvenIfItIsTheTwelfth() {
        note("List", lines = List(20) { if (it == 11 || it == 19) "needle $it" else "hay $it" })
        show(1)
        search("needle")
        rule.onNodeWithText("needle 11", substring = true).assertExists()
        rule.onNodeWithText("1 more match", substring = true).assertExists()
    }

    @Test
    fun aNewNoteFitsTheColourThatIsShown() {
        note("Blue")
        show(1)
        rule.onNodeWithContentDescription("More options").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Sort and filter").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Yellow").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Checklists").performClick()
        rule.waitForIdle()
        rule.runOnIdle { PaperSonarController.dismiss() }
        rule.onNodeWithText("No notes match this filter").assertExists()
        rule.onRoot().performTouchInput { click(Offset(40f, height * 0.7f)) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("New note").performClick()
        rule.waitFor(20_000) { opened != null }
        val made = offMain { app.repository.getNoteWithLines(opened!!) }!!
        assertEquals("#F6F2B8", made.note.colorHex)
        assertTrue(made.lines.single().isChecklist)
    }

    @Test
    fun aSelectionThatBeganWithAHoldEndsWithTheLastNote() {
        note("Only")
        show(1)
        rule.onNodeWithText("Only", substring = true).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertExists()
        rule.onNodeWithText("Only", substring = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("0 selected").assertDoesNotExist()
        rule.onNodeWithText("Search notes").assertExists()
    }

    @Test
    fun holdingTheCornerOffersManual() {
        note("One")
        note("Two")
        AppSettings.setBoardSort(app, "TITLE_AZ")
        show(2)
        rule.onNodeWithText("Two", substring = true).performTouchInput { longClick(percentOffset(0.95f, 0.08f)) }
        rule.waitForIdle()
        rule.onNodeWithText("Switch to Manual to reorder").assertExists()
        rule.runOnIdle { PaperSonarController.toasts.value.first().onAction!!() }
        assertEquals("MANUAL", AppSettings.boardSort.value)
    }

    @Test
    fun orderInAFolderLeavesTheOthersAlone() {
        val work = offMain { app.repository.createFolder("Work") }
        val ids = listOf("a" to null, "b" to work, "c" to null, "d" to work, "e" to null).map { (title, folder) -> note(title, folder) }
        AppSettings.setBoardSort(app, "MANUAL")
        show(5)
        fun stored() = offMain { app.database.noteDao().getAllNotesWithLinesOnce() }.map { it.note.id }
        val before = stored()
        assertEquals(ids.reversed(), before)
        val inWork = before.filter { it == ids[1] || it == ids[3] }
        rule.runOnIdle {
            model.moveNoteInDrag(inWork[1], inWork[0])
            model.commitDragOrder(inWork)
        }
        rule.waitFor(20_000) { stored() != before }
        val after = stored()
        assertEquals(inWork.reversed(), after.filter { it in inWork })
        assertEquals(
            before.indices.filter { before[it] !in inWork }.map { before[it] },
            before.indices.filter { before[it] !in inWork }.map { after[it] }
        )
    }

    @Test
    fun onlyWordsAndTicksCountAsAnEdit() {
        val id = note("Old", lines = listOf("one", "two"))
        val dao = app.database.noteDao()
        fun edited() = offMain { dao.getUpdatedAt(id) }!!
        offMain { dao.touchNoteUpdated(id, 1_000) }
        val lines = offMain { app.repository.getNoteWithLines(id) }!!.sortedLines()
        offMain { app.repository.saveNote(id, "Old", "#F6F2B8", lines) }
        offMain { app.repository.bulkUpdateColor(listOf(id), "#F5C6D6") }
        offMain { app.repository.setPinned(id, true) }
        assertEquals(1_000L, edited())
        offMain { app.repository.saveNote(id, "Old", "#F6F2B8", lines.map { it.copy(isChecked = true) }) }
        assertNotEquals(1_000L, edited())
    }

    private fun shown() = rule.runOnIdle { model.uiState.value.notes.inOrderOf(BoardSortMode.NEWEST, true).map { it.note.id } }

    @Test
    fun aNoteCanBeDraggedInLastEditedAndStaysUntilItIsEdited() {
        val ids = List(6) { note("Note $it") }
        val dao = app.database.noteDao()
        offMain { ids.forEachIndexed { index, id -> dao.touchNoteUpdated(id, 1_000L * (index + 1)) } }
        show(6)
        val before = shown()
        assertEquals(ids.reversed(), before)
        val own = offMain { dao.getAllNotesWithLinesOnce() }.map { it.note.id }
        val handle = rule.onAllNodesWithContentDescription("Drag to reorder", useUnmergedTree = true)[0]
        rule.mainClock.autoAdvance = false
        handle.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
        repeat(20) {
            rule.onRoot().performTouchInput { moveBy(Offset(0f, 14f)) }
            rule.mainClock.advanceTimeBy(32)
        }
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitFor { model.placing.value == null && shown() != before }
        val after = shown()
        assertNotEquals(before.first(), after.first())
        assertEquals(before - before.first(), after - before.first())
        assertEquals(own, offMain { dao.getAllNotesWithLinesOnce() }.map { it.note.id })
        val lines = offMain { app.repository.getNoteWithLines(ids[0]) }!!.sortedLines()
        offMain { app.repository.saveNote(ids[0], "Changed", "#CBE1F5", lines) }
        rule.waitFor { shown().first() == ids[0] }
        assertEquals(after - ids[0], shown() - ids[0])
        offMain {
            app.repository.saveNote(before.first(), "Note 5", "#F5C6D6", app.repository.getNoteWithLines(before.first())!!.sortedLines())
        }
        rule.waitForIdle()
        assertEquals(after - ids[0], shown() - ids[0])
    }

    private fun trash(title: String) {
        rule.onNodeWithText(title, substring = true).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNode(hasText("Trash") and SemanticsMatcher("is on screen") { it.positionInRoot.x >= 0f }).performClick()
        rule.waitForIdle()
    }

    private fun pill() = rule.runOnIdle { PaperSonarController.toasts.value.filter { !it.leaving } }

    @Test
    fun onePillNamesEachDeletedNoteAndBringsThemBackOneByOne() {
        listOf("Milk", "Eggs", "Bread").forEach { note(it) }
        show(3)
        listOf("Milk", "Eggs", "Bread").forEachIndexed { index, title ->
            trash(title)
            val pill = pill().single()
            assertEquals("\u201C$title\u201D moved to Trash", pill.message)
            assertEquals(8_000L + index * 4_000L, pill.durationMs)
        }
        listOf("Bread", "Eggs", "Milk").forEachIndexed { index, title ->
            assertEquals("\u201C$title\u201D moved to Trash", pill().single().message)
            rule.onNodeWithText("Undo").performClick()
            rule.waitFor { model.uiState.value.notes.size == index + 1 }
        }
        rule.waitForIdle()
        assertTrue(pill().isEmpty())
    }

    @Test
    fun theNameInThePillIsForgottenWhenTheAppIsLeft() {
        note("Secret")
        note("Other")
        show(2)
        trash("Secret")
        assertEquals(1, pill().size)
        rule.runOnIdle { AppLockSession.hide() }
        assertTrue(PaperSonarController.toasts.value.isEmpty())
    }

    @Test
    fun wordsInAnyOrderFindTheNoteAndGoWithIt() {
        val id = note("Weekend", lines = listOf("Book the train"))
        note("Other")
        show(2)
        search("train weekend")
        rule.onNodeWithText("1 match").assertExists()
        rule.onNodeWithText("Weekend", substring = true).performClick()
        rule.waitForIdle()
        assertEquals(id, opened)
        assertEquals("train weekend", model.takeFound(id))
        assertEquals(null, model.takeFound(id))
    }

    private fun list(title: String, vararg boxes: String): Long = offMain {
        val id = app.repository.createNewNote()
        app.repository.saveNote(
            id,
            title,
            "#CBE1F5",
            boxes.mapIndexed { index, text ->
                NoteLineEntity(noteId = id, text = text, isChecklist = true, lineType = NoteLineEntity.TYPE_CHECKBOX, lineOrder = index)
            }
        )
        id
    }

    private fun ticked(id: Long) = offMain { app.repository.getNoteWithLines(id) }!!.sortedLines().filter { it.isChecked }.map { it.text }

    private fun boxBeside(text: String): Offset =
        rule.onNodeWithContentDescription("$text, ", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            .let { Offset(it.left - 26f, it.center.y) }

    @Test
    fun aTapOnABoxTicksItAndStaysOnTheBoard() {
        val shopping = list("Shopping", "Milk", "Bread")
        note("Newer")
        show(2)
        val order = shown()
        val box = boxBeside("Bread")
        rule.onRoot().performTouchInput { click(box) }
        rule.waitFor { ticked(shopping) == listOf("Bread") }
        rule.waitForIdle()
        assertEquals(null, opened)
        assertEquals(order, shown())
        rule.onNodeWithText("Ticked").assertExists()
        rule.runOnIdle { PaperSonarController.toasts.value.first { it.message == "Ticked" }.onAction!!() }
        rule.waitFor { ticked(shopping).isEmpty() }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val text = boxBeside("Milk") + Offset(110f, 0f)
        rule.onRoot().performTouchInput { click(text) }
        rule.waitForIdle()
        assertEquals(shopping, opened)
    }

    @Test
    fun boxesOnTheBoardCanBeSwitchedOffAndRestWhileSelecting() {
        val shopping = list("Shopping", "Milk", "Bread")
        show(1)
        val box = boxBeside("Milk")
        rule.onRoot().performTouchInput { longClick(box) }
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertExists()
        rule.onRoot().performTouchInput { click(boxBeside("Milk")) }
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertDoesNotExist()
        AppSettings.ticksOnBoard.set(app, false)
        try {
            rule.waitForIdle()
            rule.onRoot().performTouchInput { click(boxBeside("Milk")) }
            rule.waitForIdle()
            assertEquals(shopping, opened)
            assertEquals(emptyList<String>(), ticked(shopping))
        } finally {
            AppSettings.ticksOnBoard.set(app, true)
        }
    }

    @Test
    fun aTapBesideTheBoxesNeverTicks() {
        val long = list("Shopping", *Array(12) { "Thing $it" })
        show(1)
        val first = boxBeside("Thing 0")
        rule.onRoot().performTouchInput { click(first - Offset(0f, 30f)) }
        rule.waitForIdle()
        assertEquals(long, opened)
        val badge = rule.onNodeWithText("0/12 done", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        listOf(badge.topLeft, badge.centerLeft, badge.center).forEach { place ->
            opened = null
            rule.mainClock.advanceTimeBy(1_000)
            rule.onRoot().performTouchInput { click(place + Offset(4f, 2f)) }
            rule.waitForIdle()
            assertEquals(long, opened)
        }
        assertEquals(emptyList<String>(), ticked(long))
    }
}
