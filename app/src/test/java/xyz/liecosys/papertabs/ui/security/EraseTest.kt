package xyz.liecosys.papertabs.ui.security

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import xyz.liecosys.papertabs.data.AppCache
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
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
        AppSettings.setAppLockEnabled(app, false)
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
        phoneHasScreenLock(true)
        assertTrue("a phone with a screen lock always asks", needsVerification())
        phoneHasScreenLock(false)
        assertFalse(needsVerification())
        AppSettings.setAppLockEnabled(app, true)
        assertTrue(needsVerification())
        AppSettings.setAppLockEnabled(app, false)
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
            rule.waitFor { rule.onAllNodesWithText("All settings and what widgets show").fetchSemanticsNodes().isNotEmpty() }
            look("erase-1")
            rule.onNodeWithText("Go on").performClick()
            rule.waitFor { rule.onAllNodesWithText("Cancel").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithText("Erase everything").onLast().assertIsNotEnabled()
            rule.onNode(hasSetTextAction()).performTextInput("ERAS")
            rule.onAllNodesWithText("Erase everything").onLast().assertIsNotEnabled()
            rule.onNode(hasSetTextAction()).performTextInput("E")
            look("erase-2")
            rule.onAllNodesWithText("Erase everything").onLast().assertIsEnabled()
        }
    }

    private fun look(name: String) {
        val folder = System.getenv("LOOKS") ?: return
        rule.waitForIdle()
        java.io.File(folder, "$name.png").outputStream().use {
            rule.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().captureToImage().asAndroidBitmap().compress(
                android.graphics.Bitmap.CompressFormat.PNG,
                100,
                it
            )
        }
    }

    @Test
    fun clearCacheEmptiesEveryFolderAndroidCountsAndSaysHowMuch() {
        phoneHasScreenLock(false)
        val graphics = File(app.createDeviceProtectedStorageContext().codeCacheDir, "com.android.skia.shaders_cache")
        assertNotEquals(app.codeCacheDir.absolutePath, graphics.parentFile!!.absolutePath)
        AppCache.folders(app).forEach { folder -> File(folder, "deep/file").apply { parentFile!!.mkdirs() }.writeBytes(ByteArray(100_000)) }
        graphics.writeBytes(ByteArray(1_000_000))
        val kept = File(app.filesDir, "kept").apply { writeText("note") }
        ActivityScenario.launch<ManageSpaceActivity>(Intent(app, ManageSpaceActivity::class.java)).use {
            waitUntil("page", runTimers = true) { rule.onAllNodesWithText("Clear cache").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Clear cache").performClick()
            waitUntil("message", runTimers = true) {
                rule.onAllNodesWithText("Cache cleared, 1.", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            AppCache.folders(app).forEach { assertTrue("$it", it.listFiles().isNullOrEmpty()) }
        }
        assertTrue(kept.isFile)
    }
}
