// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.settings.AppSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeelTest {
    @get:Rule
    val rule = createComposeRule()

    private val felt = mutableListOf<HapticFeedbackType>()
    private var isTicked by mutableStateOf(false)
    private var isOn by mutableStateOf(false)

    private fun show() {
        val recorder = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                felt += hapticFeedbackType
            }
        }
        rule.setContent {
            CompositionLocalProvider(LocalMotor provides recorder) {
                Column {
                    PaperCheckbox(isTicked, { isTicked = !isTicked }, label = "Milk")
                    PaperSwitchRow("Switch", isOn) { isOn = it }
                    PaperButton(onClick = {}) { Text("Button") }
                }
            }
        }
    }

    @Test
    fun ticksAndSwitchesAreFeltOnceAndButtonsNever() {
        show()
        rule.onNodeWithContentDescription("Milk").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Milk").performClick()
        rule.onNodeWithText("Switch").performClick()
        rule.onNodeWithText("Button").performClick()
        rule.waitForIdle()
        assertEquals(listOf(HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff, HapticFeedbackType.ToggleOn), felt)
    }

    @Test
    fun nothingIsFeltWithVibrationOff() {
        val app = ApplicationProvider.getApplicationContext<PaperTabsApp>()
        AppSettings.hapticsEnabled.set(app, false)
        try {
            show()
            rule.onNodeWithContentDescription("Milk").performClick()
            rule.waitForIdle()
            assertTrue(felt.isEmpty())
        } finally {
            AppSettings.hapticsEnabled.set(app, true)
        }
    }

    @Test
    fun theStrikeRunsRowByRowInReadingDirection() {
        val rows = listOf(StruckRow(0f, 100f, 10f), StruckRow(100f, 40f, 30f))
        assertEquals(listOf(0f to 40f), struckRows(rows, 0.25f).map { it.from to it.to })
        assertEquals(listOf(0f to 100f, 100f to 80f), struckRows(rows, 0.75f).map { it.from to it.to })
        assertEquals(listOf(0f to 100f, 100f to 40f), struckRows(rows, 1f).map { it.from to it.to })
        assertTrue(struckRows(rows, 0f).isEmpty())
    }
}
