package xyz.liecosys.papertabs

import xyz.liecosys.papertabs.support.waitFor
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.waitForVault

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DoubleTapTest {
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

    private fun fastTaps(description: String) {
        rule.onNodeWithContentDescription(description).performTouchInput {
            repeat(3) {
                click()
                advanceEventTime(40)
            }
        }
    }

    @Test
    fun fastTapsMakeOneNoteAndNeverLeaveTheBoard() {
        introWasSeen(app)
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitFor(20_000) { has("No notes yet") }
            fastTaps("New note")
            rule.waitFor(20_000) {
                rule.onAllNodesWithContentDescription("Line type").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(1, offMain { app.repository.getActiveNoteCountOnce() })
            rule.waitForIdle()
            fastTaps("Back")
            rule.waitFor(20_000) { has("No notes yet") }
            rule.waitForIdle()
            rule.onNodeWithContentDescription("New note").assertExists()
            assertEquals(0, offMain { app.repository.getActiveNoteCountOnce() })
        }
    }
}
