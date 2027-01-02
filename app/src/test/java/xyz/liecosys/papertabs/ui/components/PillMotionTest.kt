// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-mdpi")
class PillMotionTest {
    @get:Rule
    val rule = createComposeRule()

    @After
    fun clear() = PaperSonarController.toasts.value.forEach { PaperSonarController.remove(it.uid) }

    private val count get() = PaperSonarController.toasts.value.size
    private fun top() = rule.onNodeWithText("Saved").fetchSemanticsNode().positionInRoot.y

    private fun show(durationMs: Long = 3_000) {
        rule.setContent { PaperTabsTheme { PaperSheetProvider(pill = true) {} } }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        PaperSonarController.show("Saved", durationMs = durationMs)
        rule.mainClock.advanceTimeBy(ARRIVE_MS + 80L)
    }

    private fun place() = Offset(180f, top() + 8f)

    @Test
    fun itComesAndGoesQuickly() {
        show()
        val arrived = top()
        rule.mainClock.advanceTimeBy(300)
        assertEquals(arrived, top(), 1f)
        PaperSonarController.dismiss()
        rule.mainClock.advanceTimeBy(LEAVE_MS + 80L)
        assertEquals(0, count)
    }

    @Test
    fun itStaysWhileItIsHeld() {
        show()
        val at = place()
        rule.onRoot().performTouchInput { down(at) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(8_000)
        assertEquals(1, count)
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(4_000)
        assertEquals(0, count)
    }

    @Test
    fun aShortFlickThrowsItUpAndNeverBack() {
        show(60_000)
        val at = place()
        rule.onRoot().performTouchInput {
            down(at)
            repeat(6) { moveBy(Offset(0f, -8f), 8) }
            up()
        }
        val tops = mutableListOf<Float>()
        repeat(20) {
            rule.mainClock.advanceTimeByFrame()
            if (count > 0) runCatching { top() }.onSuccess(tops::add)
        }
        assertEquals(0, count)
        assertTrue(tops.toString(), tops.zipWithNext().all { (a, b) -> b <= a + 0.5f })
    }

    @Test
    fun pullingDownGivesALittleAndSpringsBack() {
        show(60_000)
        val rest = top()
        val at = place()
        rule.onRoot().performTouchInput {
            down(at)
            repeat(8) { moveBy(Offset(0f, 12f), 16) }
        }
        rule.mainClock.advanceTimeByFrame()
        assertTrue("${top() - rest}", top() - rest in 2f..12f)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(600)
        assertEquals(rest, top(), 1f)
        assertEquals(1, count)
    }

    @Test
    fun theButtonHasRoomForItsWholeWord() {
        rule.setContent { PaperTabsTheme { PaperSheetProvider(pill = true) {} } }
        PaperSonarController.show(
            "Shopping moved to Trash",
            actionLabel = "Undo",
            onAction = {},
            durationMs = 60_000,
            morphIcon = PaperIcons.MorphTrashIdle
        )
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(ARRIVE_MS + 80L)
        val results = mutableListOf<TextLayoutResult>()
        val word = rule.onNodeWithText("Undo", useUnmergedTree = true).fetchSemanticsNode()
        word.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        assertTrue("${word.size.width} < ${results.single().getLineRight(0)}", word.size.width >= results.single().getLineRight(0))
    }
}
