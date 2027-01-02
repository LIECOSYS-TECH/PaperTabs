// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange

const val HOLD_TO_DRAG_MS = 500L

suspend fun AwaitPointerEventScope.awaitHold(
    down: PointerInputChange,
    pass: PointerEventPass = PointerEventPass.Main,
    onTap: (() -> Unit)? = null
): Offset? {
    var last = down.position
    val released = withTimeoutOrNull(HOLD_TO_DRAG_MS) {
        while (true) {
            val change = awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id }
            if (onTap != null && change != null && !change.pressed && !change.isConsumed) {
                change.consume()
                onTap()
                break
            }
            if (change == null || !change.pressed || change.isConsumed) break
            last = change.position
            if ((last - down.position).getDistance() > viewConfiguration.touchSlop) break
        }
        true
    }
    return if (released == null) last else null
}
