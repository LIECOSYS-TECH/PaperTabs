// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.ui.components.paperPress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorSpreadTest {
    @get:Rule
    val rule = createComposeRule()

    private var color by mutableStateOf(Color.Red)
    private var isLoaded by mutableStateOf(true)

    private fun show() {
        rule.setContent {
            Box(Modifier.fillMaxSize().spreadingColor(color, isLoaded)) {
                Box(Modifier.align(Alignment.BottomCenter).size(48.dp).testTag("blue").paperPress { color = Color.Blue })
                Box(Modifier.align(Alignment.TopCenter).size(48.dp).testTag("green").paperPress { color = Color.Green })
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun pixels() = rule.onRoot().captureToImage().toPixelMap()

    @Test
    fun aSecondColorSpreadsOverTheFirst() {
        show()
        rule.onNodeWithTag("blue").performClick()
        rule.mainClock.advanceTimeBy(COLOR_SPREAD_MS / 2L)
        val first = pixels()
        assertEquals(Color.Blue, first[180, 730])
        assertEquals(Color.Red, first[180, 4])
        rule.onNodeWithTag("green").performClick()
        rule.mainClock.advanceTimeBy(COLOR_SPREAD_MS * 3L / 10)
        val second = pixels()
        assertEquals(Color.Green, second[180, 50])
        assertEquals(Color.Blue, second[180, 730])
        rule.mainClock.advanceTimeBy(COLOR_SPREAD_MS + 100L)
        assertEquals(Color.Green, pixels()[2, 777])
    }

    @Test
    fun aNoteThatIsStillLoadingShowsItsColorAtOnce() {
        isLoaded = false
        show()
        isLoaded = true
        color = Color.Blue
        repeat(3) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeByFrame()
        }
        assertEquals(Color.Blue, pixels()[2, 2])
    }
}
