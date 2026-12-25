package xyz.liecosys.papertabs.ui.security

import xyz.liecosys.papertabs.support.waitFor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppLockScreenTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    private fun waitFor(text: String) = rule.waitFor(20_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitGone(text: String) = rule.waitFor(20_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    }

    @Test
    fun lockCoversEverythingAndUnlockKeepsThePlace() {
        FontStyleStore.setAppLockEnabled(ApplicationProvider.getApplicationContext(), true)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("PaperTabs is locked")
            waitGone("No notes yet")

            rule.runOnUiThread { AppLockSession.unlock() }
            waitFor("No notes yet")
            waitGone("PaperTabs is locked")
            rule.onNodeWithContentDescription("New note").performClick()
            waitFor("Add line")

            rule.runOnUiThread { AppLockSession.hide() }
            waitFor("PaperTabs is locked")
            rule.onNodeWithText("PaperTabs is locked").assertIsDisplayed()
            waitGone("Add line")

            rule.runOnUiThread { AppLockSession.unlock() }
            waitFor("Add line")
            waitGone("PaperTabs is locked")
        }
    }
}
