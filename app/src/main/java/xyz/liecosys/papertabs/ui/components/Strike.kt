// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.fadingColor

private const val STRIKE_MS = 180
private const val ABOVE_BASELINE = 0.3f

internal class StruckRow(val from: Float, val to: Float, val y: Float)

@Stable
class Strike internal constructor(internal val share: Animatable<Float, *>) {
    internal var layout by mutableStateOf<TextLayoutResult?>(null)
    var color by mutableStateOf(Color.Unspecified)
        internal set

    val onLayout: (TextLayoutResult) -> Unit = { layout = it }

    val line: Modifier = Modifier.drawWithContent {
        drawContent()
        val text = layout ?: return@drawWithContent
        val part = share.value
        if (part <= 0f || text.layoutInput.text.isEmpty()) return@drawWithContent
        for (row in struckRows(rowsOf(text), part)) {
            drawLine(color, Offset(row.from, row.y), Offset(row.to, row.y), 1.3.dp.toPx(), StrokeCap.Round)
        }
    }
}

private fun rowsOf(text: TextLayoutResult): List<StruckRow> = List(text.lineCount) { row ->
    val size = with(text.layoutInput.density) { text.layoutInput.style.fontSize.toPx() }
    val y = text.getLineBaseline(row) - size * ABOVE_BASELINE
    val left = text.getLineLeft(row)
    val right = text.getLineRight(row)
    val runsLeft = text.getParagraphDirection(text.getLineStart(row)) == ResolvedTextDirection.Rtl
    if (runsLeft) StruckRow(right, left, y) else StruckRow(left, right, y)
}

internal fun struckRows(rows: List<StruckRow>, part: Float): List<StruckRow> {
    fun width(row: StruckRow) = abs(row.to - row.from)
    var left = rows.sumOf { width(it).toDouble() }.toFloat() * part.coerceIn(0f, 1f)
    return buildList {
        for (row in rows) {
            val width = width(row)
            if (left <= 0f) break
            if (width <= 0f) continue
            add(StruckRow(row.from, row.from + (row.to - row.from) * (left / width).coerceAtMost(1f), row.y))
            left -= width
        }
    }
}

@Composable
fun rememberStrike(isDone: Boolean): Strike {
    val share = remember { Animatable(if (isDone) 1f else 0f) }
    LaunchedEffect(isDone) { share.animateTo(if (isDone) 1f else 0f, tween(STRIKE_MS, easing = LinearEasing)) }
    val ink by fadingColor(if (isDone) PaperPalette.CheckedTextInk else PaperPalette.PrimaryInk, PaperMotion.fade(), label = "lineInk")
    return remember { Strike(share) }.also { it.color = ink }
}
