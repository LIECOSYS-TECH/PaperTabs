// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.border
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

fun Modifier.paperBorder(width: Dp, color: Color, shape: Shape): Modifier = composed {
    val density = LocalDensity.current
    val snapped = remember(width, density) {
        val px = with(density) { width.toPx() }.roundToInt().coerceAtLeast(1)
        with(density) { px.toDp() }
    }
    border(snapped, color, shape)
}
