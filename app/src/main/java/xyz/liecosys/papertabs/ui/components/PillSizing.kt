// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

internal val ICON_GAP = 10.dp
internal val MESSAGE_WIDTH = 120.dp
internal val MESSAGE_HEIGHT = 40.dp

internal class Sizing(val w: Float, val h: Float, val textW: Float, val maxTextW: Float, val wraps: Boolean)

internal fun textWidth(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    maxWidth: Float,
    writingScale: Float
): Float {
    val r = measurer.measure(
        AnnotatedString(text).branded(PaperPalette.isDarkMode, writingScale),
        style,
        constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1))
    )
    var right = 0f
    for (i in 0 until r.lineCount) right = max(right, r.getLineRight(i))
    return ceil(right) + 1f
}

internal fun measureToast(
    t: SonarToast,
    measurer: TextMeasurer,
    textStyle: TextStyle,
    actionStyle: TextStyle,
    density: Density,
    maxCardW: Float,
    writingScale: Float
): Sizing = with(density) {
    val iconW = if (t.morphIcon != null) (PaperTokens.IconMedium + ICON_GAP).toPx() else 0f
    val actionW = if (t.actionLabel != null && t.onAction != null) {
        10.dp.toPx() + textWidth(measurer, t.actionLabel, actionStyle, maxCardW, writingScale)
    } else 0f
    val maxText = (maxCardW - 34.dp.toPx() - iconW - actionW).coerceAtLeast(80.dp.toPx())
    val r = measurer.measure(
        AnnotatedString(t.text).branded(PaperPalette.isDarkMode, writingScale),
        textStyle,
        constraints = Constraints(maxWidth = maxText.toInt())
    )
    var right = 0f
    for (i in 0 until r.lineCount) right = max(right, r.getLineRight(i))
    val tw = ceil(right) + 1f
    val th = r.size.height.toFloat()
    Sizing(
        w = 34.dp.toPx() + iconW + tw + actionW,
        h = 24.dp.toPx() + max(th, 18.dp.toPx()),
        textW = tw,
        maxTextW = maxText,
        wraps = r.lineCount > 1
    )
}

internal class TextEdges(val prefix: String, val middle: String, val suffix: String)

internal fun textEdges(from: String, to: String): TextEdges {
    if (hasBrand(to)) return TextEdges("", to, "")
    val shorter = minOf(from.length, to.length)
    var head = 0
    while (head < shorter && from[head] == to[head]) head++
    var tail = 0
    while (tail < shorter - head && from[from.length - 1 - tail] == to[to.length - 1 - tail]) tail++
    return TextEdges(
        prefix = to.substring(0, head),
        middle = to.substring(head, to.length - tail),
        suffix = to.substring(to.length - tail)
    )
}

internal fun Modifier.sizedTo(width: () -> Float, height: (() -> Float)? = null): Modifier = layout { measurable, constraints ->
    val w = width().roundToInt().coerceAtLeast(0)
    val h = height?.invoke()?.roundToInt()?.coerceAtLeast(0)
    val placeable = measurable.measure(if (h == null) constraints.copy(minWidth = w, maxWidth = w) else Constraints.fixed(w, h))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
