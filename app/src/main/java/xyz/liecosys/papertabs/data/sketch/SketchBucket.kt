// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class Poured(val items: List<SketchItem>, val made: Fill?)

object SketchBucket {
    private const val FIRST_SIDE = 900
    private const val FINE_SIDE = 1_400
    private const val STEP_OUT = 2.5
    private const val MOST_STEPS = 32
    private const val LEAST_LINE = 2.2f
    private const val FREE = 0
    private const val INSIDE = 1
    private const val OUTSIDE = 2
    private const val SPECK = 12.0
    private const val ROUGHNESS = 0.75
    private val Gaps = doubleArrayOf(0.0, 3.0, 7.0, 12.0)

    fun pour(items: List<SketchItem>, x: Double, y: Double, shown: Bounds, dp: Double, color: Int, id: Long): Poured? {
        val under = items.lastOrNull { covers(it, x, y) }
        val region = regionAt(items, x, y, shown, dp)
        if (region == null) return under?.let { Poured(items.map { if (it === under) colored(it, color) else it }, null) }
        val area = areaOf(region)
        if (under != null && area / areaOf(under) in 0.85..1.18) return Poured(items.map { if (it === under) colored(it, color) else it }, null)
        val fill = Fill(id, color, region)
        val shape = items.filterIsInstance<Shape>().filter { it.rubs.isEmpty() && SketchEdits.isInside(it.body, x, y) }.minByOrNull { it.bounds.width * it.bounds.height }
        if (shape != null && abs(area / areaOf(shape) - 1) < 0.06 && items.takeWhile { it !== shape }.none { it.bounds.touches(shape.bounds) }) {
            return Poured(items.map { if (it === shape) shape.filled(color, true) else it }, null)
        }
        val first = items.indexOfFirst { !it.isArea && it.bounds.touches(fill.bounds) }.let { if (it == -1) items.size else it }
        val at = max(first, if (under == null) 0 else items.indexOf(under) + 1)
        return Poured(items.take(at) + fill + items.drop(at), fill)
    }

    private val SketchItem.isArea get() = this is Fill || (this is Shape && fill != 0)

    private fun covers(item: SketchItem, x: Double, y: Double) = item.isArea && item.bounds.holds(x, y) && !SketchEdits.isRubbedAt(item, x, y) &&
        if (item is Fill) item.holds(x, y) else item is Shape && SketchEdits.isInside(item.body, x, y)

    private fun colored(item: SketchItem, color: Int) = if (item is Shape) item.filled(color, true) else item.colored(color)

    private fun areaOf(contours: List<DoubleArray>) = abs(contours.sumOf(Outline::area))

    private fun areaOf(item: SketchItem) = if (item is Fill) areaOf(item.contours) else abs(Outline.area((item as Shape).body))

    internal fun regionAt(items: List<SketchItem>, x: Double, y: Double, shown: Bounds, dp: Double): List<DoubleArray>? {
        val walls = items.filter { it is Ink || it is Shape || it is Arrow }
        val used = Bounds.of(walls) ?: return null
        if (!used.holds(x, y)) return null
        val all = used.grown(max(used.width, used.height) * 0.02 + dp * 4)
        var window = shown
        repeat(MOST_STEPS) {
            val coarse = Raster(walls, window, FIRST_SIDE)
            for (gap in Gaps) {
                val found = coarse.region(x, y, gap * dp) ?: continue
                val box = found.bounds
                val fine = Raster(walls, box.grown(max(box.width, box.height) * 0.06 + 3 / coarse.scale + gap * dp), FINE_SIDE)
                return (if (fine.scale > coarse.scale * 1.2) fine.region(x, y, gap * dp) else null ?: found)?.contours() ?: found.contours()
            }
            if (window.holds(all)) return null
            val wide = window.width * STEP_OUT / 2
            val tall = window.height * STEP_OUT / 2
            window = Bounds(window.centerX - wide, window.centerY - tall, window.centerX + wide, window.centerY + tall)
        }
        return null
    }

    private class Region(private val raster: Raster, private val labels: ByteArray) {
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
            Bounds(raster.worldX(left.toDouble()), raster.worldY(top.toDouble()), raster.worldX(right.toDouble()), raster.worldY(bottom.toDouble()))
        }

