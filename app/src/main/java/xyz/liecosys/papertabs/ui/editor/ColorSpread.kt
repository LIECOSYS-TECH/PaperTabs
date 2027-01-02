// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.ui.components.LastTap
import xyz.liecosys.papertabs.ui.components.farthestCorner
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal const val COLOR_SPREAD_MS = 620

private class Spread(val color: Color, val from: Offset?, start: Float) {
    val share = Animatable(start)
}

private class SpreadHost {
    var place: LayoutCoordinates? = null
    var wasLoaded = false
}

@Composable
internal fun Modifier.spreadingColor(color: Color, isLoaded: Boolean): Modifier {
    val base = this
    return key(PaperPalette.isDarkMode) {
        val host = remember { SpreadHost() }
        val spreads = remember { mutableStateListOf(Spread(color, null, 1f)) }
        val scope = rememberCoroutineScope()
        val reduced = rememberReducedMotion()
        LaunchedEffect(color, isLoaded) {
            val spreadsNow = host.wasLoaded && !reduced
            host.wasLoaded = isLoaded
            if (spreads.last().color == color) return@LaunchedEffect
            if (!spreadsNow) {
                spreads.add(Spread(color, null, 1f))
                spreads.removeRange(0, spreads.lastIndex)
                return@LaunchedEffect
            }
            val place = host.place?.takeIf { it.isAttached }
            val next = Spread(color, place?.let { LastTap.take()?.source?.boundsIn(it)?.center }, 0f)
            spreads.add(next)
            scope.launch {
                next.share.animateTo(1f, tween(COLOR_SPREAD_MS))
                val at = spreads.indexOf(next)
                if (at > 0) spreads.removeRange(0, at)
            }
        }
        base
            .onPlaced { host.place = it }
            .drawBehind {
                spreads.forEach { spread ->
                    val share = spread.share.value.coerceIn(0f, 1f)
                    val from = spread.from
                    when {
                        share >= 1f -> drawRect(spread.color)
                        from == null -> drawRect(spread.color, alpha = share)
                        else -> drawCircle(spread.color, farthestCorner(from, size) * share, from)
                    }
                }
            }
    }
}
