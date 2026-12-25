package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.test.longClick
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import org.junit.Assert.assertNotEquals
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import android.view.View
import android.view.HapticFeedbackConstants
import android.provider.Settings
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class PressTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun aButtonIsOneStopAndTheKeyboardReachesIt() {
        var presses = 0
        lateinit var mode: InputModeManager
        rule.setContent {
            mode = LocalInputModeManager.current
            Column {
                PaperButton(onClick = { presses++ }) { Text("Save") }
                PaperButton(onClick = {}, enabled = false) { Text("Later") }
                PaperRoundButton(PaperIcons.MorphMore, "More", { presses += 10 })
            }
        }
        rule.onNodeWithText("Save").assertHasClickAction()
        rule.onNodeWithText("Later").assertIsNotEnabled()
        rule.runOnIdle { mode.requestInputMode(InputMode.Keyboard) }
        rule.onNodeWithText("Save").requestFocus().performKeyInput { pressKey(Key.Enter) }
        rule.runOnIdle { assertEquals(1, presses) }
        rule.onNodeWithContentDescription("More").requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertEquals(11, presses) }
    }

    @Test
    fun aSmallRoundButtonReactsJustOutsideItsEdge() {
        var presses = 0
        rule.setContent {
            Box(Modifier.size(100.dp)) {
                Box(Modifier.size(26.dp).paperPress { presses++ }.clip(CircleShape).testTag("small"))
            }
        }
        rule.onNodeWithTag("small").performTouchInput { click(Offset(width + 8.dp.toPx(), height / 2f)) }
        rule.runOnIdle { assertEquals(1, presses) }
    }

    @Test
    fun aSwitchRowIsOneSwitch() {
        var isOn by mutableStateOf(false)
        rule.setContent { PaperSwitchRow("Haptics", isOn, about = "Vibrate") { isOn = it } }
        rule.onNodeWithText("Haptics").assertIsOff().performClick().assertIsOn()
        rule.onNodeWithText("Vibrate").performClick().assertIsOff()
    }

    @Test
    fun everyButtonGivesInByTheSameWay() {
        assertEquals(0.90f, pressedScale(28f, 4f), 0.001f)
        assertEquals(0.909f, pressedScale(44f, 4f), 0.001f)
        assertEquals(0.98f, pressedScale(200f, 4f), 0.001f)
        assertEquals(0.985f, pressedScale(900f, 4f), 0.001f)
        assertEquals(1f, pressedScale(0f, 4f), 0f)
    }

    @Test
    fun onlyALongPressBuzzes() {
        var presses = 0
        var held = 0
        lateinit var view: View
        rule.setContent {
            view = LocalView.current
            Column(Modifier.height(200.dp).verticalScroll(rememberScrollState()).testTag("list")) {
                repeat(20) { n -> Box(Modifier.size(100.dp).paperPress(onLongClick = { held++ }) { presses++ }.testTag("row $n")) }
            }
        }
        rule.onNodeWithTag("list").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertEquals(-1, shadowOf(view).lastHapticFeedbackPerformed())
        assertEquals(0, presses)
        rule.onNodeWithTag("row 15").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(1, presses) }
        assertEquals(-1, shadowOf(view).lastHapticFeedbackPerformed())
        rule.onNodeWithTag("row 15").performTouchInput { longClick() }
        rule.runOnIdle { assertEquals(1, held) }
        assertEquals(HapticFeedbackConstants.LONG_PRESS, shadowOf(view).lastHapticFeedbackPerformed())
    }

    private fun topOfPressedButton(isReduced: Boolean): Pair<Color, Color> {
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides isReduced) {
                Box(Modifier.size(100.dp).background(Color.Red).testTag("around")) {
                    Box(Modifier.size(100.dp).paperPress { }.background(Color.White).testTag("button"))
                }
            }
        }
        rule.onNodeWithTag("button").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
        val picture = rule.onNodeWithTag("around").captureToImage().toPixelMap()
        return picture[picture.width / 2, 0] to picture[picture.width / 2, picture.height / 2]
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theWholeButtonShrinks() {
        val (edge, middle) = topOfPressedButton(isReduced = false)
        assertEquals(Color.Red, edge)
        assertEquals(Color.White, middle)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun withoutAnimationsAPressDarkensInsteadOfShrinking() {
        val (edge, middle) = topOfPressedButton(isReduced = true)
        assertNotEquals(Color.Red, edge)
        assertNotEquals(Color.White, middle)
    }

    @Test
    fun removingAnimationsWorksWhileTheAppIsOpen() {
        val resolver = ApplicationProvider.getApplicationContext<android.app.Application>().contentResolver
        var seen = false
        rule.setContent { seen = observeReducedMotion() }
        rule.runOnIdle { assertEquals(false, seen) }
        try {
            listOf(0f to true, 1f to false).forEach { (scale, expected) ->
                Settings.Global.putFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, scale)
                resolver.notifyChange(Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE), null)
                shadowOf(Looper.getMainLooper()).idle()
                rule.waitForIdle()
                assertEquals(expected, seen)
            }
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
        }
    }
}
