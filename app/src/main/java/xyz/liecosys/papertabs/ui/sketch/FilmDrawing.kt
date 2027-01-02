// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import xyz.liecosys.papertabs.data.PhoneMemory
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private const val FADED = 85
private val LATE_GAP = 27_000_000L..200_000_000L
private const val NEAR_POINTS = 750
private const val MOST_SLOW = 3
private const val LIVE_AHEAD = 4.0
private const val FADE_MS = 160.0

internal fun circleOf(spreading: Spreading, view: SketchView, width: Double, height: Double): Path {
    val x = view.screenX(spreading.x, width)
    val y = view.screenY(spreading.y, height)
    val reach = spreading.reach
    val left = if (reach == null) 0.0 else view.screenX(reach.left, width).coerceIn(0.0, width)
    val right = if (reach == null) width else view.screenX(reach.right, width).coerceIn(0.0, width)
    val top = if (reach == null) 0.0 else view.screenY(reach.top, height).coerceIn(0.0, height)
    val bottom = if (reach == null) height else view.screenY(reach.bottom, height).coerceIn(0.0, height)
    val far = max(hypot(max(abs(left - x), abs(right - x)), max(abs(top - y), abs(bottom - y))), 1.0) + 2
    return Path().apply {
        addCircle(x.toFloat(), y.toFloat(), (far * PaperMotion.soft(spreading.grown.value)).toFloat(), Path.Direction.CW)
    }
}

internal fun SketchFilms.drawSpreading(canvas: Canvas, spreading: Spreading, view: SketchView, width: Double, height: Double) {
    val now = shown ?: return
    if (now.revision < spreading.revision) return drawWhole(canvas, spreading.from, view, width, height)
    val circle = circleOf(spreading, view, width, height)
    canvas.save()
    canvas.clipOutPath(circle)
    drawWhole(canvas, spreading.from, view, width, height)
    canvas.restore()
    canvas.save()
    canvas.clipPath(circle)
    drawWhole(canvas, now, view, width, height)
    canvas.restore()
}

internal fun SketchFilms.drawWhole(canvas: Canvas, now: Shown, view: SketchView, width: Double, height: Double) {
    drawKept(canvas, now, view, width, height)
    now.above?.draw(canvas, view, width, height, place, paint)
}

internal fun SketchFilms.drawLayers(
    canvas: Canvas,
    now: Shown,
    view: SketchView,
    width: Float,
    height: Float,
    isDark: Boolean,
    live: SketchPainter
) {
    val held = session.carried ?: session.dropped?.takeIf { it.revision > now.revision }?.carried
    val by = held?.change
    val moved = if (by == null) view else SketchView(
        by.fromX + (view.x - by.toX) / by.scaleX,
        by.fromY + (view.y - by.toY) / by.scaleY,
        view.scale * by.scaleX
    )
    val lift = now.lift?.takeIf {
        held != null && now.held == held.ids && (now.layers.size == held.ids.size || held.ids.size > MOST_LIVE)
    }
    val current = (session.draft ?: session.sketch.items).let { all ->
        if (now.layered.isEmpty()) emptyMap() else all.filter { it.id in now.layered }.associateBy { it.id }
    }
    val arrows = session.carried?.arrows.orEmpty().associateBy { it.id }
    val typed = session.typedItem
    var isLiftDrawn = false
    val turn = held?.turn
    fun turned(draw: () -> Unit) {
        if (turn == null) return draw()
        canvas.save()
        canvas.rotate(
            Math.toDegrees(turn.angle).toFloat(),
            view.screenX(turn.x, width.toDouble()).toFloat(),
            view.screenY(turn.y, height.toDouble()).toFloat()
        )
        draw()
        canvas.restore()
    }
    now.layers.forEachIndexed { i, item ->
        when {
            item.id !in now.lifted -> live.draw(canvas, listOf(item), view, width, height, isDark)
            held != null && item.id in held.ids && (session.carried != null || lift != null) -> turned {
                if (lift == null) live.draw(canvas, listOf(item), moved, width, height, isDark)
                else if (!isLiftDrawn) drawLift(canvas, lift, moved, width.toDouble(), height.toDouble())
                isLiftDrawn = true
            }
            item.id in session.wiped -> {
                canvas.saveLayerAlpha(null, FADED)
                live.draw(canvas, listOf(item), view, width, height, isDark)
                canvas.restore()
            }
            else -> (arrows[item.id] ?: typed?.takeIf { it.id == item.id } ?: current[item.id])?.let {
                live.draw(canvas, listOf(it), view, width, height, isDark)
            }
        }
        if (i == 0) now.between?.draw(canvas, view, width.toDouble(), height.toDouble(), place, paint)
    }
    now.above?.draw(canvas, view, width.toDouble(), height.toDouble(), place, paint)
}

