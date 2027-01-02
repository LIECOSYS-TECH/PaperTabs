// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle

@Implements(android.widget.Magnifier::class)
class NoMagnifier {
    @Implementation
    fun show(x: Float, y: Float) = Unit

    @Implementation
    fun show(x: Float, y: Float, windowX: Float, windowY: Float) = Unit

    @Implementation
    fun dismiss() = Unit

    @Implementation
    fun update() = Unit
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h900dp-xhdpi", shadows = [NoMagnifier::class])
class BurstOnEverythingTest {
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
        AppLockSession.unlock()
    }

    @After
    fun forget() {
        AppSettings.setStyle(app, PaperFontStyle.COMIC_NEUE)
        AppSettings.setThemeMode(app, ThemeMode.SYSTEM)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(title: String) = offMain {
        app.repository.createNewNote().also { id ->
            app.repository.saveNote(
                id,
                title,
                "#CBE1F5",
                List(4) { NoteLineEntity(noteId = id, text = "$title $it", isChecklist = true, lineType = NoteLineEntity.TYPE_CHECKBOX) }
            )
        }
    }

    private fun burst(seed: Int, places: Int) {
        val random = Random(seed)
        repeat(places) {
            val targets = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
                .filter { it.width > 0f && it.height > 0f }
            val at = targets.ifEmpty { null }?.random(random)?.center
                ?: Offset(random.nextInt(800).toFloat(), random.nextInt(1700).toFloat())
            val root = rule.onAllNodes(isRoot())[0]
            repeat(1 + random.nextInt(5)) {
                root.performTouchInput { click(at) }
                repeat(1 + random.nextInt(4)) { rule.mainClock.advanceTimeByFrame() }
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    private fun everywhere(seed: Int) {
        val made = listOf("First", "Second", "Third").map(::note)
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(20_000) { rule.onAllNodesWithContentDescription("New note").fetchSemanticsNodes().isNotEmpty() }
            rule.waitForIdle()
            rule.mainClock.autoAdvance = false
            burst(seed, places = 60)
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            offMain { app.repository.saves.awaitIdle() }
        }
        made.forEach { id ->
            val note = offMain { app.repository.getNoteWithLines(id) } ?: return@forEach
            assertFalse("seed $seed", note.hasDecryptError)
            val ids = note.lines.map { it.uuid }
            assertEquals("seed $seed", ids.size, ids.toSet().size)
        }
    }

    private fun onTheBoard(check: () -> Unit) {
        note("First")
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(20_000) { rule.onAllNodesWithContentDescription("New note").fetchSemanticsNodes().isNotEmpty() }
            rule.waitForIdle()
            check()
        }
    }

    private fun tap(node: SemanticsNodeInteraction, times: Int, frames: Int = 7, before: () -> Unit = {}) {
        val at = node.fetchSemanticsNode().boundsInRoot.center
        rule.mainClock.autoAdvance = false
        repeat(times) {
            rule.onAllNodes(isRoot())[0].performTouchInput { click(at) }
            repeat(frames) {
                rule.mainClock.advanceTimeByFrame()
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            }
        }
        before()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test
    fun aBurstOnPlusOpensOneNoteAndTouchesNothingInIt() = onTheBoard {
        tap(rule.onNodeWithContentDescription("New note"), times = 6)
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Lock note").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Back up now").assertDoesNotExist()
        rule.onNodeWithContentDescription("Lock note").assertExists()
    }

    @Test
    fun aBurstOnACardAddsNoLine() = onTheBoard {
        tap(rule.onNodeWithText("First"), times = 6)
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Lock note").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Item 1 of 4", substring = true).assertExists()
        rule.onNodeWithContentDescription("Item 5 of 5", substring = true).assertDoesNotExist()
    }

    @Test
    fun aBurstLeavesTheMenuOpenAndACalmTapClosesIt() = onTheBoard {
        val menu = rule.onNodeWithContentDescription("More options")
        tap(menu, times = 6)
        rule.onNodeWithText("Select notes").assertExists()
        rule.mainClock.advanceTimeBy(500)
        tap(menu, times = 1)
        rule.onNodeWithText("Select notes").assertDoesNotExist()
    }

    @Test
    fun tappingOnDoesNotHoldTheDrawerBack() = onTheBoard {
        fun place() = rule.onNodeWithContentDescription("New folder").fetchSemanticsNode().boundsInRoot.left
        var whileTapping = 0f
        tap(rule.onNodeWithContentDescription("Open menu"), times = 5, frames = 6) { whileTapping = place() }
        rule.onNodeWithContentDescription("Close navigation menu").assertExists()
        assertEquals(place(), whileTapping, 1f)
    }

    @Test
    fun seed1() = everywhere(1)

    @Test
    fun seed2() = everywhere(2)

    @Test
    fun seed3() = everywhere(3)
}
