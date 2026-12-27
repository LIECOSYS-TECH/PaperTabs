// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import xyz.liecosys.papertabs.data.voice.barsOf
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private fun lerp(a: Float, b: Float, share: Float) = a + (b - a) * share
private fun part(value: Float, from: Float, to: Float) = PaperMotion.soft(((value - from) / (to - from)).coerceIn(0f, 1f))

private const val POINTS = 72

private val corners = listOf(Offset(-0.5f, -0.74f), Offset(0.78f, 0f), Offset(-0.5f, 0.74f))

private val triangle: List<Offset> = List(POINTS) { i ->
    val angle = 2.0 * PI * i / POINTS
    val dx = cos(angle).toFloat()
    val dy = sin(angle).toFloat()
    var reach = 2f
    for (edge in corners.indices) {
        val a = corners[edge]
        val e = corners[(edge + 1) % corners.size] - a
        val across = dx * e.y - dy * e.x
        if (across == 0f) continue
        val along = (a.x * e.y - a.y * e.x) / across
        val on = (a.x * dy - a.y * dx) / across
        if (along > 0f && on in 0f..1f) reach = minOf(reach, along)
    }
    Offset(dx * reach, dy * reach)
}

internal fun DrawScope.playGlyph(share: Float, half: Float, color: Color) {
    val melt = part(share, 0f, 0.45f)
    if (share < 0.4f) {
        val path = Path()
        triangle.forEachIndexed { i, from ->
            val angle = 2.0 * PI * i / POINTS
            val x = center.x + lerp(from.x, cos(angle).toFloat() * 0.5f, melt) * half
            val y = center.y + lerp(from.y, sin(angle).toFloat() * 0.5f, melt) * half
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color)
        drawPath(path, color, style = Stroke(half * 0.3f * (1f - melt), join = StrokeJoin.Round))
        return
    }
    val split = part(share, 0.38f, 0.7f)
    val grow = part(share, 0.56f, 1f)
    val apart = lerp(0f, 0.42f, split) * half
    val wide = lerp(lerp(1f, 0.62f, split), 0.38f, grow) * half
    val tall = lerp(lerp(1f, 0.66f, split), 1.5f, grow) * half
    for (side in listOf(-1f, 1f)) {
        drawRoundRect(color, Offset(center.x + side * apart - wide / 2f, center.y - tall / 2f), Size(wide, tall), CornerRadius(wide / 2f))
    }
}

@Composable
internal fun PlayButton(
    isPlaying: Boolean,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val share = remember { Animatable(if (isPlaying) 1f else 0f) }
    LaunchedEffect(isPlaying) { share.animateTo(if (isPlaying) 1f else 0f, PaperMotion.open()) }
    val ink = PaperPalette.PrimaryInk
    val paper = PaperPalette.SurfaceCard
    Box(
        modifier = modifier
            .size(48.dp)
            .paperPress(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(size).clip(CircleShape).background(ink)) {
            playGlyph(share.value.coerceIn(0f, 1f), this.size.minDimension * 0.24f, paper)
        }
    }
}

private val CURVE = 5.dp
private const val LEVEL_MS = 70

@Composable
internal fun VoiceWave(
    bars: String,
    share: Float,
    description: String,
    modifier: Modifier = Modifier,
    marks: List<Float> = emptyList(),
    shown: () -> Float = { share },
    onSeek: ((Float) -> Unit)? = null
) {
    val ink = PaperPalette.PrimaryInk
    val rest = PaperPalette.MutedOliveTaupe.copy(alpha = 0.45f)
    val seek by rememberUpdatedState(onSeek)
    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(share.coerceIn(0f, 1f), 0f..1f)
                if (onSeek != null) setProgress { seek?.invoke(it.coerceIn(0f, 1f)); true }
            }
            .then(
                if (onSeek == null) Modifier else Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val slid = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        if (slid != null) {
                            seek?.invoke(slid.position.x / size.width)
                            horizontalDrag(slid.id) { change ->
                                seek?.invoke((change.position.x / size.width).coerceIn(0f, 1f))
                                change.consume()
                            }
                        } else {
                            val still = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (still != null && !still.pressed && !still.isConsumed) seek?.invoke(still.position.x / size.width)
                        }
                    }
                }
            )
            .padding(horizontal = 4.dp)
    ) {
        val count = (size.width / CURVE.toPx()).toInt().coerceIn(8, bars.length.coerceAtLeast(16))
        val step = size.width / count
        val middle = size.height / 2f
        val levels = barsOf(bars.map { it - '0' }, count).map { it - '0' }.ifEmpty { List(count) { 0 } }
        val path = Path().apply {
            moveTo(0f, middle)
            for (i in 0 until count) {
                val level = levels[i]
                val height = lerp(0.06f, 0.95f, level / 9f) * middle * if (i % 2 == 0) -1f else 1f
                cubicTo(i * step + step * 0.35f, middle + height * 1.3f, i * step + step * 0.65f, middle + height * 1.3f, (i + 1) * step, middle)
            }
        }
        val line = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val at = size.width * shown().coerceIn(0f, 1f)
        drawPath(path, rest, style = line)
        clipRect(right = at) { drawPath(path, ink, style = line) }
        for (mark in marks) drawCircle(ink, 2.5.dp.toPx(), Offset(size.width * mark.coerceIn(0f, 1f), 3.dp.toPx()))
        if (onSeek != null) drawCircle(ink, 4.dp.toPx(), Offset(at, middle))
    }
}

@Composable
internal fun LiveWave(levels: List<Int>, elapsedMs: Long, modifier: Modifier = Modifier) {
    val ink = PaperPalette.PrimaryInk
    val late = remember { Animatable(0f) }
    val isReduced = rememberReducedMotion()
    LaunchedEffect(elapsedMs) {
        if (isReduced) return@LaunchedEffect
        late.snapTo((late.value + 1f).coerceAtMost(3f))
        late.animateTo(0f, tween(LEVEL_MS, easing = LinearEasing))
    }
    Canvas(modifier) {
        val step = 5.dp.toPx()
        val count = (size.width / step).toInt()
        val shown = levels.takeLast(count + 1)
        val start = size.width - (shown.size - late.value) * step
        clipRect { shown.forEachIndexed { i, level ->
            val height = lerp(3.dp.toPx(), size.height, level / 9f)
            drawLine(ink, Offset(start + i * step + step / 2f, (size.height - height) / 2f), Offset(start + i * step + step / 2f, (size.height + height) / 2f), 2.5.dp.toPx(), StrokeCap.Round)
        } }
    }
}
