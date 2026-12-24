package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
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
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperSheetAndroid13Test : PaperSheetCases()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperSheetTargetTest : PaperSheetCases()
