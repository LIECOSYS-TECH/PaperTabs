// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.SketchView

private const val LONGEST_STEP_MS = 24.0
private const val GATHERS_MS = 220.0
private const val SLOWS_OVER = 0.16
private const val LEAST_HOLD = 0.1
private const val WAY_STEPS = 80

internal fun legsOf(way: List<SketchView>, width: Double, height: Double): List<Leg> {
    val top = way.indices.minBy { way[it].scale }
    val seen = way.map { it.shown(width, height) }
    fun share(i: Int) = i / (way.size - 1.0)
    fun cut(sharp: Double): List<Leg> {
        val legs = ArrayList<Leg>()
        var to = way.lastIndex
        fun isGoalEnough(i: Int) =
            way.last().shown(width * FILM_ROOM, height * FILM_ROOM).holds(seen[i]) && way[i].scale <= way.last().scale * sharp
        while (to > 0 && isGoalEnough(to - 1)) to--
        legs += Leg(way.last(), share(to), 1.0, true)
        while (to > top) {
            var from = to
            var all = seen[to]
            var near = way[to].scale
            fun scaleOf(box: Bounds) = min(width * STEP_ROOM / box.width, height * STEP_ROOM / box.height) * 0.98
            while (from > 0) {
                val next = all.joined(seen[from - 1])
                val closest = max(near, way[from - 1].scale)
                if (closest > scaleOf(next) * sharp) break
                all = next
                near = closest
                from--
            }
            legs += Leg(SketchView(all.centerX, all.centerY, min(scaleOf(all), near * 1.2)), share(from), share(to), false)
            if (from == to) break
            to = from
        }
        return legs.reversed()
    }
    return cut(SHARP_ENOUGH)
}

internal suspend fun SketchFilms.travel(
    isDark: Boolean,
    to: SketchView,
    lasts: Int,
    isPatient: Boolean,
    at: (Double) -> SketchView,
    onMove: (SketchView) -> Unit
) {
    val now = shown
    val items = session.sketch.items
    val width = session.width
    val height = session.height
    if (
        now == null ||
        items.isEmpty() ||
        now.items !== items ||
        now.isDark != isDark ||
        now.width != width.toInt() ||
        now.height != height.toInt() ||
        !now.isWhole
    ) {
        legs = emptyList()
        return paced(lasts, { 1.0 }) { onMove(at(it)) }
    }
    val look = lookNow(isDark)
    val revision = session.revision
    val mine = ++trips
    val way = List(WAY_STEPS + 1) { at(it / WAY_STEPS.toDouble()) }
    val used = session.sketch.used
    val known = kept.filter { it.items === items && it.look.isLike(look) }
    fun isKnown(leg: Leg) = !leg.isGoal && way.indices.filter { it / WAY_STEPS.toDouble() in leg.from..leg.to }.all { i ->
        val seen = way[i].shown(width, height).let { if (used == null) it else inside(it, used) } ?: return@all true
        known.any { it.film.view.scale * SHARP_ENOUGH >= way[i].scale && it.film.shown.holds(seen) }
    }
    travels = items
    shareNow = 0.0
    fun isLight(leg: Leg) = !leg.isGoal && way.indices.filter { it / WAY_STEPS.toDouble() in leg.from..leg.to }.all { isLive(way[it]) }
    fun fresh() = kept.filter { it.items === items && it.look.isLike(look) }
    try {
        legs = if (isPatient) withContext(Dispatchers.Default) {
            spare = legsOf(way, width, height).filter { !isKnown(it) }
            spare.filter { !isLight(it) }
        } else listOf(Leg(to, 0.0, 1.0, true)).also { spare = it }
        val top = way.indices.minBy { way[it].scale } / WAY_STEPS.toDouble()
        paced(lasts, {
            if (!isPatient || session.sketch.items !== items) 1.0
            else legs.firstOrNull { it.to > shareNow && !isMade(it, fresh()) }?.let {
                max(if (it.isGoal) min(it.from + 0.04, 0.9) else it.from, max(top, LEAST_HOLD))
            } ?: 1.0
        }) {
            shareNow = it
            onMove(at(it))
        }
        if (session.sketch.items === items) snapshotFlow {
            session.sketch.items !== items || fresh().any { it.film.view == to }
        }.first { it }
        val film = fresh().firstOrNull { it.film.view == to }?.film
        if (mine == trips && film != null) {
            val base = withContext(Dispatchers.Default) { Film(film.bitmap, to, film.wide, film.tall) }
            if (session.sketch.items === items) {
                shown = Shown(
                    base, null, items, emptySet(), emptySet(), revision, isDark, look.width, look.height, now.tookMs, board = look.board
                )
            }
        }
    } finally {
        if (mine == trips) {
            travels = null
            legs = emptyList()
        }
    }
}

private suspend fun SketchFilms.paced(lasts: Int, holdNow: () -> Double, onShare: (Double) -> Unit) {
    var share = 0.0
    var pace = 1.0
    var last = withFrameNanos { it }
    while (share < 1.0) withFrameNanos { now ->
        val step = ((now - last) / 1e6).coerceIn(0.0, LONGEST_STEP_MS)
        last = now
        val hold = holdNow()
        val wish = if (hold >= 1.0) 1.0 else ((hold - share) / SLOWS_OVER).coerceIn(0.0, 1.0)
        pace = if (wish < pace) wish else pace + (wish - pace) * (1 - exp(-step / GATHERS_MS))
        share = (share + step / lasts * pace).coerceAtMost(1.0)
        if (share > 0.9999) share = 1.0
        onShare(share)
    }
}
