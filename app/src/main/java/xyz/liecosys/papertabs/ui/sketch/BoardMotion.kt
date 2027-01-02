// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Poured
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchBucket
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private const val MORPH_MS = 260
private const val QUICK_MS = 280
private const val SPREAD_MS = 320
private const val CROSS_MS = 180
private const val CROSS_WAIT_MS = 1_000L
private const val SLOW_MS = 150L
private const val MOST_TRIES = 3
private const val PUSH_WAIT_MS = 200L
private const val PUSH_SPEED = 520.0
private const val GLIDE_MS = 600

@Composable
internal fun BoardMotion(
    session: SketchSession,
    films: SketchFilms,
    morph: Animatable<Float, AnimationVector1D>,
    isReduced: Boolean,
    calls: () -> BoardCalls
) {
    val density = LocalDensity.current.density
    LaunchedEffect(session.morphing) {
        if (session.morphing == null) return@LaunchedEffect
        if (!isReduced) {
            morph.snapTo(0f)
            morph.animateTo(1f, tween(MORPH_MS))
        }
        session.morphing = null
    }
    val isDarkNow by rememberUpdatedState(boardIsDark(session))
    LaunchedEffect(session.flight) {
        val flight = session.flight ?: return@LaunchedEffect films.expect(null)
        session.fly(flight, films, isReduced) { isDarkNow }
        session.flight = null
    }
    LaunchedEffect(session.pours.firstOrNull()) {
        val pour = session.pours.firstOrNull() ?: return@LaunchedEffect
        val slow = launch {
            delay(SLOW_MS)
            pour.isSlow = true
        }
        session.pour(pour, films, density, calls)
        slow.cancel()
        session.pours = session.pours - pour
    }
    LaunchedEffect(session.spreading) {
        val now = session.spreading ?: return@LaunchedEffect
        snapshotFlow { (films.shown?.revision ?: -1L) >= now.revision }.first { it }
        if (!isReduced) now.grown.animateTo(1f, tween(SPREAD_MS))
        if (session.spreading === now) session.spreading = null
    }
    LaunchedEffect(session.edgePush != null) {
        if (session.edgePush == null) return@LaunchedEffect
        delay(PUSH_WAIT_MS)
        var last = 0L
        while (true) withFrameNanos { now ->
            val push = session.edgePush
            val view = session.view
            if (last != 0L && push != null && view != null) {
                val far = (now - last) / 1e9 * PUSH_SPEED * density
                session.view = view.moved(-push.first * far, -push.second * far)
                (session.running as? PickTouch)?.again()
            }
            last = now
        }
    }
    LaunchedEffect(session.glide) {
        val (fastX, fastY) = session.glide ?: return@LaunchedEffect Unit.also { session.glideTo = null }
        session.glideTo = session.view?.moved(fastX * GLIDE_MS / 3_000.0, fastY * GLIDE_MS / 3_000.0)
        var gone = 0.0
        Animatable(0f).animateTo(1f, tween(GLIDE_MS, easing = LinearEasing)) {
            val left = (1.0 - value).pow(3)
            val far = (1 - left) * GLIDE_MS / 3_000
            session.view = session.view?.moved(fastX * (far - gone), fastY * (far - gone))
            gone = far
        }
        session.glide = null
    }
    LaunchedEffect(session.seeking) {
        val now = session.seeking ?: return@LaunchedEffect
        val found = withContext(Dispatchers.Default) { SketchEdits.chosenBy(now.items, now.item, now.pixel) }
        if (session.chosen == now.chosen && session.sketch.items === now.items) session.chosen = now.chosen + found
        session.seeking = null
    }
}

private suspend fun SketchSession.fly(flight: Flight, films: SketchFilms, isReduced: Boolean, isDark: () -> Boolean) {
    val session = this
    val to = flight.to
    val from = session.view
    val seen = films.shown
    if (from == null || (isReduced && seen == null)) {
        session.view = to
    } else if (isReduced && seen != null) {
        val crossing = Crossing(seen, from)
        session.crossing = crossing
        try {
            session.view = to
            withTimeoutOrNull(CROSS_WAIT_MS) { snapshotFlow { films.shown?.base?.view == to }.first { it } }
            crossing.share.animateTo(1f, tween(CROSS_MS))
        } finally {
            if (session.crossing === crossing) session.crossing = null
        }
    } else {
        val far = abs(ln(to.scale / from.scale))
        val tour = if (flight.isTour) from.tour(to, session.width, session.height) else null
        val lasts = tour?.lasts ?: if (flight.isQuick) QUICK_MS else (320 + far * 60).toInt().coerceAtMost(1_100)
        val at: (Double) -> SketchView = { share ->
            tour?.at(share) ?: from.toward(to, PaperMotion.soft(FastOutSlowInEasing.transform(share.toFloat())).toDouble())
        }
        if (flight.waitsMs > 0) {
            films.expect(to)
            delay(flight.waitsMs)
        }
        films.travel(isDark(), to, lasts, flight.isTour, at) { session.view = it }
    }
}

private suspend fun SketchSession.pour(pour: Pour, films: SketchFilms, density: Float, calls: () -> BoardCalls) {
    val session = this
    val isStopped = { pour !in session.pours }
    val view = pour.view
    val shown = view.shown(session.width, session.height)
    val dp = density / view.scale
    withTimeoutOrNull(CROSS_WAIT_MS) { snapshotFlow { films.shown?.items === session.sketch.items }.first { it } }
    for (attempt in 1..MOST_TRIES) {
        val from = session.sketch
        val (done, opening) = withContext(Dispatchers.Default) {
            val isKnown = pour.sweep?.areas?.any { it.holds(pour.x, pour.y) } == true
            val done = if (isKnown) null else SketchBucket.pour(
                from.items, pour.x, pour.y, shown, dp, pour.color, from.nextId, isStopped, onlyAreas = pour.sweep != null
            )
            done to if (done == null && pour.sweep == null) SketchBucket.opening(from.items, pour.x, pour.y, shown, dp, isStopped) else null
        }
        if (isStopped()) break
        if (from !== session.sketch) continue
        when {
            done == null && pour.sweep != null -> Unit
            done == null -> {
                session.opening = opening
                calls().onOpen(opening, pour)
            }
            done.made != null && session.isFull -> calls().onFull()
            done.isLocked -> if (pour.sweep == null) calls().onLocked()
            else -> {
                session.poured(done, pour.x, pour.y, pour.sweep)
                pour.sweep?.areas?.add(done.made ?: Fill(1, pour.color, areaOf(done, pour)))
            }
        }
        break
    }
}

private fun areaOf(done: Poured, pour: Pour): List<DoubleArray> {
    val item = done.items.firstOrNull {
        (it is Fill && it.holds(pour.x, pour.y)) || (it is Shape && SketchEdits.isInside(it.body, pour.x, pour.y))
    }
    return if (item is Fill) item.contours else listOf(
        (item as? Shape)?.body ?: done.changed.let { doubleArrayOf(it.left, it.top, it.right, it.top, it.right, it.bottom) }
    )
}
