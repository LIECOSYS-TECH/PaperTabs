package xyz.liecosys.papertabs.ui.components

import org.robolectric.Shadows.shadowOf
import org.junit.Assert.assertFalse
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.BackEventCompat
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

abstract class PaperSheetCases {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun aSheetGrowsOutOfTheButtonUntilItIsWhole() {
        var open by mutableStateOf(false)
        var sheets: PaperSheetList? = null
        rule.setContent {
            PaperSheetProvider {
                sheets = LocalPaperSheets.current
                Box(Modifier.size(80.dp).paperPress { open = true }) { Text("Open me") }
                if (open) PaperSheet(onDismissRequest = { open = false }) { Text("Sheet body") }
            }
        }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Open me").performClick()
        rule.mainClock.advanceTimeBy(100)
        val growth = checkNotNull(sheets).entries.single().growth
        assertTrue("${growth.share.value}", growth.share.value in 0.01f..0.99f)
        rule.mainClock.advanceTimeBy(1_500)
        assertEquals(1f, growth.share.value, 0f)
    }

    @Test
    fun dialogOpensOnClick() {
        var open by mutableStateOf(false)
        rule.setContent {
            PaperSheetProvider(pill = true) {
                Box(Modifier.size(200.dp).paperPress { open = true }) { Text("Open me") }
                if (open) {
                    PaperAlertDialog(
                        onDismissRequest = { open = false },
                        title = { Text("Sheet title") },
                        text = { Text("Sheet body") },
                        confirmButton = { Text("OK") }
                    )
                }
            }
        }
        rule.onNodeWithText("Open me").performClick()
        rule.mainClock.advanceTimeBy(2000)
        rule.onNodeWithText("Sheet body").assertIsDisplayed()
    }

    private var isOpen by mutableStateOf(true)
    private lateinit var list: PaperSheetList
    private lateinit var back: OnBackPressedDispatcher

    private fun openSheet(isReduced: Boolean = false) {
        rule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            CompositionLocalProvider(LocalReducedMotion provides isReduced) {
                PaperSheetProvider {
                    list = checkNotNull(LocalPaperSheets.current)
                    if (isOpen) PaperSheet({ isOpen = false }) { Box(Modifier.fillMaxWidth().height(300.dp)) { Text("Sheet body") } }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
    }

    private fun top() = rule.onNodeWithText("Sheet body").fetchSemanticsNode().positionInRoot.y

    private fun swipe(step: (OnBackPressedDispatcher) -> Unit) {
        rule.runOnUiThread { step(back) }
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeByFrame()
        }
    }

    @Test
    fun aSheetGivesWayToABackSwipeAndComesBackWhenCancelled() {
        openSheet()
        val rest = top()
        swipe { it.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT)) }
        swipe { it.dispatchOnBackProgressed(BackEventCompat(90f, 300f, 0.5f, BackEventCompat.EDGE_LEFT)) }
        assertTrue("${top()} from $rest", top() > rest + 5f && top() < rest + 60f)
        swipe { it.dispatchOnBackCancelled() }
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(rest, top(), 0.5f)
        assertTrue(isOpen)
    }

    private fun drag(share: Float) = rule.onNodeWithText("Sheet body").performTouchInput {
        down(center)
        repeat(20) { moveBy(Offset(0f, 300.dp.toPx() * share / 20), delayMillis = 60) }
        up()
    }

    @Test
    fun aSheetCanBePulledDownWithoutAnimationsToo() {
        openSheet(isReduced = true)
        drag(0.15f)
        rule.mainClock.advanceTimeBy(1_000)
        assertTrue(isOpen)
        drag(0.6f)
        rule.mainClock.advanceTimeBy(1_000)
        assertFalse(isOpen)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperSheetAndroid13Test : PaperSheetCases()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperSheetTargetTest : PaperSheetCases()
