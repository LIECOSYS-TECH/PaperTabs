// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import xyz.liecosys.papertabs.data.settings.AppSettings

internal val LocalMotor = staticCompositionLocalOf<HapticFeedback?> { null }

private val Kinds = mapOf(
    HapticFeedbackType.ToggleOn to HapticFeedbackConstantsCompat.TOGGLE_ON,
    HapticFeedbackType.ToggleOff to HapticFeedbackConstantsCompat.TOGGLE_OFF,
    HapticFeedbackType.LongPress to HapticFeedbackConstantsCompat.LONG_PRESS,
    HapticFeedbackType.SegmentFrequentTick to HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK,
    HapticFeedbackType.GestureEnd to HapticFeedbackConstantsCompat.GESTURE_END,
    HapticFeedbackType.GestureThresholdActivate to HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE,
    HapticFeedbackType.Confirm to HapticFeedbackConstantsCompat.CONFIRM,
    HapticFeedbackType.Reject to HapticFeedbackConstantsCompat.REJECT
)

private class PhoneMotor(private val view: View) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        ViewCompat.performHapticFeedback(view, Kinds.getValue(hapticFeedbackType))
    }
}

class Feel(private val motor: HapticFeedback) {
    operator fun invoke(type: HapticFeedbackType) {
        if (AppSettings.hapticsEnabled.value) motor.performHapticFeedback(type)
    }

    fun toggle(isOn: Boolean) = invoke(if (isOn) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
}

@Composable
fun rememberFeel(): Feel {
    val view = LocalView.current
    val motor = LocalMotor.current
    return remember(view, motor) { Feel(motor ?: PhoneMotor(view)) }
}
