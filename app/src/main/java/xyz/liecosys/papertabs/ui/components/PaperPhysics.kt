// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.gestures.detectTapGestures
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

fun Modifier.paperPress(
    enabled: Boolean = true,
    pressScale: Float = 0.92f,
    hapticOnPress: Boolean = true,
    showRipple: Boolean = false,
    role: Role? = Role.Button,
    onClick: () -> Unit
): Modifier = composed {
    val view = LocalView.current
    val sonarSource = remember { PaperSonarController.newSource() }
    val interactionSource = remember { MutableInteractionSource() }
    val rippleOrderPressed by interactionSource.collectIsPressedAsState()
    var downPressed by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)
    val isPressed = if (showRipple) rippleOrderPressed else downPressed

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 3200f
        ),
        label = "paperPressScale"
    )

    fun fire() {
        PaperSonarController.noteTouch(sonarSource)
        currentOnClick()
    }

    val base = this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }

    if (showRipple) {
        base.clickable(
            enabled = enabled,
            role = role,
            interactionSource = interactionSource,
            indication = androidx.compose.material3.ripple(),
            onClick = {
                if (hapticOnPress && FontStyleStore.hapticsEnabled.value) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                fire()
            }
        )
    } else {
        base
            .semantics {
                if (role != null) this.role = role
                if (enabled) {
                    onClick { fire(); true }
                } else {
                    disabled()
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        downPressed = true
                        if (hapticOnPress && FontStyleStore.hapticsEnabled.value) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            downPressed = false
                        }
                    },
                    onTap = { fire() }
                )
            }
    }
}

fun Modifier.paperSelected(selected: Boolean, label: String? = null): Modifier =
    semantics {
        this.selected = selected
        if (label != null) contentDescription = label
    }
