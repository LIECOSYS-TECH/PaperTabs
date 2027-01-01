package xyz.liecosys.papertabs.ui.editor

import android.app.KeyguardManager
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.UnsealResult
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LockedNoteAsksAgainTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @After
    fun forget() {
        LockedNoteVault.seal()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    @Test
    fun passingTheAppLockDoesNotOpenALockedNote() {
        waitForVault(app)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        AppSettings.setAppLockEnabled(app, true)
        val id = offMain {
            assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
            app.repository.createNewNote().also {
                app.repository.saveNote(it, "", "#CBE1F5", listOf(NoteLineEntity(noteId = it, text = "secret")))
                app.repository.setLocked(it, true)
            }
        }
        LockedNoteVault.seal()
        val viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("locked") { viewModel.uiState.value.requiresUnlock }
        rule.setContent {
            PaperTabsTheme { PaperSheetProvider { NoteEditorScreen(viewModel, {}, {}, {}, {}) } }
        }
        offMain { assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app)) }
        rule.runOnIdle {
            AppLockSession.unlock()
        }
        rule.waitForIdle()
        Thread.sleep(500)
        rule.waitForIdle()
        assertTrue(viewModel.uiState.value.requiresUnlock)
        rule.onNodeWithText("Tap to unlock").assertExists()

        rule.runOnIdle { viewModel.reveal() }
        rule.waitFor(5_000) { rule.onAllNodesWithText("secret").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun lockingHidesTheTextAtOnce() {
        waitForVault(app)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        val id = offMain {
            assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
            app.repository.createNewNote().also {
                app.repository.saveNote(it, "", "#CBE1F5", listOf(NoteLineEntity(noteId = it, text = "secret")))
            }
        }
        val viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("open") { viewModel.uiState.value.isLoaded }
        AppLockSession.unlock()
        rule.setContent {
            PaperTabsTheme { PaperSheetProvider { NoteEditorScreen(viewModel, {}, {}, {}, {}) } }
        }
        rule.onNodeWithText("secret").assertExists()
        var worked: Boolean? = null
        rule.runOnIdle { viewModel.lockAndHide { worked = it } }
        rule.waitFor { worked != null && viewModel.uiState.value.lines.isEmpty() }
        rule.waitForIdle()
        assertEquals(true, worked)
        rule.onNodeWithText("secret").assertDoesNotExist()
        rule.onNodeWithText("Tap to unlock").assertExists()
        rule.runOnIdle { viewModel.reveal() }
        rule.waitFor(5_000) { rule.onAllNodesWithText("secret").fetchSemanticsNodes().isNotEmpty() }
    }
}
