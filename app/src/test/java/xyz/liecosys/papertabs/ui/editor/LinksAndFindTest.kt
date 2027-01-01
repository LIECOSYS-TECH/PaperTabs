package xyz.liecosys.papertabs.ui.editor

import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi-keysexposed-qwerty")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LinksAndFindTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private lateinit var viewModel: NoteEditorViewModel

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun unlock() {
        waitForVault(app)
        AppLockSession.unlock()
        xyz.liecosys.papertabs.ui.components.leaveAppOnce.again()
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun open(vararg texts: String, words: String? = null, onBack: () -> Unit = {}) {
        val id = offMain {
            app.repository.createNewNote().also { id ->
                app.repository.saveNote(
                    id,
                    "Title",
                    "#CBE1F5",
                    texts.mapIndexed { at, text -> NoteLineEntity(noteId = id, text = text, lineOrder = at) }
                )
            }
        }
        viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        viewModel.wordsToFind = words
        waitUntil("loaded") { viewModel.uiState.value.isLoaded }
        rule.setContent {
            PaperTabsTheme { PaperSheetProvider { NoteEditorScreen(viewModel, onBack, {}, {}, {}) } }
        }
        rule.waitForIdle()
    }

    private fun field(text: String) = rule.onNode(hasSetTextAction() and hasText(text))
    private fun press(label: String) {
        rule.onNodeWithContentDescription(label).performClick()
        rule.waitForIdle()
    }

    private fun tap(text: String, x: Float) {
        field(text).performTouchInput { click(Offset(x, height / 2f)) }
        rule.waitForIdle()
    }

    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    @Test
    fun aTappedLinkShowsItsAddressAndOpensFromTheCard() {
        open("liecosys.com is the site")
        tap("liecosys.com is the site", 20f)
        rule.onNodeWithText("liecosys.com").assertIsDisplayed()
        assertNull(started())
        rule.onNodeWithText("Open").performClick()
        waitUntil("opened", runTimers = true) { rule.waitForIdle(); true }
        val intent = started()
        assertNotNull(intent)
        assertEquals("https://liecosys.com", intent!!.dataString)
    }

    @Test
    fun editPutsTheCursorAfterTheLink() {
        open("liecosys.com is the site")
        tap("liecosys.com is the site", 20f)
        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()
        field("liecosys.com is the site").assertIsFocused()
        assertEquals(TextRange(12), field("liecosys.com is the site").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    }

    @Test
    fun aTapBesideALinkOnlyWrites() {
        open("liecosys.com is the site")
        field("liecosys.com is the site").performTouchInput { click(Offset(width - 4f, height / 2f)) }
        rule.waitForIdle()
        field("liecosys.com is the site").assertIsFocused()
        rule.onNodeWithText("Edit").assertDoesNotExist()
    }

    @Test
    fun aDateCanBecomeAReminderOrLeaveForTheCalendar() {
        open("3 January 2099 5pm dentist")
        tap("3 January 2099 5pm dentist", 20f)
        rule.onNodeWithText("Add to calendar").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("You are leaving PaperTabs").assertIsDisplayed()
        assertNull(started())
        rule.onNodeWithText("Continue").performClick()
        rule.waitForIdle()
        val intent = started()
        assertEquals(Intent.ACTION_INSERT, intent?.action)
        assertEquals("Title", intent?.getStringExtra("title"))
    }

    @Test
    fun aDateFillsTheReminderAndOneTapSetsIt() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        open("3 January 2099 5pm dentist")
        tap("3 January 2099 5pm dentist", 20f)
        rule.onNodeWithText("Set reminder").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("Set reminder")[0].performClick()
        waitUntil("set", runTimers = true) { rule.waitForIdle(); viewModel.uiState.value.reminderAt != null }
        val expected = java.time.LocalDateTime.of(2099, 1, 3, 17, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, viewModel.uiState.value.reminderAt)
    }

    @Test
    fun findCountsMatchesAndClosesAgain() {
        open("milk and Milk", "bread", "more milk")
        press("More options")
        rule.onNodeWithText("Find in note").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("milk")
        rule.waitForIdle()
        rule.onNodeWithText("1 of 3").assertIsDisplayed()
        press("Previous match")
        rule.onNodeWithText("3 of 3").assertIsDisplayed()
        press("Close find")
        rule.onNodeWithText("3 of 3").assertDoesNotExist()
        rule.onNodeWithContentDescription("More options").assertIsDisplayed()
    }

    @Test
    fun aTapOnALinkWhileWritingMovesTheCursor() {
        open("liecosys.com is the site")
        tap("liecosys.com is the site", 400f)
        field("liecosys.com is the site").assertIsFocused()
        tap("liecosys.com is the site", 20f)
        rule.onNodeWithText("Open").assertDoesNotExist()
        val cursor = field("liecosys.com is the site").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        assertEquals(true, cursor.end < 12)
    }

    @Test
    fun aNoteOpenedFromTheSearchShowsTheFirstHit() {
        var left = 0
        open(*(List(60) { "hay $it" } + "Book the train").toTypedArray(), words = "train", onBack = { left++ })
        waitUntil("the hit", runTimers = true) {
            rule.waitForIdle()
            rule.onAllNodesWithText("1 of 1").fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("Book the train").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Book the train").assertIsDisplayed()
        assertEquals(0, rule.onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes().size)
        press("Close find")
        rule.onNodeWithText("1 of 1").assertDoesNotExist()
        assertEquals(0, left)
    }
}