internal fun SketchFilms.draw(
    canvas: Canvas,
    now: Shown,
    view: SketchView,
    width: Double,
    height: Double,
    live: SketchPainter,
    time: Long = System.nanoTime()
) {
    beat
    kept
    if (!now.isWhole) {
        source = null
        before = null
        return drawKept(canvas, now, view, width, height)
    }
    follow(view, time)
    if (source == null) session.firstLook?.takeIf { it.look.isDark == now.isDark }?.let { source = Source(it) }
    val old = source
    val next = pick(now, view, !session.isMoving || isResting || now.base.view == view)
    if (next !== old) {
        val isEdit = old?.kept != null && next.kept != null && old.kept.film.view == next.kept.film.view
        before = old?.takeIf { !isEdit }
        fadesFrom = time
        source = next
        if (before != null) wakes.trySend(Unit)
    }
    val from = before
    val part = ((time - fadesFrom) / 1e6 / FADE_MS).coerceIn(0.0, 1.0)
    if (from == null || part >= 1.0) {
        before = null
        return drawSource(canvas, next, now, view, width, height, live, null)
    }
    val seen = (part * part * (3 - 2 * part) * 255).roundToInt()
    canvas.saveLayer(null, null)
    val film = from.kept
    if (film == null || covers(film, view)) {
        fading.alpha = 255 - seen
        drawSource(canvas, from, now, view, width, height, live, fading)
        adding.alpha = seen
        drawSource(canvas, next, now, view, width, height, live, adding)
    } else {
        drawSource(canvas, next, now, view, width, height, live, null)
        film.film.place(view, width, height, place)
        taking.alpha = 255 - seen
        canvas.drawRect(place, taking)
        adding.alpha = 255 - seen
        drawSource(canvas, from, now, view, width, height, live, adding)
    }
    canvas.restore()
}

private fun SketchFilms.drawSource(
    canvas: Canvas,
    from: Source,
    now: Shown,
    view: SketchView,
    width: Double,
    height: Double,
    live: SketchPainter,
    with: Paint?
) {
    val film = from.kept
    if (film == null) {
        if (with != null) canvas.saveLayer(null, with)
        val begun = System.nanoTime()
        live.board = now.board
        live.ahead = LIVE_AHEAD
        try {
            live.draw(canvas, now.items, view, width.toFloat(), height.toFloat(), now.isDark)
        } catch (_: OutOfMemoryError) {
            live.forget()
            liveMost = 0
            light = null
            PhoneMemory.giveBack()
        }
        live.ahead = 1.0
        if (System.nanoTime() - begun > liveNanos || (session.isMoving && frameGap in LATE_GAP)) {
            liveSlow++
            if (liveSlow > MOST_SLOW) {
                liveMost = min(liveMost, light?.points ?: liveMost) * 2 / 3
                liveSlow = 0
                if (travels != null) legs = spare
                light = null
            }
        } else liveSlow = 0
        if (with != null) canvas.restore()
        return
    }
    val area = if (film.items === now.items || film === session.firstLook) null else staleArea(film, now)
    if (area == null || isOnlyAdded) {
        film.film.draw(canvas, view, width, height, place, with ?: paint)
        if (area == null || staleItems.isEmpty()) return
        if (with != null) canvas.saveLayer(null, with)
        live.board = now.board
        live.draw(canvas, staleItems, view, width.toFloat(), height.toFloat(), now.isDark)
        if (with != null) canvas.restore()
        return
    }
    val left = view.screenX(area.left, width).toFloat() - 2
    val top = view.screenY(area.top, height).toFloat() - 2
    val right = view.screenX(area.right, width).toFloat() + 2
    val bottom = view.screenY(area.bottom, height).toFloat() + 2
    canvas.save()
    canvas.clipOutRect(left, top, right, bottom)
    film.film.draw(canvas, view, width, height, place, with ?: paint)
    canvas.restore()
    canvas.save()
    canvas.clipRect(left, top, right, bottom)
    if (with != null) canvas.saveLayer(null, with)
    live.board = now.board
    live.draw(canvas, staleItems, view, width.toFloat(), height.toFloat(), now.isDark)
    if (with != null) canvas.restore()
    canvas.restore()
}

private fun SketchFilms.staleArea(film: Kept, now: Shown): Bounds? {
    val known = staleFor
    if (known == null || known.first !== film.items || known.second !== now.items) {
        staleFor = film.items to now.items
        staleArea = changed(film.items, now.items) ?: now.items.let { Bounds.of(it) }
        val near = staleArea?.let { area -> now.items.filter { reach(it).touches(area) } }.orEmpty()
        if (near.sumOf { it.pointCount } > NEAR_POINTS) {
            staleItems = parts(film.items, now.items).let { (old, new) -> same(old).let { known -> new.filter { it !in known } } }
            isOnlyAdded = true
        } else {
            staleItems = near
            isOnlyAdded = false
        }
    }
    return staleArea
}

private fun SketchFilms.drawKept(canvas: Canvas, now: Shown, view: SketchView, width: Double, height: Double) {
    if (!now.base.shown.holds(view.shown(width, height))) kept.firstOrNull { it.isAll && it.look.isDark == now.isDark }?.let {
        canvas.save()
        now.base.place(view, width, height, place)
        canvas.clipOutRect(place)
        it.film.draw(canvas, view, width, height, place, paint)
        canvas.restore()
    }
    now.base.draw(canvas, view, width, height, place, paint)
}

internal fun SketchFilms.drawLift(canvas: Canvas, film: Film, view: SketchView, width: Double, height: Double) =
    film.draw(canvas, view, width, height, place, paint)
