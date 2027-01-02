// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal const val NEW_LOOK_MS = 700
private const val FADE_MS = 420
private const val SETTLE_FRAMES = 3
private const val SOFT_EDGE = 0.22f
private const val HURRY_MS = 240

internal val LocalNewLook = staticCompositionLocalOf<NewLook?> { null }

internal fun farthestCorner(from: Offset, size: Size): Float =
    Offset(maxOf(from.x, size.width - from.x), maxOf(from.y, size.height - from.y)).getDistance()

internal class NewLook(private val scope: CoroutineScope, private val photo: PagePhoto) {
    private val share = Animatable(0f)
    private var place: LayoutCoordinates? = null
    private var from: Offset? = null
    var isBusy = false
        private set
    private class Wish(val start: () -> Unit, val apply: () -> Unit)

    private var next: Wish? = null
    private var goal: Any? = null
    private var motion: Job? = null
    internal var picture by mutableStateOf<ImageBitmap?>(null)
        private set
    internal var isHidden by mutableStateOf(false)
    internal var isReduced = false

    fun change(to: Any, spreads: Boolean, apply: () -> Unit) {
        if (isBusy && to == goal) return
        goal = to
        val tapped = LastTap.take()?.source
        val host = place?.takeIf { it.isAttached }
        if (isReduced || host == null) {
            next = null
            apply()
            return
        }
        if (isBusy) {
            next = Wish({ change(spreads, tapped, host, apply) }, apply)
            motion?.cancel()
            return
        }
        change(spreads, tapped, host, apply)
    }

    private fun change(spreads: Boolean, tapped: TapSource?, host: LayoutCoordinates, apply: () -> Unit) {
        isBusy = true
        scope.launch {
            var isApplied = false
            try {
                val old = photo.take()
                share.snapTo(0f)
                from = if (spreads) tapped?.boundsIn(host)?.center ?: Offset(host.size.width / 2f, host.size.height / 2f) else null
                picture = old
                isApplied = true
                apply()
                if (old != null) repeat(SETTLE_FRAMES) { withFrameNanos {} }
                if (old != null && next == null) {
                    motion = launch { share.animateTo(1f, tween(if (spreads) NEW_LOOK_MS else FADE_MS)) }
                    motion?.join()
                }
                if (old != null && share.value < 1f) share.animateTo(1f, tween(HURRY_MS))
            } finally {
                if (!isApplied) apply()
                picture = null
                motion = null
                isBusy = false
                next?.also { next = null }?.let { if (scope.isActive) it.start() else it.apply() }
            }
        }
    }

    fun letGo() {
        picture = null
    }

    val modifier = Modifier
        .onPlaced { place = it }
        .drawWithContent {
            drawContent()
            val old = picture?.takeUnless { isHidden } ?: return@drawWithContent
            val at = from
            if (at == null) {
                drawImage(old, alpha = 1f - share.value.coerceIn(0f, 1f))
            } else {
                val reach = farthestCorner(at, size)
                val outer = reach * (1f + SOFT_EDGE) * share.value.coerceIn(0f, 1f)
                val inner = (outer - reach * SOFT_EDGE).coerceAtLeast(0f)
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(Rect(Offset.Zero, size), Paint())
                    drawImage(old)
                    if (outer > 1f) {
                        val hole = Brush.radialGradient(
                            0f to Color.Black,
                            inner / outer to Color.Black,
                            1f to Color.Transparent,
                            center = at,
                            radius = outer
                        )
                        drawCircle(hole, outer, at, blendMode = BlendMode.DstOut)
                    }
                    canvas.restore()
                }
            }
        }
        .then(photo.modifier)
}

@Composable
internal fun rememberNewLook(isLocked: Boolean): NewLook {
    val scope = rememberCoroutineScope()
    val photo = rememberPagePhoto()
    val look = remember(scope, photo) { NewLook(scope, photo) }
    look.isReduced = rememberReducedMotion()
    LaunchedEffect(isLocked) {
        look.isHidden = isLocked
        if (isLocked) look.letGo()
    }
    return look
}
