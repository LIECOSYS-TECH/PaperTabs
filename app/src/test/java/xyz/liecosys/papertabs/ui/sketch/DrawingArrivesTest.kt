// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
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
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.NoteSharing
import xyz.liecosys.papertabs.ui.security.AppLockSession

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawingArrivesTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val uri = Uri.parse("content://chat/file/17")

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        introWasSeen(app)
        AppLockSession.unlock()
    }

    @After
    fun forget() {
        AppSettings.setAppLockEnabled(app, false)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun sentOut(): ByteArray {
        val sketch = Sketch(listOf(Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0))))
        offMain { runCatching { NoteSharing.shareDrawingFile(app, StoredSketch(sketch, false, null), null) } }
        return File(app.cacheDir, "shared_notes").listFiles()!!.single().also {
            assertEquals("PaperTabs-drawing.ptdraw", it.name)
        }.readBytes()
    }

    private fun arrives(action: String, file: ByteArray): Intent {
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { file.inputStream() }
        val intent = Intent(action).setClass(app, MainActivity::class.java)
        return if (action == Intent.ACTION_SEND) intent.setType("application/octet-stream")
            .putExtra(Intent.EXTRA_STREAM, uri) else intent.setDataAndType(
                uri,
                "application/octet-stream"
            )
    }

    private fun shown(text: String) = waitUntil(text, timeoutMs = 60_000, runTimers = true) {
        rule.waitForIdle()
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun notes() = offMain { app.repository.getAllNotesOnce() }

    @Test
    fun aDrawingSentOutComesInOnceEvenWithATurnInBetweenAndAFastDoubleTap() {
        ActivityScenario.launch<MainActivity>(arrives(Intent.ACTION_SEND, sentOut())).use { app ->
            shown("A drawing for you")
            app.recreate()
            shown("Add")
            assertTrue(notes().isEmpty())
            val add = rule.onNodeWithText("Add").fetchSemanticsNode().let { node ->
                generateSequence(node) { it.parent }.first { androidx.compose.ui.semantics.SemanticsActions.OnClick in it.config }
            }
            val press = add.config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
            rule.runOnUiThread { repeat(3) { press() } }
            waitUntil("open", runTimers = true) {
                rule.waitForIdle()
                rule.onAllNodesWithContentDescription("Add to note").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(1, notes().size)
            assertEquals(1, notes().single().lines.count { it.picture != null })
            app.recreate()
            rule.waitForIdle()
            assertTrue("it doesn't ask again", rule.onAllNodesWithText("A drawing for you").fetchSemanticsNodes().isEmpty())
            assertEquals(1, notes().size)
        }
    }

    @Test
    fun aDrawingOpenedFromAFileManagerCanBeRefused() {
        ActivityScenario.launch<MainActivity>(arrives(Intent.ACTION_VIEW, sentOut())).use {
            shown("Add")
            rule.onAllNodesWithText("Cancel").onFirst().performClick()
            waitUntil("gone", runTimers = true) { rule.waitForIdle(); rule.onAllNodesWithText("Add").fetchSemanticsNodes().isEmpty() }
            assertTrue(notes().isEmpty())
        }
    }

    @Test
    fun aLockedAppShowsNothingOfADrawing() {
        AppSettings.setAppLockEnabled(app, true)
        AppLockSession.hide()
        ActivityScenario.launch<MainActivity>(arrives(Intent.ACTION_SEND, sentOut())).use {
            repeat(40) {
                shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
                Thread.sleep(5)
            }
            assertTrue(rule.onAllNodesWithText("A drawing for you").fetchSemanticsNodes().isEmpty())
            rule.runOnUiThread { AppLockSession.unlock() }
            shown("A drawing for you")
        }
    }

    @Test
    fun aFileFromSomewhereElseIsRefusedCalmly() {
        ActivityScenario.launch<MainActivity>(arrives(Intent.ACTION_SEND, ByteArray(900) { it.toByte() })).use {
            waitUntil("said so", runTimers = true) {
                rule.waitForIdle()
                xyz.liecosys.papertabs.ui.components.PaperSonarController.toasts.value.any { "open this file" in it.message }
            }
            assertTrue(notes().isEmpty())
        }
    }

    @Test
    fun audioThatIsStillBeingAddedIsNotAddedAgainAfterTheAppLocked() {
        val machine = xyz.liecosys.papertabs.support.FakeVoiceMachine.install()
        machine.isFileHeld = true
        AppSettings.setAppLockEnabled(app, true)
        val send = Intent(Intent.ACTION_SEND).setClass(app, MainActivity::class.java).setType("audio/mpeg")
            .putExtra(Intent.EXTRA_STREAM, Uri.parse("content://media/song"))
        fun settle() = repeat(40) {
            rule.waitForIdle()
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            Thread.sleep(5)
        }
        ActivityScenario.launch<MainActivity>(send).use {
            rule.runOnUiThread { AppLockSession.unlock() }
            settle()
            rule.runOnUiThread { AppLockSession.hide() }
            settle()
            machine.isFileHeld = false
            settle()
            rule.runOnUiThread { AppLockSession.unlock() }
            settle()
            waitUntil("added", runTimers = true) { rule.waitForIdle(); notes().isNotEmpty() }
            settle()
            offMain { app.repository.saves.awaitIdle() }
            assertEquals(1, notes().size)
        }
    }
}
