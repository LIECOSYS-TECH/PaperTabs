package xyz.liecosys.papertabs.ui.security

import xyz.liecosys.papertabs.support.waitFor
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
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
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EraseTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun setUp() {
        waitForVault(app)
        FontStyleStore.setAppLockEnabled(app, false)
    }

    @After
    fun forget() {
        LockedNoteVault.seal()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun phoneHasScreenLock(has: Boolean) {
        shadowOf(app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).setIsDeviceSecure(has)
        Shadow.extract<ShadowBiometricManager>(app.getSystemService(BiometricManager::class.java)).setCanAuthenticate(has)
    }

    private fun needsVerification() = offMain { needsVerificationToErase(app) }

    @Test
    fun clearDataAsksForTheScreenLockWhenAnythingIsLocked() {
        assertFalse(needsVerification())
        FontStyleStore.setAppLockEnabled(app, true)
        assertTrue(needsVerification())
        FontStyleStore.setAppLockEnabled(app, false)
        phoneHasScreenLock(true)
        LockedNoteVault.unseal(app)
        offMain {
            val id = app.repository.createNewNote()
            app.repository.saveNote(id, "Title", "#CBE1F5", listOf(NoteLineEntity(noteId = id, text = "secret")))
            app.repository.setLocked(id, true)
            app.repository.moveToTrash(id)
        }
        assertTrue(needsVerification())
    }

    @Test
    fun manageSpaceStaysShutUntilTheScreenLockIsPassed() {
        phoneHasScreenLock(true)
        ActivityScenario.launch<ManageSpaceActivity>(Intent(app, ManageSpaceActivity::class.java)).use {
            rule.waitFor(10_000) { rule.onAllNodesWithText("Unlock").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithText("Erase everything").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        }
    }

    @Test
    fun manageSpaceAsksBeforeErasing() {
        phoneHasScreenLock(false)
        offMain { app.repository.createNewNote() }
        ActivityScenario.launch<ManageSpaceActivity>(Intent(app, ManageSpaceActivity::class.java)).use {
            rule.waitFor(10_000) {
                rule.onAllNodesWithText("Erase everything").fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithText("Erase everything").performClick()
            rule.onNodeWithText("Erase everything?").assertIsDisplayed()
            rule.onNodeWithText("Back up first").assertIsDisplayed()
        }
    }
}
