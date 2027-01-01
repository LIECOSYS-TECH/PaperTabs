package xyz.liecosys.papertabs

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.widget.openAppIntent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi-keysexposed-qwerty")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShortcutTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() = waitForVault(app)

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun has(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun isNoteOpen() = rule.onAllNodesWithContentDescription("Line type").fetchSemanticsNodes().isNotEmpty()

    private fun ActivityScenario<MainActivity>.press(code: Int, meta: Int = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON) {
        onActivity { activity ->
            val now = SystemClock.uptimeMillis()
            listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { activity.dispatchKeyEvent(KeyEvent(now, now, it, code, 0, meta)) }
        }
        rule.waitForIdle()
    }

    private fun typing() = rule.onNode(hasSetTextAction() and isFocused())

    @Test
    fun theKeyboardMakesANoteSearchesAndGoesBack() {
        offMain { app.repository.createNewNote().also { app.repository.saveNote(it, "Note", "#F6F2B8", emptyList()) } }
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            rule.waitFor { has("Search notes") }
            rule.waitForIdle()
            screen.press(KeyEvent.KEYCODE_F)
            typing().performTextInput("milk")
            rule.waitForIdle()
            screen.press(KeyEvent.KEYCODE_ESCAPE, meta = 0)
            typing().assertDoesNotExist()
            screen.press(KeyEvent.KEYCODE_N)
            rule.waitFor { isNoteOpen() }
            screen.press(KeyEvent.KEYCODE_N)
            rule.mainClock.advanceTimeBy(1_000)
            screen.press(KeyEvent.KEYCODE_ESCAPE, meta = 0)
            rule.waitFor { !isNoteOpen() }
        }
    }

    @Test
    fun ctrlEnterPressesTheMainButtonOfASheet() {
        offMain { app.repository.createNewNote().also { app.repository.saveNote(it, "Note", "#F6F2B8", emptyList()) } }
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            rule.waitFor { has("Search notes") }
            rule.waitForIdle()
            rule.onNodeWithContentDescription("Open menu").performClick()
            rule.waitForIdle()
            rule.onNodeWithContentDescription("New folder").performClick()
            rule.waitForIdle()
            screen.press(KeyEvent.KEYCODE_ENTER)
            assertEquals(0, offMain { app.repository.getAllFoldersOnce() }.size)
            typing().performTextInput("Work")
            rule.waitForIdle()
            screen.press(KeyEvent.KEYCODE_ENTER)
            rule.waitFor { offMain { app.repository.getAllFoldersOnce() }.map { it.name } == listOf("Work") }
        }
    }

    @Test
    fun tabAndEnterOpenANote() {
        offMain { app.repository.createNewNote().also { app.repository.saveNote(it, "Note", "#F6F2B8", emptyList()) } }
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            rule.waitFor { has("Note") }
            rule.waitForIdle()
            InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
            screen.onActivity { it.window.decorView.requestFocus(View.FOCUS_FORWARD) }
            var steps = 0
            while (!isOnCard() && steps++ < 20) screen.press(KeyEvent.KEYCODE_TAB, meta = 0)
            assertTrue(isOnCard())
            screen.press(KeyEvent.KEYCODE_ENTER, meta = 0)
            rule.waitFor { isNoteOpen() }
        }
    }

    private fun isOnCard() = rule.onAllNodes(hasText("Note") and isFocused()).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun ctrlFInANoteFindsInTheNote() {
        val id = offMain {
            app.repository.createNewNote().also {
                app.repository.saveNote(it, "Shop", "#F6F2B8", listOf(NoteLineEntity(noteId = it, text = "milk and milk")))
            }
        }
        ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use { screen ->
            rule.waitFor { isNoteOpen() }
            rule.waitForIdle()
            screen.press(KeyEvent.KEYCODE_F)
            typing().performTextInput("milk")
            rule.waitFor { has("1/2") || has("1 of 2") || has("1 / 2") }
        }
    }
}
