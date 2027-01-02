// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnlockRevealTest {
    @get:Rule
    val rule = createComposeRule()

    private var isLocked by mutableStateOf(true)
    private var taps = 0

    private fun pixels() = rule.onNodeWithTag("app").captureToImage().toPixelMap().let { it[it.width / 2, it.height / 2] to it[2, 2] }

    @Test
    fun aCircleOpensAfterUnlockingAndTapsWorkAtOnce() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Box(Modifier.size(200.dp).background(Color.Red).clickable { taps++ }.testTag("app")) {
                UnlockReveal(isLocked, PadlockPlace().apply { bounds = Rect(Offset(100f, 100f), 20f) })
            }
        }
        rule.mainClock.advanceTimeBy(100)
        rule.runOnUiThread { isLocked = false; Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(64)
        val (middle, corner) = pixels()
        assertEquals(Color.Red, middle)
        assertNotEquals(Color.Red, corner)
        rule.onNodeWithTag("app").performTouchInput { click(Offset(3f, 3f)) }
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(1, taps)
        assertEquals(Color.Red, pixels().second)
    }
}
