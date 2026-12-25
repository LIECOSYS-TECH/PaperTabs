package xyz.liecosys.papertabs.ui.components

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetBackTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var back: OnBackPressedDispatcher
    private var screenBacks = 0
    private var isOpen by mutableStateOf(false)
    private var isWritten by mutableStateOf(false)
    private val held = mutableListOf<SheetExit>()

    @After
    fun forget() = PaperSonarController.dismiss()

    private fun show(pill: Boolean = false) {
        rule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            PaperSheetProvider(pill = pill) {
                if (isOpen) {
                    PaperSheet({ isOpen = false }, canDismiss = { !isWritten }, onHeld = { held += it }) {
                        Column(Modifier.height(300.dp)) { Text("Sheet body") }
                    }
                }
                BackHandler { screenBacks++ }
            }
        }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
    }

    private fun goBack() {
        rule.runOnIdle { back.onBackPressed() }
        settle()
    }

    @Test
    fun backClosesTheSheetAndThenTheScreen() {
        show()
        isOpen = true
        settle()
        rule.onNodeWithText("Sheet body").assertIsDisplayed()
        goBack()
        assertFalse(isOpen)
        assertEquals(0, screenBacks)
        goBack()
        assertEquals(1, screenBacks)
    }

    @Test
    fun aSheetWithTextStaysAndAsks() {
        show()
        isOpen = true
        isWritten = true
        settle()
        val top = rule.onNodeWithText("Sheet body").fetchSemanticsNode().boundsInRoot.top
        rule.onNodeWithText("Sheet body").performTouchInput { swipeDown(startY = 0f, endY = 500f) }
        settle()
        goBack()
        rule.onRoot().performTouchInput { down(Offset(20f, 20f)); up() }
        settle()
        assertTrue(isOpen)
        assertEquals(listOf(SheetExit.Swipe, SheetExit.Back, SheetExit.TapOutside), held)
        assertEquals(top, rule.onNodeWithText("Sheet body").fetchSemanticsNode().boundsInRoot.top, 1f)
        isWritten = false
        goBack()
        assertFalse(isOpen)
    }

    @Test
    fun closingForTheLockReachesEveryScreen() {
        show()
        isOpen = true
        settle()
        rule.runOnIdle { PaperSheetRegistry.closeForLock() }
        settle()
        assertFalse(isOpen)
    }

    @Test
    fun messagesSitAtTheBottom() {
        show(pill = true)
        rule.runOnIdle { PaperSonarController.show("Hello there", key = "test") }
        settle()
        val height = rule.onRoot().fetchSemanticsNode().size.height
        val pill = rule.onNodeWithText("Hello there").fetchSemanticsNode().boundsInRoot
        assertTrue("$pill of $height", pill.top > height * 0.8f && pill.bottom <= height)
        rule.runOnIdle { PaperSonarController.liftAbove(84.dp) }
        settle()
        val lifted = rule.onNodeWithText("Hello there").fetchSemanticsNode().boundsInRoot
        assertEquals(pill.top - with(rule.density) { 76.dp.toPx() }, lifted.top, 2f)
        rule.runOnIdle { PaperSonarController.rest() }
    }
}
