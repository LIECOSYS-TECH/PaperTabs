// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Xfermode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val GIANT_PART = 4
private const val MOST_UNDER_LINE = 90
private const val LOW = 0xFFFF0000.toInt()
private const val HIGH = 0xFF0000FF.toInt()
private const val ROUGHNESS = 0.75
private const val SPECK = 12.0
private const val OUTSIDE = 2
private const val INSIDE = 1
private const val FREE = 0
private const val LEAST_LINE = 2.2f

internal class Walls(val items: List<SketchItem>, val from: Int, val low: Int)

internal fun whole(item: SketchItem): SketchItem =
    if ((item.lineDash ?: Dash.Solid) == Dash.Solid) item else item.lined(item.lineWidth ?: 0.0, Dash.Solid)

internal class WallEdge(val item: SketchItem, val isLow: Boolean, val tracks: List<Track>)

private class Snapper(walls: Walls, box: Bounds, private val pixel: Double) {
    private val edges = walls.items.withIndex().drop(walls.from).filter { (_, item) ->
        SketchBucket.isWall(item) && item.bounds.touches(box) && (item.lineWidth ?: 0.0) < pixel * 8
    }.map { (i, item) ->
        val plain = whole(item)
        val size = max(plain.bounds.width, plain.bounds.height)
        val fine = max((item.lineWidth ?: 0.0) / 8, size / 400_000)
        WallEdge(
            item,
            i < walls.low,
            if (size / 2_000 <= fine) plain.tracks else plain.traces.map { Track(it.curves.flat(fine), it.width / 2) }
        )
    }

    fun snapped(loop: DoubleArray): DoubleArray {
        if (edges.isEmpty()) return loop
        val count = loop.size / 2
        val out = ArrayList<Double>(loop.size * 2)
        fun x(i: Int) = loop[(i + count) % count * 2]
        fun y(i: Int) = loop[(i + count) % count * 2 + 1]
        val points = List(count) { i -> place(x(i), y(i), x(i + 1) - x(i - 1), y(i + 1) - y(i - 1)) ?: Placed(x(i), y(i), 0.0) }
        for (i in 0 until count) {
            val from = points[i]
            val to = points[(i + 1) % count]
            out.add(from.x)
            out.add(from.y)
            if (from.half > 0 && to.half > 0) between(from, to, out, DEEPEST)
        }
        return out.toDoubleArray()
    }

    private class Placed(val x: Double, val y: Double, val half: Double)

    private fun between(from: Placed, to: Placed, out: ArrayList<Double>, left: Int) {
        if (left == 0 || out.size > MOST_POINTS) return
        val x = (from.x + to.x) / 2
        val y = (from.y + to.y) / 2
        val spot = place(x, y, to.x - from.x, to.y - from.y) ?: return
        if (hypot(spot.x - x, spot.y - y) < spot.half / 2) return
        between(from, spot, out, left - 1)
        out.add(spot.x)
        out.add(spot.y)
        between(spot, to, out, left - 1)
    }

    private fun place(x: Double, y: Double, dx: Double, dy: Double): Placed? {
        var least = pixel * 3
        var found: Placed? = null
        for (edge in edges) {
            if (!edge.item.bounds.grown(least).holds(x, y)) continue
            for (track in edge.tracks) {
                val near = track.nearest(x, y, least) ?: continue
                if (SketchEdits.isRubbedAt(edge.item, near[0], near[1])) continue
                least = hypot(near[0] - x, near[1] - y)
                val long = hypot(dx, dy)
                val out = if (edge.isLow && long > 0) track.half / long else 0.0
                found = Placed(near[0] - dy * out, near[1] + dx * out, track.half)
            }
        }
        return found
    }

    private companion object {
        const val DEEPEST = 8
        const val MOST_POINTS = 60_000
    }
}