        fun contours(): List<DoubleArray>? {
            val loops = Contours.of(labels, raster.wide, raster.tall, INSIDE.toByte()).filter { abs(Outline.area(it)) >= SPECK }
                .map { Contours.simple(it, ROUGHNESS) }.filter { it.size >= 6 }
            if (loops.none { Outline.area(it) > 0 }) return null
            return loops.sortedByDescending { Outline.area(it) }.map { loop -> DoubleArray(loop.size) { if (it % 2 == 0) raster.worldX(loop[it]) else raster.worldY(loop[it]) } }
        }
    }

    private class Raster(walls: List<SketchItem>, private val window: Bounds, side: Int) {
        val scale = side / max(max(window.width, window.height), 1e-12)
        val wide = (window.width * scale).roundToInt().coerceIn(8, side)
        val tall = (window.height * scale).roundToInt().coerceIn(8, side)
        private val isWall = BooleanArray(wide * tall)
        private val far: IntArray by lazy { distances() }

        fun worldX(x: Double) = window.left + x / scale
        fun worldY(y: Double) = window.top + y / scale

        init {
            val bitmap = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val line = Paint().apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val open = Paint(line).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
            walls.forEach { item ->
                if (!item.bounds.touches(window)) return@forEach
                val rubs = item.rubs.filter { it.bounds.touches(window) }
                if (rubs.isNotEmpty()) canvas.saveLayer(null, null)
                item.traces.forEach { draw(canvas, it, line, LEAST_LINE) }
                rubs.forEach { draw(canvas, Trace(Curves.through(it.points, null), it.width), open, 0f) }
                if (rubs.isNotEmpty()) canvas.restore()
            }
            val pixels = IntArray(wide * tall)
            bitmap.getPixels(pixels, 0, wide, 0, 0, wide, tall)
            bitmap.recycle()
            for (i in pixels.indices) isWall[i] = pixels[i] ushr 24 != 0
        }

        private fun draw(canvas: Canvas, trace: Trace, paint: Paint, least: Float) {
            val near = window.grown(trace.width)
            if (!trace.curves.bounds.grown(trace.width).touches(window)) return
            val flat = trace.curves.flatten(0.4 / scale, near)
            val path = Path()
            for (i in 0 until flat.size) {
                val x = ((flat.x(i) - window.left) * scale).toFloat()
                val y = ((flat.y(i) - window.top) * scale).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            paint.strokeWidth = max((trace.width * scale).toFloat(), least)
            canvas.drawPath(path, paint)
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

        fun region(x: Double, y: Double, gap: Double): Region? {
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
            head = 0
            while (head < tail) {
                val i = queue[head++]
                around(i) { if (labels[it].toInt() == FREE) { labels[it] = labels[i]; queue[tail++] = it } }
            }
            for (i in labels.indices) if (labels[i].toInt() == INSIDE && isAtEdge(i)) return null
            return Region(this, labels)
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
}

internal object Contours {
    private val stepX = intArrayOf(1, 0, -1, 0)
    private val stepY = intArrayOf(0, 1, 0, -1)

    fun of(labels: ByteArray, wide: Int, tall: Int, wanted: Byte): List<DoubleArray> {
        val across = wide + 1
        val ways = ByteArray(across * (tall + 1))
        fun isIn(x: Int, y: Int) = x in 0 until wide && y in 0 until tall && labels[y * wide + x] == wanted
        fun mark(x: Int, y: Int, way: Int) {
            ways[y * across + x] = (ways[y * across + x].toInt() or (1 shl way)).toByte()
        }
        for (y in 0 until tall) for (x in 0 until wide) {
            if (!isIn(x, y)) continue
            if (!isIn(x, y - 1)) mark(x, y, 0)
            if (!isIn(x + 1, y)) mark(x + 1, y, 1)
            if (!isIn(x, y + 1)) mark(x + 1, y + 1, 2)
            if (!isIn(x - 1, y)) mark(x, y + 1, 3)
        }
        val loops = ArrayList<DoubleArray>()
        for (start in ways.indices) while (ways[start].toInt() != 0) {
            val points = Growing()
            var at = start
            var way = Integer.numberOfTrailingZeros(ways[start].toInt())
            while (true) {
                ways[at] = (ways[at].toInt() and (1 shl way).inv()).toByte()
                points.add(at % across + stepX[way] / 2.0, at / across + stepY[way] / 2.0)
                at += stepX[way] + stepY[way] * across
                if (at == start) break
                val open = ways[at].toInt()
                way = intArrayOf((way + 1) % 4, way, (way + 3) % 4).firstOrNull { open and (1 shl it) != 0 } ?: break
            }
            loops += points.all()
        }
        return loops
    }

    private class Growing {
        private var store = DoubleArray(128)
        private var size = 0

        fun add(x: Double, y: Double) {
            if (size + 2 > store.size) store = store.copyOf(store.size * 2)
            store[size++] = x
            store[size++] = y
        }

        fun all(): DoubleArray = store.copyOf(size)
    }

    fun simple(loop: DoubleArray, tolerance: Double): DoubleArray {
        val count = loop.size / 2
        if (count < 8) return loop
        val opposite = (0 until count).maxBy { hypot(loop[it * 2] - loop[0], loop[it * 2 + 1] - loop[1]) }
        val keeps = BooleanArray(count + 1)
        keeps[0] = true
        keeps[opposite] = true
        val waiting = ArrayDeque(listOf(0 to opposite, opposite to count))
        while (waiting.isNotEmpty()) {
            val (from, to) = waiting.removeLast()
            var most = tolerance
            var at = -1
            val end = to % count
            for (i in from + 1 until to) {
                val away = SketchEdits.distance(loop[i * 2], loop[i * 2 + 1], loop[from * 2], loop[from * 2 + 1], loop[end * 2], loop[end * 2 + 1])
                if (away > most) {
                    most = away
                    at = i
                }
            }
            if (at == -1) continue
            keeps[at] = true
            waiting += from to at
            waiting += at to to
        }
        val kept = (0 until count).filter { keeps[it] }
        return DoubleArray(kept.size * 2) { loop[kept[it / 2] * 2 + it % 2] }
    }
}
