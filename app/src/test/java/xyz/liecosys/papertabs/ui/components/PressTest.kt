package xyz.liecosys.papertabs.ui.components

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
}