internal class Region(private val raster: Raster, private val labels: ByteArray, val opening: Opening?) {
    val bounds: Bounds by lazy {
        var left = raster.wide
        var top = raster.tall
        var right = 0
        var bottom = 0
        for (i in labels.indices) if (labels[i].toInt() == INSIDE) {
            left = min(left, i % raster.wide)
            right = max(right, i % raster.wide + 1)
            top = min(top, i / raster.wide)
            bottom = max(bottom, i / raster.wide + 1)
        }
        Bounds(
            raster.worldX(left.toDouble()),
            raster.worldY(top.toDouble()),
            raster.worldX(right.toDouble()),
            raster.worldY(bottom.toDouble())
        )
    }

    fun contours(walls: Walls): List<DoubleArray>? {
        val snapper = Snapper(walls, bounds.grown(3 / raster.scale), 1 / raster.scale)
        val loops = Contours.of(labels, raster.wide, raster.tall, INSIDE.toByte()).filter { abs(Outline.area(it)) >= SPECK }
            .map { Contours.simple(it, ROUGHNESS) }.filter { it.size >= 6 }
        if (loops.none { Outline.area(it) > 0 }) return null
        return loops.sortedByDescending { Outline.area(it) }.map { loop ->
            DoubleArray(loop.size) { if (it % 2 == 0) raster.worldX(loop[it]) else raster.worldY(loop[it]) }
        }.map(snapper::snapped)
    }
}

private class LineSide(val x1: Double, val y1: Double, x2: Double, y2: Double) {
    private val dx = x2 - x1
    private val dy = y2 - y1
    private val length = dx * dx + dy * dy

    fun distance(x: Double, y: Double): Double {
        val share = if (length == 0.0) 0.0 else (((x - x1) * dx + (y - y1) * dy) / length).coerceIn(0.0, 1.0)
        return hypot(x - x1 - share * dx, y - y1 - share * dy)
    }
}

internal class Raster(walls: Walls, private val window: Bounds, side: Int) {
    val scale = side / max(max(window.width, window.height), 1e-12)
    val wide = (window.width * scale).roundToInt().coerceIn(8, side)
    val tall = (window.height * scale).roundToInt().coerceIn(8, side)
    private val isWall = BooleanArray(wide * tall)
    private val isLow = BooleanArray(wide * tall)
    private val far: IntArray by lazy { distances() }

    fun worldX(x: Double) = window.left + x / scale
    fun worldY(y: Double) = window.top + y / scale

    init {
        val bitmap = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val line = Paint().apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val open = Paint(line).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        val area = Paint().apply { style = Paint.Style.FILL }
        val gone = Paint(area).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        val cut = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
        for (i in walls.from until walls.items.size) {
            val item = walls.items[i]
            if (!item.bounds.touches(window)) continue
            val rubs = item.rubs.filter { it.bounds.touches(window) }
            val body = bodyOf(item)
            if (body != null) {
                if (rubs.isEmpty()) canvas.drawPath(body, gone) else {
                    canvas.saveLayer(null, cut)
                    canvas.drawPath(body, area)
                    rubs.forEach { draw(canvas, Trace(Curves.through(it.points, null), it.width), open, 0f) }
                    canvas.restore()
                }
            }
            if (!SketchBucket.isWall(item)) continue
            line.color = if (i < walls.low) LOW else HIGH
            if (rubs.isNotEmpty()) canvas.saveLayer(null, null)
            whole(item).traces.forEach { draw(canvas, it, line, LEAST_LINE) }
            rubs.forEach { draw(canvas, Trace(Curves.through(it.points, null), it.width), open, 0f) }
            if (rubs.isNotEmpty()) canvas.restore()
        }
        val pixels = IntArray(wide * tall)
        bitmap.getPixels(pixels, 0, wide, 0, 0, wide, tall)
        bitmap.recycle()
        for (i in pixels.indices) {
            isWall[i] = pixels[i] ushr 24 != 0
            isLow[i] = pixels[i] == LOW
        }
    }

