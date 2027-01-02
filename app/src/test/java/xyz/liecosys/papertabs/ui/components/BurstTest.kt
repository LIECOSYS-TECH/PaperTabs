// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BurstTest {
    @get:Rule
    val rule = createComposeRule()

    @After
    fun noPills() = PaperSonarController.dismiss()

    @Test
    fun aClosingSheetTakesNoMoreTaps() {
        var isOpen by mutableStateOf(true)
        var made = 0
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider {
                    Box(Modifier.fillMaxSize())
                    if (isOpen) PaperSheet(onDismissRequest = { isOpen = false }) {
                        PaperButton(onClick = {
                            made++
                            isOpen = false
                        }) { Text("Create") }
                    }
                }
            }
        }
        rule.waitForIdle()
        val at = rule.onNodeWithText("Create").getBoundsInRoot().run { Offset((left + right).value, (top + bottom).value) }
        rule.mainClock.autoAdvance = false
        repeat(6) {
            rule.onNode(isRoot()).performTouchInput {
                down(at)
                up()
            }
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
        }
        assertEquals(1, made)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Create").assertDoesNotExist()
    }

    @Test
    fun thePillButtonWorksOnlyOnce() {
        var undone = 0
        rule.setContent { PaperTabsTheme { PaperSheetProvider(pill = true) { Box(Modifier.fillMaxSize()) } } }
        PaperSonarController.show("Moved", actionLabel = "Undo", onAction = { undone++ })
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        repeat(4) {
            rule.onNodeWithText("Undo", useUnmergedTree = true).performClick()
            rule.mainClock.advanceTimeByFrame()
        }
        assertEquals(1, undone)
    }

    @Test
    fun leavingTheAppHappensOnceInABurst() {
        var now = 10_000L
        var left = 0
        val once = OnceInABurst { now }
        repeat(5) {
            once { left++ }
            now += 100
        }
        assertEquals(1, left)
        now += BURST_MS
        once { left++ }
        assertEquals(2, left)
        once.again()
        once { left++ }
        assertEquals(3, left)
    }
}
