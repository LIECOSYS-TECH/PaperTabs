// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import xyz.liecosys.papertabs.ui.components.PartShape
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private val AtRest = RoundedCornerShape(PaperTokens.CornerMedium)

internal class CardSize { var last: Size? = null }

@Stable
internal class CardTurn(private val before: Size?, private val share: Animatable<Float, AnimationVector1D>, private val seen: CardSize) {
    fun shapeIn(size: Size, corner: Float): Shape =
        if (before == null || share.value >= 1f) AtRest else PartShape(Rect(Offset.Zero, sizeIn(size)), corner)

    val contentAlpha get() = ((share.value - 0.3f) / 0.7f).coerceIn(0f, 1f)

    fun sizeIn(size: Size): Size = if (before == null || share.value >= 1f) size else lerp(before, size, share.value)

    val middleShift: Float
        get() = seen.last?.let { (sizeIn(it).width - it.width) / 2f } ?: 0f

    fun keep(size: IntSize) {
        seen.last = size.toSize()
    }
}

@Composable
internal fun rememberCardTurn(isRow: Boolean): CardTurn {
    val seen = remember { CardSize() }
    val share = remember(isRow) { Animatable(if (seen.last == null) 1f else 0f) }
    LaunchedEffect(share) { share.animateTo(1f, PaperMotion.list()) }
    return remember(isRow) { CardTurn(seen.last, share, seen) }
}
