// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.fadingColor

@Immutable
data class MorphStroke(
    val points: List<Offset>
)

@Immutable
data class MorphIconData(
    val name: String,
    val strokes: List<MorphStroke>,
    val viewportSize: Float = 24f
)

private val Nothing = MorphIconData("", emptyList())

private val HandMade = listOf("Trash", "Lock")

internal fun arePair(old: MorphIconData, new: MorphIconData) =
    HandMade.any { old.name.startsWith(it, ignoreCase = true) && new.name.startsWith(it, ignoreCase = true) }

private class IconChange(val from: MorphIconData, val to: MorphIconData, shape: List<IconLine>?) {
    val morph = if (from === to) null else IconMorph(
        shape ?: from.strokes.map { it.points },
        to.strokes.map { it.points },
        shape == null && arePair(from, to)
    )
}

private const val LID_MS = 400L

class Lid(val icon: MorphIconData, val tapped: () -> Unit)

@Composable
fun rememberLid(icon: MorphIconData): Lid {
    var taps by remember { mutableIntStateOf(0) }
    var isOpen by remember { mutableStateOf(false) }
    LaunchedEffect(taps) {
        if (taps == 0) return@LaunchedEffect
        isOpen = true
        delay(LID_MS)
        isOpen = false
    }
    return Lid(if (isOpen && icon === PaperIcons.MorphTrashIdle) PaperIcons.MorphTrashOpen else icon) { taps++ }
}

@Composable
fun MorphIcon(
    icon: MorphIconData,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Black,
    strokeWidth: Dp = ICON_STROKE.dp,
    drawsIn: Boolean = false
) {
    val color = fadingColor(tint, PaperMotion.icon(), label = "iconTint")
    var change by remember { mutableStateOf(if (drawsIn) IconChange(Nothing, icon, null) else IconChange(icon, icon, null)) }
    val progress = remember { Animatable(if (drawsIn) 0f else 1f) }
    val isReduced = rememberReducedMotion()

    LaunchedEffect(icon) {
        if (icon == change.to) {
            if (progress.value < 1f) progress.animateTo(1f, PaperMotion.icon())
            return@LaunchedEffect
        }
        if (isReduced) {
            change = IconChange(icon, icon, null)
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val part = progress.value
        val shape = change.morph?.takeIf { part < 1f }?.shapeAt(part.coerceIn(0f, 1f))
        progress.snapTo(0f)
        change = IconChange(change.to, icon, shape)
        progress.animateTo(1f, PaperMotion.icon())
    }

    val path = remember { Path() }
    val spoken = if (contentDescription == null) modifier else modifier.semantics { this.contentDescription = contentDescription }
    val isMirrored = (icon === PaperIcons.MorphBackArrow || icon === PaperIcons.MorphUndoArrow || icon === PaperIcons.MorphRedoArrow) &&
        LocalLayoutDirection.current == LayoutDirection.Rtl

    Canvas(modifier = if (isMirrored) spoken.graphicsLayer { this.scaleX = -1f } else spoken) {
        val now = change
        val wide = size.width / now.to.viewportSize
        val high = size.height / now.to.viewportSize
        val pen = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val part = progress.value
        if (now.morph == null || part >= 1f) {
            now.to.strokes.forEach { line ->
                path.reset()
                line.points.forEachIndexed { i, point ->
                    if (i == 0) path.moveTo(point.x * wide, point.y * high) else path.lineTo(point.x * wide, point.y * high)
                }
                drawPath(path, color.value, style = pen)
            }
            return@Canvas
        }
        now.morph.each(part.coerceIn(0f, 1f)) { points, start, end ->
            path.reset()
            for (i in start until end) {
                val x = points[2 * i] * wide
                val y = points[2 * i + 1] * high
                if (i == start) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color.value, style = pen)
        }
    }
}
