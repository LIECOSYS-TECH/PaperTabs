package xyz.liecosys.papertabs.ui.security

import xyz.liecosys.papertabs.support.waitFor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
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
import java.util.Calendar
import androidx.test.core.app.ApplicationProvider
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.waitUntil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StartScreenTest {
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
        FakeAndroidKeyStore.failure = null
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun shown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(text: String) = rule.waitFor(20_000) { shown(text) }

    private fun recheck() {
        forgetVault()
        app.recheckVaultState()
        waitUntil("recheck") { app.vaultState.value != null }
    }

    @Test
    fun busyKeystoreOffersTryAgainAndNoErase() {
        introWasSeen(app)
        FakeAndroidKeyStore.failure = { IllegalStateException("busy") }
        recheck()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("PaperTabs couldn't open its key just now")
            assertTrue(!shown("Erase everything"))
            assertTrue(!shown("No notes yet"))
            FakeAndroidKeyStore.failure = null
            rule.onNodeWithText("Try again").performClick()
            waitFor("No notes yet")
        }
    }

    @Test
    fun wrongKeyPutsTryAgainFirstAndErasingNeedsTheWord() {
        FakeAndroidKeyStore.keys.clear()
        recheck()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Your notes can't be unlocked")
            val top = { text: String -> rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top }
            assertTrue(top("Try again") < top("Close PaperTabs"))
            assertTrue(top("Close PaperTabs") < top("Erase everything"))
            rule.onNodeWithText("Erase everything").performClick()
            waitFor("Erase everything?")
            rule.onNodeWithText("Go on").performClick()
            rule.waitForIdle()
            val erase = rule.onNodeWithText("Erase everything")
            erase.performClick()
            rule.onNode(hasSetTextAction()).performTextInput("erase")
            erase.performClick()
            rule.waitForIdle()
            assertTrue(shown("Erase everything?"))
            assertTrue(app.getDatabasePath("papertabs_local.db").exists())
        }
    }

    @Test
    fun summaryCountsNotesTrashAndTheLastBackup() {
        val december12 = Calendar.getInstance().run {
            timeInMillis = System.currentTimeMillis()
            set(get(Calendar.YEAR), Calendar.DECEMBER, 12, 12, 0)
            timeInMillis
        }
        assertEquals(
            "This deletes 42 notes and 6 in Trash. Your last backup was Dec 12.",
            eraseSummary(app, 42, 6, december12)
        )
        assertEquals("This deletes 1 note. You haven't made a backup yet.", eraseSummary(app, 1, 0, null))
    }
}
