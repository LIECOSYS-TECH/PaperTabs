// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import xyz.liecosys.papertabs.ui.theme.LocalWritingScale
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal const val BIN_OPEN_MS = 700L

@Composable
fun PaperSonarHost(modifier: Modifier = Modifier) {
    val toasts by PaperSonarController.toasts.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val view = LocalView.current
    val night = PaperPalette.isDarkMode
    val colors = remember(night) { SonarColors(night) }
    val reduced = rememberReducedMotion()
    val measurer = rememberTextMeasurer()
    val writingScale = LocalWritingScale.current
    var fanned by remember { mutableStateOf(false) }
    var hostW by remember { mutableFloatStateOf(0f) }
    var origin by remember { mutableStateOf(Offset.Zero) }

    val topInset = max(WindowInsets.statusBars.getTop(density), WindowInsets.displayCutout.getTop(density))
    val room by topPillRoom()
    val liveCount = toasts.count { !it.leaving }

    val feel = rememberFeel()
    val failed = toasts.firstOrNull()?.takeIf { it.source == SAVE_FAILED && !it.leaving }?.let { it.uid to it.version }
    LaunchedEffect(failed) { if (failed != null) feel(HapticFeedbackType.Reject) }
    LaunchedEffect(liveCount) { if (liveCount < 2) fanned = false }
    LaunchedEffect(fanned) {
        if (fanned) {
            delay(4000)
            fanned = false
        }
    }

    val textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.ink)
    val actionStyle = textStyle.copy(fontWeight = FontWeight.Bold, color = colors.action)

    val cut = remember(topInset, hostW, origin, view) {
        cutOf(view, hostW, origin, density)
    }

    Box(
        modifier = modifier.onGloballyPositioned {
            origin = it.positionInWindow()
            hostW = it.size.width.toFloat()
        }
    ) {
        val top = topInset + with(density) { messageTop(room).toPx() }
        val spot = with(density) { Size(MESSAGE_WIDTH.toPx(), MESSAGE_HEIGHT.toPx()) }
        SideEffect {
            PaperFolds.message = if (hostW > 0f) Rect(Offset(hostW / 2f - spot.width / 2f, top), spot) else null
        }
        FoldingCards()
        if (hostW > 0f && toasts.isNotEmpty()) {
            val maxCardW = min(hostW - 32.dp.value * density.density, 420.dp.value * density.density)
            val sizes = remember(toasts, maxCardW, textStyle, actionStyle) {
                toasts.associate { it.uid to measureToast(it, measurer, textStyle, actionStyle, density, maxCardW, writingScale) }
            }
            val gap = with(density) { 8.dp.toPx() }
            val fanOffsets = remember(toasts, sizes) {
                var acc = 0f
                toasts.map { t ->
                    val o = acc
                    acc += sizes[t.uid]!!.h + gap
                    o
                }
            }
            for (i in toasts.indices.reversed()) {
                val t = toasts[i]
                key(t.uid) {
                    SonarCard(
                        toast = t,
                        index = i,
                        sizing = sizes[t.uid]!!,
                        fanned = fanned,
                        fanDy = fanOffsets[i],
                        screenCx = hostW / 2f,
                        topPx = top,
                        cut = cut,
                        colors = colors,
                        reduced = reduced,
                        textStyle = textStyle,
                        actionStyle = actionStyle,
                        isFront = i == 0,
                        canFan = liveCount > 1,
                        onFan = { fanned = it },
                        textWidthOf = { msg -> textWidth(measurer, msg, textStyle, sizes[t.uid]!!.maxTextW, writingScale) }
                    )
                }
            }
        }
    }
}

private fun cutOf(view: View, hostWidth: Float, origin: Offset, density: Density): Cut {
    val hole = ViewCompat.getRootWindowInsets(view)?.displayCutout?.boundingRects.orEmpty()
        .filter { it.exactCenterY() < view.height / 4f }
        .minByOrNull { abs(it.exactCenterX() - view.width / 2f) }
    return with(density) {
        if (hole != null) {
            val d = min(hole.width(), hole.height()).toFloat().coerceIn(6.dp.toPx(), 22.dp.toPx())
            Cut(hole.exactCenterX() - origin.x, hole.exactCenterY() - origin.y, d)
        } else {
            Cut(hostWidth / 2f, 8.dp.toPx(), 10.dp.toPx())
        }
    }
}
