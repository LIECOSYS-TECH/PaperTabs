// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import android.view.MotionEvent
import android.view.Window
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

object OverlayGuard {
    private var isCovered = false

    fun hideOverlays(window: Window) {
        runCatching { window.setHideOverlayWindows(true) }
    }

    fun watch(event: MotionEvent) {
        isCovered = event.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED != 0
    }

    fun isTouchCovered(): Boolean = isCovered
}

fun Modifier.ignoreCoveredTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (OverlayGuard.isTouchCovered()) event.changes.forEach { it.consume() }
        }
    }
}
