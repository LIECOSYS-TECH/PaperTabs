// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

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

private const val SAMPLE_COUNT = 72

@Composable
fun MorphIcon(
    icon: MorphIconData,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Black,
    strokeWidth: Dp = ICON_STROKE.dp,
    springSpec: SpringSpec<Float> = spring(
        dampingRatio = 0.85f,
        stiffness = 2800f
    )
) {
    val animatedColor by animateColorAsState(
        targetValue = tint,
        animationSpec = tween(durationMillis = 120),
        label = "morphIconTint"
    )

    var fromIcon by remember { mutableStateOf(icon) }
    var toIcon by remember { mutableStateOf(icon) }
    val progress: Animatable<Float, AnimationVector1D> = remember { Animatable(1f) }

    val reduced = rememberReducedMotion()

    LaunchedEffect(icon) {
        if (icon != toIcon && reduced) {
            fromIcon = icon
            toIcon = icon
            progress.snapTo(1f)
        } else if (icon != toIcon) {

            val currentT = progress.value.coerceIn(0f, 1f)
            fromIcon = interpolateIcon(fromIcon, toIcon, currentT)
            toIcon = icon
            progress.snapTo(0f)
            progress.animateTo(targetValue = 1f, animationSpec = springSpec)
        }
    }

    val cachedFromResampled = remember(fromIcon) {
        fromIcon.strokes.map { resampleStroke(it.points) }
    }
    val cachedToResampled = remember(toIcon) {
        toIcon.strokes.map { resampleStroke(it.points) }
    }
    val reusablePath = remember { Path() }

    val semanticsMod = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }

    val isMirrored = icon === PaperIcons.MorphBackArrow && LocalLayoutDirection.current == LayoutDirection.Rtl

    Canvas(modifier = if (isMirrored) semanticsMod.graphicsLayer { this.scaleX = -1f } else semanticsMod) {
        val t = progress.value.coerceIn(0f, 1f)
        val rendered = if (t >= 0.999f) {
            cachedToResampled
        } else if (t <= 0.001f) {
            cachedFromResampled
        } else {
            morphResampledStrokes(cachedFromResampled, cachedToResampled, t)
        }

        val scaleX = size.width / toIcon.viewportSize
        val scaleY = size.height / toIcon.viewportSize
        val strokeStyle = Stroke(
            width = strokeWidth.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        for (pts in rendered) {
            if (pts.isEmpty()) continue
            reusablePath.reset()
            reusablePath.moveTo(pts[0].x * scaleX, pts[0].y * scaleY)
            for (i in 1 until pts.size) {
                reusablePath.lineTo(pts[i].x * scaleX, pts[i].y * scaleY)
            }
            drawPath(path = reusablePath, color = animatedColor, style = strokeStyle)
        }
    }
}

private fun interpolateIcon(a: MorphIconData, b: MorphIconData, t: Float): MorphIconData {
    if (t <= 0.001f) return a
    if (t >= 0.999f) return b
    val resA = a.strokes.map { resampleStroke(it.points) }
    val resB = b.strokes.map { resampleStroke(it.points) }
    val blended = morphResampledStrokes(resA, resB, t).map { MorphStroke(it) }
    return MorphIconData(
        name = "${a.name}->${b.name}",
        strokes = blended,
        viewportSize = b.viewportSize
    )
}

private fun morphResampledStrokes(
    fromStrokes: List<List<Offset>>,
    toStrokes: List<List<Offset>>,
    t: Float
): List<List<Offset>> {
    val maxCount = maxOf(fromStrokes.size, toStrokes.size)
    if (maxCount == 0) return emptyList()

    return List(maxCount) { idx ->
        val a = fromStrokes[idx.coerceAtMost(fromStrokes.lastIndex)]
        val b = toStrokes[idx.coerceAtMost(toStrokes.lastIndex)]
        interpolateStrokeProcrustes(a, b, t)
    }
}

private fun interpolateStrokeProcrustes(
    a: List<Offset>,
    b: List<Offset>,
    t: Float
): List<Offset> {
    val n = a.size
    val cA = centroid(a)
    val cB = centroid(b)

    var num = 0f
    var den = 0f
    for (i in 0 until n) {
        val ax = a[i].x - cA.x
        val ay = a[i].y - cA.y
        val bx = b[i].x - cB.x
        val by = b[i].y - cB.y
        num += ax * by - ay * bx
        den += ax * bx + ay * by
    }
    val theta = atan2(num, den)
    val c = Offset(
        x = cA.x + (cB.x - cA.x) * t,
        y = cA.y + (cB.y - cA.y) * t
    )

    val angleA = theta * t
    val angleB = -theta * (1f - t)
    val cosA = cos(angleA)
    val sinA = sin(angleA)
    val cosB = cos(angleB)
    val sinB = sin(angleB)

    return List(n) { i ->
        val ax = a[i].x - cA.x
        val ay = a[i].y - cA.y
        val rax = ax * cosA - ay * sinA
        val ray = ax * sinA + ay * cosA

        val bx = b[i].x - cB.x
        val by = b[i].y - cB.y
        val rbx = bx * cosB - by * sinB
        val rby = bx * sinB + by * cosB

        Offset(
            x = c.x + rax + (rbx - rax) * t,
            y = c.y + ray + (rby - ray) * t
        )
    }
}

private fun centroid(pts: List<Offset>): Offset {
    if (pts.isEmpty()) return Offset.Zero
    var sx = 0f
    var sy = 0f
    for (p in pts) {
        sx += p.x
        sy += p.y
    }
    return Offset(sx / pts.size, sy / pts.size)
}

private fun resampleStroke(points: List<Offset>): List<Offset> {
    if (points.isEmpty()) return List(SAMPLE_COUNT) { Offset.Zero }
    if (points.size == 1) return List(SAMPLE_COUNT) { points[0] }

    val cumDist = FloatArray(points.size)
    var total = 0f
    for (i in 1 until points.size) {
        total += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        cumDist[i] = total
    }
    if (total < 1e-4f) return List(SAMPLE_COUNT) { points[0] }

    val result = ArrayList<Offset>(SAMPLE_COUNT)
    var segIdx = 0
    for (s in 0 until SAMPLE_COUNT) {
        val targetDist = (s.toFloat() / (SAMPLE_COUNT - 1)) * total
        while (segIdx < points.size - 2 && cumDist[segIdx + 1] < targetDist) {
            segIdx++
        }
        val segStart = cumDist[segIdx]
        val segEnd = cumDist[segIdx + 1]
        val segLen = (segEnd - segStart).coerceAtLeast(1e-5f)
        val localT = ((targetDist - segStart) / segLen).coerceIn(0f, 1f)
        val p0 = points[segIdx]
        val p1 = points[segIdx + 1]
        result.add(
            Offset(
                x = p0.x + (p1.x - p0.x) * localT,
                y = p0.y + (p1.y - p0.y) * localT
            )
        )
    }
    return result
}
