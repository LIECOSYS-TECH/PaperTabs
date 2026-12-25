// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAKE_MS = 300L
private const val SPREAD_MS = 320
private const val FADE_MS = 200

internal val LocalNewLook = staticCompositionLocalOf<NewLook?> { null }

internal fun farthestCorner(from: Offset, size: Size): Float =
    Offset(maxOf(from.x, size.width - from.x), maxOf(from.y, size.height - from.y)).getDistance()

internal class NewLook(private val scope: CoroutineScope, private val layer: GraphicsLayer) {
    private val share = Animatable(0f)
    private var place: LayoutCoordinates? = null
    private var from: Offset? = null
    private var isBusy = false
    private var onDrawn: CompletableDeferred<Unit>? = null
    private var isTaking by mutableStateOf(false)
    internal var picture by mutableStateOf<ImageBitmap?>(null)
        private set
    internal var isHidden by mutableStateOf(false)
    internal var isReduced = false

    fun change(spreads: Boolean, apply: () -> Unit) {
        val tapped = LastTap.take()?.source
        val host = place?.takeIf { it.isAttached }
        if (isBusy || isReduced || host == null) {
            apply()
            return
        }
        isBusy = true
        scope.launch {
            var isApplied = false
            try {
                val old = take()
                isTaking = false
                share.snapTo(0f)
                from = if (spreads) tapped?.boundsIn(host)?.center ?: Offset(host.size.width / 2f, host.size.height / 2f) else null
                picture = old
                isApplied = true
                apply()
                if (old != null) share.animateTo(1f, tween(if (spreads) SPREAD_MS else FADE_MS))
            } finally {
                if (!isApplied) apply()
                isTaking = false
                picture = null
                isBusy = false
            }
        }
    }

    private suspend fun take(): ImageBitmap? = withTimeoutOrNull(TAKE_MS) {
        val drawn = CompletableDeferred<Unit>()
        onDrawn = drawn
        isTaking = true
        drawn.await()
        try {
            layer.toImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    fun letGo() {
        picture = null
    }

    val modifier = Modifier
        .onPlaced { place = it }
        .drawWithContent {
            if (isTaking) {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                onDrawn?.complete(Unit)
            } else {
                drawContent()
            }
            val old = picture?.takeUnless { isHidden } ?: return@drawWithContent
            val at = from
            if (at == null) {
                drawImage(old, alpha = 1f - share.value.coerceIn(0f, 1f))
            } else {
                val hole = Path().apply { addOval(Rect(at, farthestCorner(at, size) * share.value)) }
                clipPath(hole, ClipOp.Difference) { drawImage(old) }
            }
        }
}

@Composable
internal fun rememberNewLook(isLocked: Boolean): NewLook {
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val look = remember(scope, layer) { NewLook(scope, layer) }
    look.isReduced = rememberReducedMotion()
    LaunchedEffect(isLocked) {
        look.isHidden = isLocked
        if (isLocked) look.letGo()
    }
    return look
}
