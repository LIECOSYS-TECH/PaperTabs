// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.unit.max
import kotlin.math.roundToInt
import kotlin.math.max
import androidx.compose.animation.core.snap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
fun TapeStrip(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(44.dp)
            .height(14.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(PaperPalette.TapeFill)
            .paperBorder(
                width = 1.dp,
                color = PaperPalette.TapeBorder,
                shape = RoundedCornerShape(3.dp)
            )
    )
}

@Composable
fun PaperCheckbox(
    checked: Boolean,
    onCheckedChange: (() -> Unit)?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 18.dp,
    tint: Color = PaperPalette.PrimaryInk,
    checkedFillColor: Color = PaperPalette.CheckboxCheckedFill
) {
    val reduced = rememberReducedMotion()
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.72f, stiffness = 900f),
        label = "checkboxProgress"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) checkedFillColor else tint.copy(alpha = 0.75f),
        animationSpec = tween(durationMillis = if (reduced) 0 else 140),
        label = "checkboxBorder"
    )

    val clickableModifier = if (onCheckedChange != null) {
        modifier
            .size(max(28.dp, boxSize))
            .paperPress(pressScale = 0.86f, hapticOnPress = false, role = Role.Checkbox, onClick = onCheckedChange)
    } else {
        modifier.size(boxSize)
    }

    Box(modifier = clickableModifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(boxSize)) {
            val strokePx = max(1f, (1.6.dp.toPx()).roundToInt().toFloat())
            val p = progress.coerceIn(0f, 1f)
            val radiusPx = (4.dp.toPx() + (size.minDimension / 2f - 4.dp.toPx()) * 0.3f * p)
            val fill = p.coerceIn(0f, 1f)
            if (fill > 0.01f) {
                drawRoundRect(
                    color = checkedFillColor.copy(alpha = fill),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            }
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = androidx.compose.ui.geometry.Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = strokePx)
            )
        }
        MorphIcon(
            icon = if (checked) PaperIcons.MorphTickCheck else PaperIcons.MorphTickDash,
            contentDescription = null,
            tint = Color.White.copy(alpha = progress.coerceIn(0f, 1f)),
            strokeWidth = (boxSize.value * 0.1f).dp,
            modifier = Modifier.size(boxSize)
        )
    }
}
