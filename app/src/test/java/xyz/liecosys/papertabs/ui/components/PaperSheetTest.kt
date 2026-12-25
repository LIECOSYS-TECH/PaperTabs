package xyz.liecosys.papertabs.ui.components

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
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperSheetAndroid13Test : PaperSheetCases()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperSheetTargetTest : PaperSheetCases()
