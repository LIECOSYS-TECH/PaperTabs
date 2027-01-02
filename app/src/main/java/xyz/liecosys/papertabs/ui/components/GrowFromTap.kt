// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Stable
class TapSource {
    internal var place: LayoutCoordinates? = null
    internal var home: TapSource? = null
    internal var heir: Growth? = null
    internal var panel by mutableStateOf<Growth?>(null)

    internal val seen: Float
        get() = 1f - (panel?.cover ?: 0f)

    internal fun boundsIn(target: LayoutCoordinates): Rect? {
        val own = place?.takeIf { it.isAttached && !it.boundsInRoot().isEmpty }
        val found = own?.let { runCatching { target.localBoundingBoxOf(it, clipBounds = false) }.getOrNull() }
        return found ?: home?.boundsIn(target)
    }
}

internal class TapHost(val panel: TapSource, val standsIn: Boolean)

internal val LocalTapHost = staticCompositionLocalOf<TapHost?> { null }

internal class Tap(val source: TapSource, val host: TapHost?)

internal object LastTap {
    private const val FRESH_MS = 700L
    private var tap: Tap? = null
    private var at = 0L

    fun remember(source: TapSource, host: TapHost?) {
        source.home = host?.panel
        tap = Tap(if (host?.standsIn == true) host.panel else source, host)
        at = SystemClock.uptimeMillis()
    }

    fun take(): Tap? {
        val fresh = tap?.takeIf { SystemClock.uptimeMillis() - at < FRESH_MS }
        tap = null
        return fresh
    }
}

@Stable
internal class Growth {
    val share = Animatable(1f)
    var from by mutableStateOf<Rect?>(null)
    var isSolid by mutableStateOf(false)
    var isShown by mutableStateOf(false)

    val cover: Float
        get() = if (!isShown) 0f else if (isSolid) 1f else (share.value / 0.14f).coerceIn(0f, 1f)

    val content: Float
        get() = ((share.value - 0.25f) / 0.45f).coerceIn(0f, 1f)

    fun rect(size: Size): Rect {
        val full = Rect(0f, 0f, size.width, size.height)
        val start = from ?: return full
        return if (share.value >= 1f) full else lerp(start, full, share.value.coerceIn(0f, 1f))
    }

    suspend fun open(start: Rect?, spec: AnimationSpec<Float>) {
        from = start
        share.snapTo(if (start == null) 1f else 0f)
        isShown = true
        finish(spec)
    }

    suspend fun finish(spec: AnimationSpec<Float>) {
        share.animateTo(1f, spec)
        isSolid = false
    }

    suspend fun fold(end: Rect, spec: AnimationSpec<Float>) {
        isSolid = false
        from = end
        share.animateTo(0f, spec)
    }
}

private class GrowShape(private val rect: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(rect, CornerRadius(corner)))
}

private fun Density.cornerOf(source: Rect): Float =
    if (source.height <= 60.dp.toPx()) source.height / 2 else minOf(22.dp.toPx(), source.minDimension / 2)

@Composable
internal fun Modifier.growing(
    growth: Growth,
    color: Color,
    border: Color,
    topCorner: Dp,
    bottomCorner: Dp = topCorner,
    elevation: Dp = 0.dp,
    below: Dp = 0.dp
): Modifier {
    val path = remember { Path() }
    return this
        .graphicsLayer {
            alpha = growth.cover
            compositingStrategy = CompositingStrategy.ModulateAlpha
            if (elevation > 0.dp) {
                val rect = growth.rect(size)
                val p = growth.share.value.coerceIn(0f, 1f)
                val start = growth.from?.let { cornerOf(it) } ?: topCorner.toPx()
                shape = GrowShape(rect, start + (topCorner.toPx() - start) * p)
                shadowElevation = elevation.toPx() * p
                clip = false
            }
        }
        .drawWithContent {
            val p = growth.share.value.coerceIn(0f, 1f)
            val rect = growth.rect(size)
            val start = growth.from?.let { cornerOf(it) } ?: topCorner.toPx()
            val top = CornerRadius(start + (topCorner.toPx() - start) * p)
            val bottom = CornerRadius(start + (bottomCorner.toPx() - start) * p)
            path.rewind()
            path.addRoundRect(RoundRect(rect.copy(bottom = rect.bottom + below.toPx() * p), top, top, bottom, bottom))
            drawPath(path, color)
            clipPath(path) { this@drawWithContent.drawContent() }
            drawPath(path, border, style = Stroke(1.dp.toPx()))
        }
        .graphicsLayer {
            val rect = growth.rect(size)
            alpha = growth.content
            transformOrigin = TransformOrigin(0f, 0f)
            translationX = rect.left
            translationY = rect.top
            scaleX = rect.width / size.width.coerceAtLeast(1f)
            scaleY = scaleX
        }
}
