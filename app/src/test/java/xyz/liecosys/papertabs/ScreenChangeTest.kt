package xyz.liecosys.papertabs

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenChangeTest {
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

    private fun isNoteOpen() = rule.onAllNodesWithContentDescription("Reorder line").fetchSemanticsNodes().isNotEmpty()

    private fun fill(count: Int) = offMain {
        repeat(count) { n ->
            val id = app.repository.createNewNote()
            val lines = List(6) { NoteLineEntity(noteId = id, text = "Row $it of $n", lineOrder = it) }
            app.repository.saveNote(id, "Note $n", "#F6F2B8", lines)
        }
    }

    private fun board(newest: Int = 0, check: () -> Unit) = ActivityScenario.launch(MainActivity::class.java).use {
        rule.waitUntil(20_000) { has("Note $newest") }
        rule.waitForIdle()
        check()
    }

    @Test
    fun aBackupOpenedFromAnotherAppLeadsToRestore() {
        val uri = Uri.parse("content://files.example/backup")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream("SNBK1".toByteArray() + ByteArray(200)) }
        val view = Intent(Intent.ACTION_VIEW).setClass(app, MainActivity::class.java).setDataAndType(uri, "application/octet-stream")
        ActivityScenario.launch<MainActivity>(view).use {
            rule.waitUntil(20_000) { has("New PaperTab") }
            rule.waitUntil(10_000) { rule.onAllNodesWithText("Next you see what is in the backup", substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    fun theOpenSearchBarKeepsItsTaps() {
        fill(12)
        board(newest = 11) {
            rule.onNodeWithText("Search notes").performClick()
            rule.waitForIdle()
            val bar = rule.onNodeWithContentDescription("Close search").fetchSemanticsNode().boundsInRoot
            rule.onRoot().performTouchInput { click(Offset(bar.center.x - 160f, bar.center.y + 44f)) }
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
            assertFalse(isNoteOpen())
            rule.onNodeWithContentDescription("Close search").assertExists()
        }
    }

    @Test
    fun aCardOpensAgainWhileItIsStillClosing() {
        fill(1)
        board {
            val card = rule.onNodeWithText("Note 0").fetchSemanticsNode().boundsInRoot.center
            rule.onNodeWithText("Note 0").performClick()
            rule.waitUntil(20_000) { isNoteOpen() }
            rule.waitForIdle()
            rule.mainClock.autoAdvance = false
            rule.onNodeWithContentDescription("Back").performClick()
            rule.mainClock.advanceTimeBy(200)
            assertTrue(isNoteOpen())
            rule.onRoot().performTouchInput { click(card) }
            rule.mainClock.advanceTimeBy(2_000)
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            assertTrue(isNoteOpen())
            rule.onNodeWithContentDescription("Back").assertExists()
        }
    }

    @Test
    fun searchOpensWhileANoteIsStillClosing() {
        fill(1)
        board {
            val bar = rule.onAllNodesWithText("Search notes").onFirst().fetchSemanticsNode().boundsInRoot.center
            rule.onNodeWithText("Note 0").performClick()
            rule.waitUntil(20_000) { isNoteOpen() }
            rule.waitForIdle()
            rule.mainClock.autoAdvance = false
            rule.onNodeWithContentDescription("Back").performClick()
            rule.mainClock.advanceTimeBy(200)
            rule.onRoot().performTouchInput { click(bar) }
            rule.mainClock.advanceTimeBy(2_000)
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            assertFalse(isNoteOpen())
            rule.onNodeWithContentDescription("Close search").assertExists()
        }
    }

    @Test
    fun theShareListLeadsBackToTheMenu() {
        fill(1)
        board {
            rule.onNodeWithText("Note 0").performClick()
            rule.waitUntil(20_000) { isNoteOpen() }
            rule.onNodeWithContentDescription("More options").performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Share or export").performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Share as text").assertExists()
            assertFalse(has("Duplicate"))
            rule.onNodeWithText("Share or export").performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Duplicate").assertExists()
            assertFalse(has("Share as text"))
        }
    }
}
