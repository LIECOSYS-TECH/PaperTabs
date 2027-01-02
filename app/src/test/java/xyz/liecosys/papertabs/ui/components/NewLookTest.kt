// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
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
        look!!.change("blue", spreads = true) { color = Color.Blue }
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
        rule.mainClock.advanceTimeBy(NEW_LOOK_MS * 4L / 10)
        val half = pixels()
        assertEquals(Color.Blue, half[180, 390])
        assertEquals(Color.Red, half[2, 2])
        rule.mainClock.advanceTimeBy(NEW_LOOK_MS + 100L)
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

    private fun settle() = repeat(12) {
        rule.mainClock.advanceTimeBy(100)
        pixels()
        rule.waitForIdle()
    }

    @Test
    fun aSecondChangeInTheMiddleHurriesTheFirstAndWins() {
        show()
        startChange()
        look!!.change("green", spreads = false) { color = Color.Green }
        settle()
        settle()
        assertEquals(Color.Green, color)
        assertNull(look!!.picture)
        assertEquals(Color.Green, pixels()[2, 2])
    }

    @Test
    fun theSameChoiceAgainDoesNotHurryIt() {
        show()
        look!!.change("blue", spreads = true) { color = Color.Blue }
        repeat(100) {
            if (look!!.picture == null) {
                rule.waitForIdle()
                rule.onRoot().captureToImage()
                rule.mainClock.advanceTimeByFrame()
            }
        }
        repeat(4) {
            look!!.change("blue", spreads = true) { color = Color.Red }
            rule.mainClock.advanceTimeBy(80)
            rule.waitForIdle()
        }
        assertNotNull(look!!.picture)
        repeat(3) { settle() }
        assertEquals(Color.Blue, color)
    }

    @Test
    fun inABurstTheLastChoiceWins() {
        show()
        listOf(Color.Blue, Color.Green, Color.Yellow, Color.Magenta).forEach { wanted ->
            look!!.change(wanted, spreads = true) { color = wanted }
        }
        repeat(3) { settle() }
        assertEquals(Color.Magenta, color)
        assertEquals(Color.Magenta, pixels()[2, 2])
    }
}
