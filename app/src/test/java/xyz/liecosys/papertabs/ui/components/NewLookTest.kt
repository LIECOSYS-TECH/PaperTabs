// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewLookTest {
    @get:Rule
    val rule = createComposeRule()

    private var color by mutableStateOf(Color.Red)
    private var isLocked by mutableStateOf(false)
    private var look: NewLook? = null

    private fun show() {
        rule.setContent {
            PaperTabsTheme {
                PaperSheetProvider(pill = true, isLocked = isLocked) {
                    look = LocalNewLook.current
                    Box(Modifier.fillMaxSize().background(color))
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun startChange() {
        look!!.change(spreads = true) { color = Color.Blue }
        repeat(15) {
            if (look!!.picture == null) {
                rule.mainClock.advanceTimeByFrame()
                pixels()
                rule.waitForIdle()
            }
        }
        assertNotNull(look!!.picture)
    }

    private fun pixels() = rule.onRoot().captureToImage().toPixelMap()

    @Test
    fun theNewLookOpensInTheMiddleOverTheOldOne() {
        show()
        startChange()
        rule.mainClock.advanceTimeBy(140)
        val half = pixels()
        assertEquals(Color.Blue, half[180, 390])
        assertEquals(Color.Red, half[2, 2])
        rule.mainClock.advanceTimeBy(500)
        assertNull(look!!.picture)
        assertEquals(Color.Blue, pixels()[2, 2])
    }

    @Test
    fun lockingRemovesThePictureAtOnce() {
        show()
        startChange()
        isLocked = true
        repeat(3) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeByFrame()
        }
        assertNull(look!!.picture)
        assertEquals(Color.Blue, pixels()[2, 2])
    }

    @Test
    fun aSecondChangeInTheMiddleIsNeverLost() {
        show()
        startChange()
        look!!.change(spreads = false) { color = Color.Green }
        assertEquals(Color.Green, color)
    }
}
