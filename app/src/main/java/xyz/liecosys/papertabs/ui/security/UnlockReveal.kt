// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.hypot
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

class PadlockPlace {
    var bounds: Rect? = null
}

@Composable
fun UnlockReveal(isLocked: Boolean, padlock: PadlockPlace) {
    val isReduced = rememberReducedMotion()
    val open = remember { Animatable(0f) }
    var wasLocked by remember { mutableStateOf(isLocked) }
    LaunchedEffect(isLocked) {
        open.snapTo(0f)
        if (isLocked) {
            wasLocked = true
        } else if (wasLocked) {
            if (!isReduced) open.animateTo(1f, PaperMotion.back())
            wasLocked = false
        }
    }
    if (isLocked || !wasLocked || isReduced) return
    Canvas(Modifier.fillMaxSize()) {
        val start = padlock.bounds
        val center = start?.center ?: Offset(size.width / 2, size.height / 2)
        val first = (start?.width ?: 0f) / 2
        val last = hypot(maxOf(center.x, size.width - center.x), maxOf(center.y, size.height - center.y))
        val hole = Path().apply { addOval(Rect(center, first + (last - first) * open.value.coerceIn(0f, 1f))) }
        clipPath(hole, ClipOp.Difference) { drawRect(PaperPalette.BoardCanvas) }
    }
}