    private fun bodyOf(item: SketchItem): Path? {
        val loops = when {
            item is Photo && item.extra.strength == 255 -> listOf(item.corners)
            item is Fill && item.color ushr 24 == 255 -> item.contours
            item is Shape && item.fill ushr 24 == 255 && item.isSolid -> listOf(item.body)
            else -> return null
        }
        val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
        loops.forEach { loop ->
            for (i in 0 until loop.size / 2) {
                val x = ((loop[i * 2] - window.left) * scale).coerceIn(-1e6, 1e6).toFloat()
                val y = ((loop[i * 2 + 1] - window.top) * scale).coerceIn(-1e6, 1e6).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
        return path
    }

    private fun draw(canvas: Canvas, trace: Trace, paint: Paint, least: Float) {
        val near = window.grown(trace.width)
        if (!trace.curves.bounds.grown(trace.width).touches(window)) return
        val flat = trace.curves.flatten(0.4 / scale, near)
        if (trace.width * scale > GIANT_PART * max(wide, tall)) {
            drawGiant(canvas, flat, trace.width * scale / 2, paint.color, paint.xfermode)
            return
        }
        val path = Path()
        for (i in 0 until flat.size) {
            val x = ((flat.x(i) - window.left) * scale).toFloat()
            val y = ((flat.y(i) - window.top) * scale).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        paint.strokeWidth = max((trace.width * scale).toFloat(), least)
        canvas.drawPath(path, paint)
    }

    private fun drawGiant(canvas: Canvas, flat: Flat, radius: Double, color: Int, mode: Xfermode?) {
        val covered = BooleanArray(wide * tall)
        val reach = hypot(wide.toDouble(), tall.toDouble())
        fun x(i: Int) = (flat.x(i) - window.left) * scale
        fun y(i: Int) = (flat.y(i) - window.top) * scale
        for (i in 0 until max(flat.size - 1, 1)) {
            val side = LineSide(x(i), y(i), x(min(i + 1, flat.size - 1)), y(min(i + 1, flat.size - 1)))
            val away = side.distance(wide / 2.0, tall / 2.0)
            if (away > radius + reach) continue
            if (away < radius - reach) {
                covered.fill(true)
                break
            }
            for (at in covered.indices) if (!covered[at]) covered[at] = side.distance(at % wide + 0.5, at / wide + 0.5) <= radius
        }
        val paint = Paint().apply {
            this.color = color
            xfermode = mode
        }
        for (row in 0 until tall) {
            var from = -1
            for (column in 0..wide) {
                val isIn = column < wide && covered[row * wide + column]
                if (isIn && from < 0) from = column
                if (!isIn && from >= 0) {
                    canvas.drawRect(from.toFloat(), row.toFloat(), column.toFloat(), row + 1f, paint)
                    from = -1
                }
            }
        }
    }

    private fun distances(): IntArray {
        val far = IntArray(wide * tall) { if (isWall[it]) 0 else Int.MAX_VALUE / 2 }
        for (y in 0 until tall) for (x in 0 until wide) {
            val i = y * wide + x
            if (x > 0) far[i] = min(far[i], far[i - 1] + 3)
            if (y > 0) far[i] = min(far[i], far[i - wide] + 3)
            if (y > 0 && x > 0) far[i] = min(far[i], far[i - wide - 1] + 4)
            if (y > 0 && x < wide - 1) far[i] = min(far[i], far[i - wide + 1] + 4)
        }
        for (y in tall - 1 downTo 0) for (x in wide - 1 downTo 0) {
            val i = y * wide + x
            if (x < wide - 1) far[i] = min(far[i], far[i + 1] + 3)
            if (y < tall - 1) far[i] = min(far[i], far[i + wide] + 3)
            if (y < tall - 1 && x < wide - 1) far[i] = min(far[i], far[i + wide + 1] + 4)
            if (y < tall - 1 && x > 0) far[i] = min(far[i], far[i + wide - 1] + 4)
        }
        return far
    }

    private inline fun around(i: Int, visit: (Int) -> Unit) {
        val x = i % wide
        if (x > 0) visit(i - 1)
        if (x < wide - 1) visit(i + 1)
        if (i >= wide) visit(i - wide)
        if (i < wide * (tall - 1)) visit(i + wide)
    }

    private fun isAtEdge(i: Int) = i % wide == 0 || i % wide == wide - 1 || i < wide || i >= wide * (tall - 1)

    fun region(x: Double, y: Double, gap: Double, seeksOpening: Boolean = false): Region? {
        val px = ((x - window.left) * scale).toInt()
        val py = ((y - window.top) * scale).toInt()
        if (px !in 0 until wide || py !in 0 until tall) return null
        val start = py * wide + px
        if (isWall[start]) return null
        val least = (gap * scale * 3).roundToInt()
        if (gap > 0 && least < 3) return null
        fun isRoomy(i: Int) = !isWall[i] && (least == 0 || far[i] > least)
        val queue = IntArray(wide * tall)
        val seed = if (isRoomy(start)) start else roomyNear(start, queue, least) ?: return null
        val labels = ByteArray(wide * tall)
        var head = 0
        var tail = 0
        queue[tail++] = seed
        labels[seed] = INSIDE.toByte()
        while (head < tail) {
            val i = queue[head++]
            if (isAtEdge(i)) return null
            around(i) { if (labels[it].toInt() == FREE && isRoomy(it)) { labels[it] = INSIDE.toByte(); queue[tail++] = it } }
        }
        for (i in labels.indices) if (labels[i].toInt() == FREE && isRoomy(i)) {
            labels[i] = OUTSIDE.toByte()
            queue[tail++] = i
        }
        if (least > 0) {
            head = 0
            while (head < tail) {
                val i = queue[head++]
                around(i) { if (labels[it].toInt() == FREE && !isWall[it]) { labels[it] = labels[i]; queue[tail++] = it } }
            }
        }
        val opening = if (seeksOpening) openingIn(labels) ?: return null else null
        for (i in labels.indices) if (isLow[i] && labels[i].toInt() == FREE) {
            var isBeside = false
            around(i) { if (labels[it].toInt() == INSIDE && !isLow[it]) isBeside = true }
            if (!isBeside) {
                labels[i] = OUTSIDE.toByte()
                queue[tail++] = i
            }
        }
        head = 0
        var depth = 0
        var nextDepth = tail
        while (head < tail) {
            if (head == nextDepth) {
                if (++depth == MOST_UNDER_LINE) break
                nextDepth = tail
            }
            val i = queue[head++]
            if (isLow[i] && labels[i].toInt() == INSIDE) continue
            around(i) { if (labels[it].toInt() == FREE) { labels[it] = labels[i]; queue[tail++] = it } }
        }
        for (i in labels.indices) if (labels[i].toInt() == INSIDE && isAtEdge(i)) return null
        return Region(this, labels, opening)
    }

    private fun openingIn(labels: ByteArray): Opening? {
        val doors = HashSet<Int>()
        for (i in labels.indices) if (labels[i].toInt() == INSIDE && !isWall[i]) around(i) {
            if (labels[it].toInt() == OUTSIDE && !isWall[it]) doors += i
        }
        var best: List<Int> = emptyList()
        while (doors.isNotEmpty()) {
            val found = arrayListOf(doors.first().also(doors::remove))
            var head = 0
            while (head < found.size) {
                val i = found[head++]
                for (dy in -2..2) for (dx in -2..2) (i + dy * wide + dx).let { if (doors.remove(it)) found += it }
            }
            if (found.size > best.size) best = found
        }
        if (best.isEmpty()) return null
        val left = best.minOf { it % wide }
        val right = best.maxOf { it % wide }
        val top = best.minOf { it / wide }
        val bottom = best.maxOf { it / wide }
        return Opening(
            worldX((left + right + 1) / 2.0),
            worldY((top + bottom + 1) / 2.0),
            hypot((right - left + 1).toDouble(), (bottom - top + 1).toDouble()) / scale
        )
    }

    private fun roomyNear(start: Int, queue: IntArray, least: Int): Int? {
        val seen = HashSet<Int>()
        var head = 0
        var tail = 0
        queue[tail++] = start
        seen += start
        val reach = least * 2 / 3 + 2
        while (head < tail) {
            val i = queue[head++]
            if (far[i] > least) return i
            around(i) {
                val away = hypot((it % wide - start % wide).toDouble(), (it / wide - start / wide).toDouble())
                if (!isWall[it] && away <= reach && seen.add(it)) queue[tail++] = it
            }
        }
        return null
    }
}
