package xyz.liecosys.papertabs

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1100dp-h760dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TwoHalvesTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        introWasSeen(app)
    }

    @After
    fun forget() {

        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(title: String, text: String) = offMain {
        app.repository.createNewNote().also { id ->
            app.repository.saveNote(id, title, "#CBE1F5", listOf(NoteLineEntity(noteId = id, text = text)))
        }
    }

    private fun has(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun isNoteOpen() = rule.onAllNodesWithContentDescription("Line type").fetchSemanticsNodes().isNotEmpty()

    private fun line(text: String) = rule.onAllNodes(hasSetTextAction() and hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun tapCard(title: String) {
        val card = rule.onAllNodesWithText(title).fetchSemanticsNodes().map { it.boundsInRoot }.minBy { it.left }
        rule.onRoot().performTouchInput { click(Offset(card.left + 8f, card.center.y)) }
    }

    private fun app(check: () -> Unit) = ActivityScenario.launch(MainActivity::class.java).use {
        rule.waitFor(20_000) { has("Trip") && has("Shopping") }
        rule.waitForIdle()
        check()
    }

    @Test
    fun aNoteOpensBesideTheBoardAndAnotherTakesItsPlace() {
        note("Trip", "Passport")
        note("Shopping", "Milk")
        app {
            assertTrue(has("Choose a note"))
            tapCard("Trip")
            rule.waitFor(20_000) { line("Passport") }
            rule.waitForIdle()
            assertTrue(has("Shopping"))
            assertTrue(rule.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot.left > 300f)
            tapCard("Shopping")
            rule.waitFor(20_000) { line("Milk") && !line("Passport") }
            rule.onNodeWithContentDescription("Back").performClick()
            rule.waitFor(20_000) { has("Choose a note") && !isNoteOpen() }
            assertTrue(has("Trip"))
        }
    }

    @Test
    fun whatIsTypedIsSavedWhenAnotherNoteOpens() {
        val trip = note("Trip", "Passport")
        note("Shopping", "Milk")
        app {
            tapCard("Trip")
            rule.waitFor(20_000) { line("Passport") }
            rule.waitForIdle()
            rule.onNode(hasSetTextAction() and hasText("Passport")).performTextInput("New ")
            tapCard("Shopping")
            rule.waitFor(20_000) { line("Milk") }
            offMain { app.repository.saves.awaitIdle(10_000) }
            val text = offMain { app.repository.getAllNotesOnce() }.single { it.note.id == trip }.lines.single().text
            assertTrue(text, "New " in text)
        }
    }

    @Test
    fun anEmptyNoteIsNotLeftBehind() {
        note("Trip", "Passport")
        note("Shopping", "Milk")
        app {
            rule.onNodeWithContentDescription("New note").performClick()
            rule.waitFor(20_000) { isNoteOpen() }
            rule.waitForIdle()
            tapCard("Trip")
            rule.waitFor(20_000) { line("Passport") }
            offMain { app.repository.saves.awaitIdle(10_000) }
            assertEquals(2, offMain { app.repository.getAllNotesOnce() }.size)
        }
    }

    @Test
    fun theTrashOpensBesideTheBoard() {
        note("Trip", "Passport")
        note("Shopping", "Milk")
        app {
            rule.onNodeWithContentDescription("Open menu").performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Trash").performClick()
            rule.waitFor(20_000) { has("Trash is empty") || rule.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty() }
            assertTrue(has("Trip"))
        }
    }

    @Test
    fun aNoteStaysOpenWhenTheWindowGetsNarrow() {
        note("Trip", "Passport")
        note("Shopping", "Milk")
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            rule.waitFor(20_000) { has("Trip") }
            rule.waitForIdle()
            tapCard("Trip")
            rule.waitFor(20_000) { line("Passport") }
            rule.waitForIdle()
            RuntimeEnvironment.setQualifiers("w420dp-h900dp-mdpi")
            screen.recreate()
            rule.waitFor(20_000) { line("Passport") }
            rule.waitForIdle()
            assertFalse(has("Shopping"))
            rule.onNodeWithContentDescription("Back").performClick()
            rule.waitFor(20_000) { has("Shopping") && !isNoteOpen() }
        }
    }

    @Test
    @Config(qualifiers = "w920dp-h412dp-land-mdpi")
    fun aPhoneOnItsSideKeepsOnePage() {
        note("Trip", "Passport")
        note("Shopping", "Milk")
        app {
            assertFalse(has("Choose a note"))
            tapCard("Trip")
            rule.waitFor(20_000) { line("Passport") }
            rule.waitForIdle()
            assertFalse(has("Shopping"))
        }
    }
}
