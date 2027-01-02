// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.os.Process
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView

private const val MOST_SIDE = 4_096
internal const val MOST_LIVE = 200
private const val MOST_PATCHED = 0.6

internal fun SketchFilms.filmed(bitmap: Bitmap, view: SketchView, wide: Int, tall: Int): Film {
    val onChip = runCatching { bitmap.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()?.takeIf { it.config == Bitmap.Config.HARDWARE }
    return if (onChip == null || !usesChip) Film(bitmap, view, wide, tall) else Film(null, view, wide, tall, onChip)
}

private fun SketchFilms.patched(want: Want, wide: Int, tall: Int): Film? {
    val before = shown?.takeIf {
        it.isWhole && want.lifted.isEmpty() && want.split == null && it.base.view == want.view && it.isDark == want.isDark &&
            it.board == want.board
    } ?: return null
    if (before.base.wide != wide || before.base.tall != tall) return null
    return patch(before.base, before.items, want.items, want.board, want.isDark, painter)?.let { Film(it, want.view, wide, tall) }
}

internal fun SketchFilms.patch(
    film: Film,
    before: List<SketchItem>,
    items: List<SketchItem>,
    board: Int,
    isDark: Boolean,
    with: SketchPainter
): Bitmap? {
    val area = changed(before, items) ?: return null
    val bitmap = Bitmap.createBitmap(film.wide, film.tall, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawBitmap(film.bitmap, 0f, 0f, null)
    val box = inside(area, film.shown) ?: return bitmap
    val wide = film.wide.toDouble()
    val tall = film.tall.toDouble()
    val left = floor(film.view.screenX(box.left, wide)).toInt() - 3
    val top = floor(film.view.screenY(box.top, tall)).toInt() - 3
    val right = ceil(film.view.screenX(box.right, wide)).toInt() + 3
    val bottom = ceil(film.view.screenY(box.bottom, tall)).toInt() + 3
    if ((right - left).toDouble() * (bottom - top) > wide * tall * MOST_PATCHED) return null
    canvas.clipRect(left, top, right, bottom)
    canvas.drawColor(0, PorterDuff.Mode.CLEAR)
    with.board = board
    val near = box.grown(6 / film.view.scale)
    with.draw(canvas, items.filter { reach(it).touches(near) }, film.view, wide.toFloat(), tall.toFloat(), isDark)
    return bitmap
}

internal fun SketchFilms.made(want: Want): Shown {
    val from = System.nanoTime()
    val wide = sideOf(want.width)
    val tall = sideOf(want.height)
    patched(want, wide, tall)?.let { film ->
        return Shown(
            film,
            null,
            want.items,
            emptySet(),
            emptySet(),
            want.revision,
            want.isDark,
            want.width,
            want.height,
            shown?.tookMs ?: 0,
            board = want.board
        )
    }
    val bitmap = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
    val base = Film(bitmap, want.view, wide, tall)
    painter.board = want.board
    val moving = if (want.lifted.isEmpty()) emptyList() else want.items.indices.filter { want.items[it].id in want.lifted }
    val split = want.split?.takeIf { moving.isEmpty() && it <= want.items.size }
    val low = moving.firstOrNull() ?: split ?: want.items.size
    val high = moving.lastOrNull() ?: want.items.size
    fun paint(film: Film, part: List<SketchItem>) =
        painter.draw(
            Canvas(film.bitmap),
            if (want.lifted.isEmpty()) part else part.filter { it.id !in want.lifted },
            want.view,
            wide.toFloat(),
            tall.toFloat(),
            want.isDark
        )
    fun film(part: List<SketchItem>) = if (part.none { it.id !in want.lifted }) null else Film(
        Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888),
        want.view,
        wide,
        tall
    ).also { paint(it, part) }
    paint(base, want.items.subList(0, low))
    val above = if (split != null) film(want.items.subList(split, want.items.size)) else if (moving.isEmpty()) null
    else film(want.items.subList(high + 1, want.items.size))
    val layers = if (moving.isEmpty()) emptyList() else want.items.subList(low, high + 1)
    val between = if (layers.size - moving.size > MOST_LIVE) film(layers) else null
    val lift = if (want.held.isEmpty()) null else liftOf(want, base.shown)
    return Shown(
        base, lift, want.items, want.lifted, want.held, want.revision, want.isDark, want.width, want.height,
        (System.nanoTime() - from) / 1_000_000L,
        above, if (between == null) layers else layers.filter { it.id in want.lifted }, between, split, want.board
    )
}

private fun SketchFilms.liftOf(want: Want, room: Bounds): Film? {
    val known = shown
    if (known?.lift != null && known.held == want.held && known.items === want.items && known.isDark == want.isDark) return known.lift
    val held = want.items.filter { it.id in want.held }
    val used = Bounds.of(held)?.grown(2 / want.view.scale) ?: return null
    val box = Bounds(max(used.left, room.left), max(used.top, room.top), min(used.right, room.right), min(used.bottom, room.bottom))
    if (box.width <= 0 || box.height <= 0) return null
    val wide = (box.width * want.view.scale).toInt().coerceIn(1, MOST_SIDE)
    val tall = (box.height * want.view.scale).toInt().coerceIn(1, MOST_SIDE)
    val view = SketchView(box.centerX, box.centerY, want.view.scale)
    val bitmap = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
    painter.draw(Canvas(bitmap), held, view, wide.toFloat(), tall.toFloat(), want.isDark)
    return Film(bitmap, view, wide, tall)
}

internal class PaintingStopped : Exception()

internal suspend fun SketchFilms.painted(
    items: List<SketchItem>,
    board: Int,
    view: SketchView,
    wide: Int,
    tall: Int,
    isDark: Boolean,
    goesOn: () -> Boolean
): Bitmap? = try {
    coroutineScope {
        val whole = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
        val count = if (items.any { it is Photo }) 1 else PAINT_STRIPS
        val high = (tall + count - 1) / count
        val strips = List(count) { n ->
            async {
                val top = n * high
                val deep = minOf(high, tall - top)
                val strip = if (count == 1) whole else Bitmap.createBitmap(wide, deep, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(strip)
                val part = if (count == 1) view else SketchView(
                    view.x,
                    view.y + (top + deep / 2.0 - tall / 2.0) / view.scale,
                    view.scale
                )
                guides[n].board = board
                quietly {
                    items.forEach {
                        ensureActive()
                        if (!goesOn()) throw PaintingStopped()
                        guides[n].draw(canvas, listOf(it), part, wide.toFloat(), deep.toFloat(), isDark)
                    }
                }
                top to strip
            }
        }.awaitAll()
        if (count > 1) {
            val canvas = Canvas(whole)
            strips.forEach { (top, strip) -> canvas.drawBitmap(strip, 0f, top.toFloat(), null) }
        }
        whole
    }
} catch (_: OutOfMemoryError) {
    null
}

private inline fun SketchFilms.quietly(act: () -> Unit) {
    val before = Process.getThreadPriority(Process.myTid())
    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND / 2)
    try {
        act()
    } finally {
        Process.setThreadPriority(before)
    }
}
