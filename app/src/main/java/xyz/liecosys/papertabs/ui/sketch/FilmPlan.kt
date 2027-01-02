// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.flow.first
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Words

private const val LIVE_TEXT = 300.0
private const val LIVE_RUBS = 8
private const val LIVE_ITEMS = 90
private const val CALM = 0.6
private const val TOO_LATE_S = 0.12
private const val LEAD_S = 0.25
private const val EARLY = 0.35
private const val SPOTS_KEPT = 6
private const val FINER = 2
private const val ALL_SIDE = 1_200

internal fun SketchFilms.isStillGood(job: Job): Boolean {
    val view = session.view ?: return false
    if (legs.isNotEmpty()) return legs.any { it.view == job.view }
    val ratio = view.scale / job.view.scale
    return ratio in 0.12..4.2 && job.view.shown(job.wide.toDouble(), job.tall.toDouble())
        .touches(view.shown(session.width, session.height))
}

internal fun SketchFilms.roomFor(films: List<Kept>, isDark: Boolean, newest: Kept): List<Kept> {
    val view = session.view ?: return films
    val look = lookNow(isDark)
    val fitting = films.filter { it.isAll || it.look.isLike(look) }
    var bytes = fitting.sumOf { it.film.bytes }
    if (bytes <= limit) return fitting
    val needs = needs(view)
    fun worth(it: Kept): Double {
        legs.filter { leg -> leg.to > shareNow }.indexOfFirst { leg -> leg.view == it.film.view }.takeIf { at -> at >= 0 }
            ?.let { at -> return at / 1e3 }
        if (needs.any { need -> serves(it, need) }) return 1.0
        val far = abs(log2(it.film.view.scale / view.scale)) + hypot(
            it.film.view.x - view.x,
            it.film.view.y - view.y
        ) / it.film.shown.width
        return if (session.sketch.spots.any { spot -> it.film.view == SketchView(spot.x, spot.y, spot.scale) }) 2.0 + far / 1e3
        else 3.0 + far
    }
    val gone = HashSet<Kept>()
    for (film in fitting.filter { !it.isAll && it !== newest }.sortedByDescending(::worth)) {
        if (bytes <= limit) break
        gone += film
        bytes -= film.film.bytes
    }
    return fitting.filter { it !in gone }
}

private class Need(val scale: Double, val area: Bounds, val at: SketchView)

private fun SketchFilms.serves(it: Kept, need: Need) =
    it.film.view.scale in need.scale * 0.95..need.scale * 2.6 && it.film.shown.holds(need.area)

internal fun SketchFilms.inside(area: Bounds, used: Bounds): Bounds? {
    val box = Bounds(max(area.left, used.left), max(area.top, used.top), min(area.right, used.right), min(area.bottom, used.bottom))
    return box.takeIf { it.width > 0 && it.height > 0 }
}

private fun SketchFilms.allScale(used: Bounds) = min(ALL_SIDE / max(used.width, used.height).coerceAtLeast(1e-9), SketchView.CLOSEST)

private fun SketchFilms.needs(view: SketchView): List<Need> {
    val used = session.sketch.used ?: return emptyList()
    val whole = allScale(used)
    val motion = motionNow
    val seen = view.shown(session.width, session.height)
    if (inside(seen, used) == null) return emptyList()
    val end = session.glideTo?.takeIf { session.glide != null || session.isZooming }
    if (end != null) {
        val way = seen.joined(end.shown(session.width, session.height))
        val scale = min(min(stepWide / way.width, stepTall / way.height) * 0.98, end.scale)
        val last = 2.0.pow(floor(log2(end.scale)))
        return listOfNotNull(
            inside(end.shown(session.width, session.height), used)?.let { Need(last, it, SketchView(end.x, end.y, last)) },
            inside(way, used)?.takeIf { scale > whole * 1.3 && scale < end.scale / 1.5 }?.let {
                Need(scale, it, SketchView(way.centerX, way.centerY, scale))
            }
        )
    }
    val fine = floor(log2(view.scale)).toInt()
    val most = stepsAtMost - FINER
    val out = ArrayList<Need>()
    var step = fine.toDouble()
    while (2.0.pow(step) > whole * 1.1 && out.size < most) {
        val scale = 2.0.pow(step)
        step -= 1.0
        if (isLive(SketchView(view.x, view.y, scale))) continue
        val wide = stepWide / scale
        val tall = stepTall / scale
        val roomX = (wide - seen.width) / 2
        val roomY = (tall - seen.height) / 2
        val leadX = (motion.x * LEAD_S).coerceIn(-roomX * 0.7, roomX * 0.7)
        val leadY = (motion.y * LEAD_S).coerceIn(-roomY * 0.7, roomY * 0.7)
        val speed = max(abs(motion.x) / wide, abs(motion.y) / tall)
        if (speed * TOO_LATE_S < (1 - seen.width / wide) / 2 || step < fine - 1) {
            val margin = min(roomX, roomY) * EARLY
            inside(seen.grown(margin), used)?.let { out += Need(scale, it, SketchView(view.x + leadX, view.y + leadY, scale)) }
        }
    }
    out.reverse()
    if (speedOf(motion) < CALM && !isLive(view)) for (n in 1..FINER) {
        val scale = 2.0.pow(fine + n)
        if (scale > SketchView.CLOSEST) break
        val focus = session.pinchAt?.takeIf { seen.holds(it.first, it.second) } ?: (view.x to view.y)
        val at = SketchView(focus.first, focus.second, scale)
        if (isLive(at)) break
        val half = stepWide / scale / 5
        inside(
            Bounds(focus.first - half, focus.second - half, focus.first + half, focus.second + half),
            used
        )?.let { out += Need(scale, it, at) }
    }
    return out
}

