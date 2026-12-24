package xyz.liecosys.papertabs.ui.security

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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

    private fun waitFor(text: String) = rule.waitUntil(20_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitGone(text: String) = rule.waitUntil(20_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    }

    @Test
    fun lockCoversEverythingAndUnlockKeepsThePlace() {
        FontStyleStore.setAppLockEnabled(ApplicationProvider.getApplicationContext(), true)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("PaperTabs is Locked")
            waitGone("New PaperTab")

            rule.runOnUiThread { AppLockSession.unlock() }
            waitFor("New PaperTab")
            waitGone("PaperTabs is Locked")
            rule.onNodeWithText("New PaperTab").performClick()
            waitFor("+ line")

            rule.runOnUiThread { AppLockSession.hide() }
            waitFor("PaperTabs is Locked")
            rule.onNodeWithText("PaperTabs is Locked").assertIsDisplayed()
            waitGone("+ line")

            rule.runOnUiThread { AppLockSession.unlock() }
            waitFor("+ line")
            waitGone("PaperTabs is Locked")
        }
    }
}
