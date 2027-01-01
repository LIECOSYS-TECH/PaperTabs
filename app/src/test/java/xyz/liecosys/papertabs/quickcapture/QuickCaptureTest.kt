package xyz.liecosys.papertabs.quickcapture

import android.net.Uri
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.addLines
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.createNoteFromQuickCaptureLines
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.TextFile
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuickCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private var isLocked = false
    private var isReady = true
    private var failures = 0
    private var savedNotes = 0
    private var isGone = false

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @After
    fun forget() {
        AppSettings.quickFolder.set(app, null)
        AppSettings.setAppLockEnabled(app, false)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private var sharedFile = TextFile("list.txt", "one\r\ntwo\r\nthree")

    private fun model(incoming: Incoming? = null): QuickCaptureViewModel {
        waitForVault(app)
        return stopAtEnd(QuickCaptureViewModel(
            repository = app.repository,
            appScope = app.appScope,
            text = app::getString,
            isVaultReady = { isReady },
            isAppLocked = { isLocked },
            readFile = { Result.success(sharedFile) },
            onSaveFailed = { failures++ },
            onSaved = { savedNotes++ },
            rememberFolder = { AppSettings.quickFolder.set(app, it) }
        )).also {
            it.open(incoming)
        }
    }

    private fun texts(model: QuickCaptureViewModel) = model.state.value.lines.map { it.text }
    private fun type(model: QuickCaptureViewModel, text: String) =
        model.updateLineText(model.state.value.lines.last().clientKey, text)
    private fun draft() = offMain { app.repository.drafts.latest(null) }?.draft

    private fun keepDraft(model: QuickCaptureViewModel, text: String) {
        model.store()
        waitUntil("draft $text") { draft()?.lines?.last()?.text == text }
    }

    private fun show(model: QuickCaptureViewModel) {
        rule.setContent {
            PaperTabsTheme { PaperSheetProvider { QuickCaptureScreen(model, onOpenOtherDraft = {}, onGone = { isGone = true }) } }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    @Test
    fun whatWasSharedGoesIntoANoteThatIsThere() {
        fun line(text: String) = listOf(QuickCaptureLineInput(text, NoteLineEntity.TYPE_TEXT))
        offMain {
            listOf("Shopping" to "Milk", "Trip" to "Passport").forEach { (title, text) ->
                app.repository.createNoteFromQuickCaptureLines(title, line(text), "#CBE1F5", null)
            }
        }
        val model = model(Incoming(text = "- [ ] Coffee beans\n- [ ] Bread"))
        waitUntil("text") { model.state.value.lines.size == 2 }
        show(model)
        rule.onNodeWithText("Add to a note").performClick()
        waitUntil("list") {
            rule.mainClock.advanceTimeBy(100)
            rule.onAllNodesWithText("Shopping").fetchSemanticsNodes().isNotEmpty()
        }
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithText("Shopping").performClick()
        waitUntil("added") {
            offMain { app.repository.getAllNotesOnce() }.any { note ->
                note.note.title == "Shopping" && note.sortedLines().map { it.text } == listOf("Milk", "Coffee beans", "Bread")
            }
        }
        assertEquals(2, offMain { app.repository.getActiveNoteCountOnce() })
    }

    @Test
    fun aNoteInTheTrashTakesNothingFromOutside() {
        val id = offMain { app.repository.createNewNote().also { app.repository.moveToTrash(it) } }
        assertFalse(offMain { app.repository.addLines(id, "", listOf(QuickCaptureLineInput("more", NoteLineEntity.TYPE_TEXT))) })
    }


    @Test
    fun aNewCardHasTheCursorAndEnterMakesASecondBox() {
        val model = model()
        show(model)
        rule.onNode(hasSetTextAction() and isFocused()).assertExists()
        rule.onNodeWithContentDescription("Checklist").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("milk")
        rule.onNode(hasSetTextAction() and hasText("milk")).performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("milk", ""), texts(model))
        assertTrue(model.state.value.lines.all { it.lineType == NoteLineEntity.TYPE_CHECKBOX })
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("eggs")
        rule.waitForIdle()
        assertEquals(listOf("milk", "eggs"), texts(model))
    }

    @Test
    fun nextInTheTitleGoesToTheFirstLine() {
        val model = model()
        show(model)
        type(model, "body")
        rule.waitForIdle()
        val title = rule.onAllNodes(hasSetTextAction())[0]
        title.performClick()
        title.performTextInput("Shopping")
        title.performImeAction()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasText("body")).assertIsFocused()
    }

    @Test
    fun everyLineWithBreaksIsSplitAndPlainPutsThemTogetherAgain() {
        val model = model()
        type(model, "milk\neggs\nbread")
        model.setListMode(NoteLineEntity.TYPE_CHECKBOX)
        assertEquals(listOf("milk", "eggs", "bread"), texts(model))
        assertTrue(model.state.value.lines.all { it.lineType == NoteLineEntity.TYPE_CHECKBOX })
        model.setListMode(NoteLineEntity.TYPE_NUMBER)
        assertEquals(listOf("milk", "eggs", "bread"), texts(model))
        model.setListMode(NoteLineEntity.TYPE_TEXT)
        assertEquals(listOf("milk\neggs\nbread"), texts(model))
    }

    @Test
    fun aDraftIsThereAgainAndDiscardRemovesIt() {
        val first = model()
        first.updateTitle("Title")
        type(first, "draft")
        keepDraft(first, "draft")
        val second = model()
        waitUntil("draft shown") { texts(second) == listOf("draft") }
        assertEquals("Title", second.state.value.title)
        second.discard()
        assertTrue(second.state.value.isClosed)
        waitUntil("draft gone") { draft() == null }
    }

    @Test
    fun aDraftIsEncryptedInTheDatabase() {
        val model = model()
        type(model, "secret words")
        keepDraft(model, "secret words")
        val stored = app.database.openHelper.readableDatabase.query("SELECT text FROM quick_capture_draft").use {
            it.moveToFirst()
            it.getString(0)
        }
        assertTrue(stored.startsWith("PTV3:"))
        assertFalse("secret" in stored)
    }

    @Test
    fun anOldDraftNeverShowsWhileTheAppIsLocked() {
        val first = model()
        type(first, "private")
        keepDraft(first, "private")
        isLocked = true
        val second = model()
        waitUntil("offer") { second.state.value.hasOtherDraft }
        assertEquals(listOf(""), texts(second))
        type(second, "new one")
        second.openOtherDraft()
        waitUntil("opened") { texts(second) == listOf("private") }
        assertTrue(second.state.value.hasOtherDraft)
        second.openOtherDraft()
        waitUntil("swapped back") { texts(second) == listOf("new one") }
    }

    @Test
    fun somethingNewAsksAndKeepBothSavesTheDraft() {
        val model = model()
        type(model, "my draft")
        model.open(Incoming("Subject", "shared\ntext"))
        waitUntil("question") { model.state.value.arrived != null }
        assertEquals(listOf("my draft"), texts(model))
        model.keepBoth()
        waitUntil("new text shown") { texts(model) == listOf("shared\ntext") }
        assertEquals("Subject", model.state.value.title)
        waitUntil("note saved") {
            offMain { app.repository.getAllNotesOnce() }.any { note -> note.lines.any { it.text == "my draft" } }
        }
    }

    @Test
    fun keepAndReplaceDoWhatTheySay() {
        val model = model()
        type(model, "my draft")
        model.open(Incoming(text = "shared"))
        waitUntil("question") { model.state.value.arrived != null }
        model.keepDraft()
        assertEquals(listOf("my draft"), texts(model))
        model.open(Incoming(text = "shared"))
        waitUntil("question again") { model.state.value.arrived != null }
        model.replaceDraft()
        waitUntil("replaced") { texts(model) == listOf("shared") }
        assertEquals(0, offMain { app.repository.getActiveNoteCountOnce() })
    }

    @Test
    fun aSharedFileArrivesAsOneBlockAndIsSavedAsOne() {
        val model = model(Incoming(file = Uri.parse("content://files/list.txt")))
        waitUntil("file") { texts(model) == listOf("one\ntwo\nthree") }
        assertEquals("list", model.state.value.title)
        model.save()
        waitUntil("closed") { model.state.value.isClosed }
        waitUntil("saved") { offMain { app.repository.getActiveNoteCountOnce() } == 1 }
        assertEquals(listOf("one\ntwo\nthree"), offMain { app.repository.getAllNotesOnce() }.single().lines.map { it.text })
        waitUntil("draft gone") { draft() == null }
        assertEquals(0, failures)
    }

    @Test
    fun aSharedMarkdownFileKeepsItsTitleAndBoxes() {
        sharedFile = TextFile("list.md", "# Shopping\n\n- [x] Milk\n- [ ] Bread\n")
        val model = model(Incoming(file = Uri.parse("content://files/list.md")))
        waitUntil("file") { texts(model) == listOf("Milk", "Bread") }
        assertEquals("Shopping", model.state.value.title)
        assertEquals(listOf(true, false), model.state.value.lines.map { it.isChecked })
        assertTrue(model.state.value.lines.all { it.lineType == NoteLineEntity.TYPE_CHECKBOX })
    }

    @Test
    fun aSaveThatCannotStartKeepsTheTextOpen() {
        val model = model()
        type(model, "keep me")
        isReady = false
        model.save()
        waitUntil("error") { model.state.value.error != null }
        assertFalse(model.state.value.isClosed)
        assertFalse(model.state.value.isSaving)
        assertEquals(listOf("keep me"), texts(model))
    }

    @Test
    fun aNoteThatFailsToSaveStaysADraft() {
        val model = model()
        type(model, "keep me")
        keepDraft(model, "keep me")
        app.database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER no_notes BEFORE INSERT ON notes BEGIN SELECT RAISE(ABORT, 'full'); END"
        )
        model.save()
        waitUntil("notice") { failures == 1 }
        assertTrue(model.state.value.isClosed)
        assertNotNull(draft())
        app.database.openHelper.writableDatabase.execSQL("DROP TRIGGER no_notes")
        assertNull(model.state.value.error)
    }

    @Test
    fun aMarkMakesAListATapWritesOnAndCtrlEnterSaves() {
        val model = model()
        show(model)
        fun typing() = rule.onNode(hasSetTextAction() and isFocused())
        typing().performTextInput("-")
        typing().performTextInput(" ")
        rule.waitForIdle()
        assertEquals(listOf(NoteLineEntity.TYPE_BULLET), model.state.value.lines.map { it.lineType })
        typing().performKeyInput { pressKey(Key.Backspace) }
        rule.waitForIdle()
        assertEquals("- ", texts(model).single())
        typing().performTextInput("milk")
        rule.waitForIdle()
        model.writeAtTheEnd()
        rule.waitForIdle()
        assertEquals(listOf("- milk"), texts(model))
        typing().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Enter) } }
        waitUntil("saved") { offMain { app.repository.getActiveNoteCountOnce() } == 1 }
    }

    @Test
    fun anEmptyNoteStaysOpenAndSaysWhy() {
        val model = model()
        show(model)
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Write something first").assertExists()
        assertFalse(model.state.value.isClosed)
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("a")
        rule.waitForIdle()
        assertNull(model.state.value.error)
    }

    @Test
    fun savingSlidesOutSaysSoAndPutsTheNoteInTheChosenFolder() {
        val model = model()
        val work = offMain { app.repository.createFolder("Work") }
        show(model)
        rule.onNodeWithContentDescription("Folder: No folder").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Work").performClick()
        rule.waitFor { AppSettings.quickFolder.value == work }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Folder: Work").assertExists()
        type(model, "milk")
        rule.waitForIdle()
        rule.onNodeWithText("Save").performClick()
        waitUntil("saved") { savedNotes == 1 }
        rule.waitFor { isGone }
        rule.onNodeWithText("Save").assertDoesNotExist()
        assertEquals(work, offMain { app.repository.getAllNotesOnce() }.single().note.folderId)
    }

    @Test
    fun aDeletedFolderMeansNoFolderAndAppLockHidesTheName() {
        val model = model()
        val work = offMain { app.repository.createFolder("Work") }
        AppSettings.quickFolder.set(app, work)
        AppLockSession.hide()
        AppSettings.setAppLockEnabled(app, true)
        AppLockSession.hide()
        show(model)
        rule.onNodeWithContentDescription("Folder: Last folder").assertExists()
        rule.onNodeWithText("Work").assertDoesNotExist()
        AppSettings.quickFolder.set(app, 999L)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Folder: No folder").assertExists()
        type(model, "milk")
        model.save()
        waitUntil("saved") { savedNotes == 1 }
        assertNull(offMain { app.repository.getAllNotesOnce() }.single().note.folderId)
    }

    @Test
    fun somethingSharedRightAfterSavingStartsANewCard() {
        val model = model()
        type(model, "first")
        model.save()
        waitUntil("closed") { model.state.value.isClosed }
        model.open(Incoming("", "second"))
        waitUntil("open again") { !model.state.value.isClosed && texts(model) == listOf("second") }
        waitUntil("first is saved") { savedNotes == 1 }
        model.save()
        waitUntil("second is saved") { savedNotes == 2 }
        assertEquals(
            setOf("first", "second"),
            offMain { app.repository.getAllNotesOnce() }.map { it.lines.first { line -> line.text.isNotEmpty() }.text }.toSet()
        )
        assertEquals(0, failures)
    }

    @Test
    fun moreLinesThanANoteHoldsAreRefused() {
        val model = model()
        type(model, "kept")
        model.updateTitle((0..xyz.liecosys.papertabs.data.TextLimits.LINES + 1).joinToString("\n") { "$it" })
        assertEquals(listOf("kept"), texts(model))
        assertNotNull(model.state.value.error)
    }

    @Test
    fun aSharedListArrivesAsLinesAndPlainTextStaysTogether() {
        val model = model(Incoming(text = "Shopping\nfor Friday\n\n- milk\n[x] eggs\n1. bread\n2. rice\nThanks"))
        waitUntil("list") { model.state.value.lines.size == 6 }
        assertEquals(listOf("Shopping\nfor Friday", "milk", "eggs", "bread", "rice", "Thanks"), texts(model))
        assertEquals(
            listOf("TEXT", "BULLET", "CHECKBOX", "NUMBER", "NUMBER", "TEXT").joinToString(),
            model.state.value.lines.joinToString {
                when (it.lineType) {
                    NoteLineEntity.TYPE_TEXT -> "TEXT"
                    NoteLineEntity.TYPE_BULLET -> "BULLET"
                    NoteLineEntity.TYPE_CHECKBOX -> "CHECKBOX"
                    else -> "NUMBER"
                }
            }
        )
        assertEquals(listOf("eggs"), model.state.value.lines.filter { it.isChecked }.map { it.text })
        assertEquals(1, sharedLines("one\ntwo\nthree").size)
        assertEquals(listOf("milk" to false, "eggs" to true), sharedLines("[] milk\n[X] eggs").map { it.text to it.isChecked })
    }
}
