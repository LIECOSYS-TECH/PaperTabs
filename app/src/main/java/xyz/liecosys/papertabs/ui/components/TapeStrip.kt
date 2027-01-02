// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import kotlin.math.max
import kotlin.math.roundToInt
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
fun TapeStrip(modifier: Modifier = Modifier, word: String? = null) {
    val shape = RoundedCornerShape(5.dp)
    val written by animateFloatAsState(if (word != null) 1f else 0f, PaperMotion.move(), label = "writtenTape")
    val kept = remember { arrayOfNulls<String>(1) }
    if (word != null) kept[0] = word
    val shown = word ?: kept[0].takeIf { written > 0.3f }
    Box(
        modifier = modifier
            .graphicsLayer { translationY = -5.dp.toPx() * written }
            .clip(shape)
            .background(lerp(PaperPalette.TapeFill, PaperPalette.WrittenTape, written.coerceIn(0f, 1f)))
            .paperBorder(width = 1.dp, color = PaperPalette.TapeBorder, shape = shape)
            .animateContentSize(PaperMotion.move())
            .defaultMinSize(minWidth = 44.dp, minHeight = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        if (shown != null) {
            Text(
                text = shown,
                style = MaterialTheme.typography.labelSmall,
                color = PaperPalette.PrimaryInk,
                maxLines = 1,
                modifier = Modifier
                    .clearAndSetSemantics { }
                    .padding(horizontal = 12.dp, vertical = 1.dp)
                    .graphicsLayer { alpha = written.coerceIn(0f, 1f) }
            )
        }
    }
}

@Composable
fun PaperCheckbox(
    checked: Boolean,
    onCheckedChange: (() -> Unit)?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 18.dp,
    tint: Color = PaperPalette.PrimaryInk,
    checkedFillColor: Color = PaperPalette.CheckboxCheckedFill,
    label: String? = null
) {
    val isReduced = rememberReducedMotion()
    val feel = rememberFeel()
    val share = animateFloatAsState(if (checked) 1f else 0f, if (isReduced) snap() else PaperMotion.tick(), label = "checkbox")
    val outer = if (onCheckedChange != null) {
        modifier
            .size(max(28.dp, boxSize))
            .semantics {
                toggleableState = ToggleableState(checked)
                if (label != null) contentDescription = label
            }
            .paperPress(role = Role.Checkbox) {
                feel.toggle(!checked)
                onCheckedChange()
            }
    } else {
        modifier.size(boxSize)
    }
    val tick = remember { PathMeasure().apply { setPath(tickPath(), false) } }
    val drawn = remember { Path() }

    Box(modifier = outer, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(boxSize)) {
            val part = share.value
            val sure = part.coerceIn(0f, 1f)
            val line = max(1f, (1.6.dp.toPx()).roundToInt().toFloat())
            val radius = size.minDimension * (0.34f + 0.048f * sure)
            if (sure > 0f) drawRoundRect(checkedFillColor.copy(alpha = sure), cornerRadius = CornerRadius(radius))
            drawRoundRect(
                color = lerp(tint.copy(alpha = 0.75f), checkedFillColor, sure),
                topLeft = Offset(line / 2f, line / 2f),
                size = Size(size.width - line, size.height - line),
                cornerRadius = CornerRadius(radius),
                style = Stroke(width = line)
            )
            if (sure <= 0f) return@Canvas
            drawn.reset()
            tick.getSegment(0f, tick.length * sure, drawn, true)
            val step = size.width / ICON_ROOM
            withTransform({
                scale(0.7f + 0.3f * part, 0.7f + 0.3f * part)
                scale(step, step, Offset.Zero)
            }) {
                drawPath(drawn, PaperPalette.CheckboxTick, style = Stroke(ICON_ROOM * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

private const val ICON_ROOM = 24f

private fun tickPath() = Path().apply {
    PaperIcons.MorphTickCheck.strokes.first().points.forEachIndexed { i, point ->
        if (i == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
    }
}
