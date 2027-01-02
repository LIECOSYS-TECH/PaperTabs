// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.voice.BARS
import xyz.liecosys.papertabs.data.voice.VoiceWaves
import xyz.liecosys.papertabs.data.voice.averages
import xyz.liecosys.papertabs.data.voice.barsOf
import xyz.liecosys.papertabs.data.voice.isOldWave
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.data.voice.levelsOf
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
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

@Composable
internal fun VoiceTime(ms: Long, style: TextStyle, modifier: Modifier = Modifier, longestMs: Long = ms) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val shape = lengthText(maxOf(ms, longestMs)).map { if (it.isDigit()) '0' else it }.joinToString("")
    val width = remember(shape, style, measurer, density) {
        with(density) { ('0'..'9').maxOf { measurer.measure(shape.replace('0', it), style, softWrap = false).size.width }.toDp() }
    }
    Text(lengthText(ms), style = style, maxLines = 1, softWrap = false, modifier = modifier.width(width))
}

private val CURVE = 5.dp
private const val BEND = 0.35f
private const val LEVEL_MS = 70

@Composable
internal fun rememberBars(picture: Picture): String {
    val bars = picture.voice?.bars.orEmpty()
    val shown = VoiceWaves.barsOf(picture.blob, bars)
    val context = LocalContext.current
    val isOld = isOldWave(shown)
    LaunchedEffect(picture.blob, isOld) {
        if (isOld) VoiceWaves.measure((context.applicationContext as PaperTabsApp).repository.pictures, picture)
    }
    return shown
}

internal class WaveShape(private val levels: FloatArray) {
    private fun height(bar: Int) = lerp(0.06f, 1f, levels[bar] / 9f) * if (bar % 2 == 0) -1f else 1f

    fun yAt(share: Float): Float {
        val place = share.coerceIn(0f, 1f) * levels.size
        val bar = place.toInt().coerceAtMost(levels.size - 1)
        val x = place - bar
        var low = 0f
        var high = 1f
        repeat(16) {
            val t = (low + high) / 2f
            val back = 1f - t
            if (3f * back * back * t * BEND + 3f * back * t * t * (1f - BEND) + t * t * t < x) low = t else high = t
        }
        return 4f * low * (1f - low) * height(bar)
    }

    fun path(width: Float, middle: Float, tall: Float) = Path().apply {
        val step = width / levels.size
        moveTo(0f, middle)
        for (bar in levels.indices) {
            val y = middle + height(bar) * tall * 4f / 3f
            cubicTo((bar + BEND) * step, y, (bar + 1f - BEND) * step, y, (bar + 1f) * step, middle)
        }
    }
}

@Composable
internal fun VoiceWave(
    bars: String,
    share: Float,
    description: String,
    modifier: Modifier = Modifier,
    marks: List<Float> = emptyList(),
    shown: () -> Float = { share },
    seeksOnTap: Boolean = true,
    onSeek: ((Float) -> Unit)? = null
) {
    val ink = PaperPalette.PrimaryInk
    val rest = PaperPalette.MutedOliveTaupe.copy(alpha = 0.45f)
    val seek by rememberUpdatedState(onSeek)
    var held by remember { mutableFloatStateOf(-1f) }
    val isReduced = rememberReducedMotion()
    val target = remember(bars) { averages(levelsOf(bars), BARS) }
    val last = remember { arrayOf(target) }
    val turned = remember { Animatable(1f) }
    val from = remember(target) { last[0] }
    LaunchedEffect(target) {
        if (from !== target) {
            turned.snapTo(0f)
            last[0] = target
            turned.animateTo(1f, PaperMotion.move())
        }
    }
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
                            try {
                                held = (slid.position.x / size.width).coerceIn(0f, 1f)
                                val isDone = horizontalDrag(slid.id) { change ->
                                    held = (change.position.x / size.width).coerceIn(0f, 1f)
                                    change.consume()
                                }
                                if (isDone) seek?.invoke(held)
                            } finally {
                                held = -1f
                            }
                        } else if (seeksOnTap) {
                            val still = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (still != null && !still.pressed && !still.isConsumed) seek?.invoke(still.position.x / size.width)
                        }
                    }
                }
            )
            .padding(horizontal = 4.dp)
    ) {
        val count = (size.width / CURVE.toPx()).toInt().coerceIn(8, BARS)
        val middle = size.height / 2f
        val tall = middle - 2.dp.toPx()
        val grown = if (last[0] === target) turned.value else 0f
        val shape = WaveShape(averages(FloatArray(BARS) { lerp(from[it], target[it], grown) }, count))
        val path = shape.path(size.width, middle, tall)
        val line = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val place = (if (held >= 0f) held else shown()).coerceIn(0f, 1f)
        val at = size.width * place
        drawPath(path, rest, style = line)
        clipRect(right = at) { drawPath(path, ink, style = line) }
        for (mark in marks) drawCircle(ink, 2.5.dp.toPx(), Offset(size.width * mark.coerceIn(0f, 1f), 3.dp.toPx()))
        if (onSeek != null || place > 0f) {
            val y = if (isReduced) middle else middle + shape.yAt(place) * tall
            drawCircle(ink, (if (onSeek != null) 4.dp else 3.dp).toPx(), Offset(at, y))
        }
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
            drawLine(
                ink,
                Offset(start + i * step + step / 2f, (size.height - height) / 2f),
                Offset(start + i * step + step / 2f, (size.height + height) / 2f),
                2.5.dp.toPx(),
                StrokeCap.Round
            )
        } }
    }
}