internal fun SketchFilms.nextJob(isDark: Boolean): Job? {
    val items = session.sketch.items
    val now = shown ?: return null
    val view = session.view ?: return null
    val used = session.sketch.used ?: return null
    val look = lookNow(isDark)
    if (now.items !== items || session.live != null || session.trail != null || session.carried != null || look.width <= 0) return null
    val films = kept
    val all = films.firstOrNull { it.isAll && it.look.isLike(look) }
    fun whole(patches: Kept?): Job {
        val scale = allScale(used)
        val wide = ceil(used.width * scale).toInt().coerceIn(1, ALL_SIDE)
        val tall = ceil(used.height * scale).toInt().coerceIn(1, ALL_SIDE)
        val at = SketchView(used.centerX, used.centerY, scale)
        return Job(patches?.film?.view ?: at, patches?.film?.wide ?: wide, patches?.film?.tall ?: tall, true, patches)
    }
    if (all == null) return whole(null)
    val fresh = films.filter { it.items === items && it.look.isLike(look) }
    val ahead = legs.filter { it.to > shareNow }
    ahead.take(max(stepsAtMost - 2, 2)).firstOrNull { leg -> !isMade(leg, fresh) }?.let {
        return if (it.isGoal) Job(
            it.view,
            sideOf(look.width),
            sideOf(look.height),
            false,
            null
        ) else Job(it.view, stepWide, stepTall, false, null)
    }
    if (legs.isNotEmpty()) return null
    if (!session.isMoving) films.filter {
        it.items !== items && !it.isAll && it.look.isLike(look)
    }.minByOrNull { abs(ln(it.film.view.scale / view.scale)) }?.let {
        return Job(it.film.view, it.film.wide, it.film.tall, false, it)
    }
    if (all.items !== items) return if (all.film.shown.holds(used)) whole(all) else whole(null)
    needs(view).firstOrNull { need -> fresh.none { serves(it, need) } }?.let { return Job(it.at, stepWide, stepTall, false, null) }
    if (session.isMoving) return null
    val spots = session.lookedAt + session.sketch.spots.sortedBy { !it.isLast }.map { SketchView(it.x, it.y, it.scale) }
    val room = (stepsAtMost - needs(view).size).coerceIn(1, SPOTS_KEPT)
    return spots.distinct().take(room).firstOrNull { spot -> fresh.none { it.film.view == spot } && !isLive(spot) }?.let {
        Job(it, sideOf(look.width), sideOf(look.height), false, null)
    }
}

internal fun SketchFilms.isMade(leg: Leg, fresh: List<Kept>) = fresh.any { it.film.view == leg.view }

internal class Light(val near: Bounds, val scale: Double, val items: List<SketchItem>, val isLight: Boolean, val points: Int)

internal fun SketchFilms.isLive(view: SketchView): Boolean {
    val near = view.shown(session.width, session.height).let { it.grown(it.width * 0.3) }
    val items = session.sketch.items
    if (view == session.view) {
        val known = light
        if (
            known != null &&
            known.items === items &&
            known.near.holds(view.shown(session.width, session.height)) &&
            view.scale / known.scale in 0.8..1.25
        ) return known.isLight
    }
    var points = 0
    var count = 0
    var rubs = 0
    var isLight = true
    val least = SketchPainter.SMALLEST / view.scale
    for (item in items) if (item.bounds.touches(near) && max(item.bounds.width, item.bounds.height) > least) {
        count++
        points += item.pointCount
        rubs += item.rubs.size
        if (
            item is Photo ||
            rubs > LIVE_RUBS ||
            (item is Words && item.size * view.scale > LIVE_TEXT) ||
            (item is Shape && item.label.isNotBlank()) ||
            points > liveMost ||
            count > LIVE_ITEMS
        ) {
            isLight = false
            break
        }
    }
    if (view == session.view) light = Light(near, view.scale, items, isLight, points)
    return isLight
}

internal fun SketchFilms.sideOf(side: Int) = (side * FILM_ROOM).toInt() / 2 * 2 + side % 2
