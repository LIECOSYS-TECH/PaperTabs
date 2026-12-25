package xyz.liecosys.papertabs.quickcapture

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.job
import android.net.Uri
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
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
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.TextFile
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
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

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    private val models = mutableListOf<QuickCaptureViewModel>()

    @After
    fun forget() {
        val work = models.map { it.viewModelScope.coroutineContext.job }
        work.forEach { it.cancel() }
        waitUntil("models stopped") { work.all { it.isCompleted } }
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun model(incoming: Incoming? = null): QuickCaptureViewModel {
        waitForVault(app)
        return QuickCaptureViewModel(
            repository = app.repository,
            appScope = app.appScope,
            text = app::getString,
            isVaultReady = { isReady },
            isAppLocked = { isLocked },
            readFile = { Result.success(TextFile("list.txt", "one\r\ntwo\r\nthree")) },
            onSaveFailed = { failures++ }
        ).also {
            models += it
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
            PaperTabsTheme { PaperSheetProvider { QuickCaptureScreen(model, onOpenOtherDraft = {}) } }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    @Test
    fun aNewCardHasTheCursorAndEnterMakesASecondBox() {
        val model = model()
        show(model)
        rule.onNode(hasSetTextAction() and isFocused()).assertExists()
        rule.onNodeWithText("Plain").performClick()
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
        model.cycleListMode()
        assertEquals(listOf("milk", "eggs", "bread"), texts(model))
        assertTrue(model.state.value.lines.all { it.lineType == NoteLineEntity.TYPE_CHECKBOX })
        repeat(3) { model.cycleListMode() }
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
}
