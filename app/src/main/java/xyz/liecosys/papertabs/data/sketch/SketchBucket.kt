// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val WIDE_GAPS = listOf(2.0, 4.0, 6.0, 9.0, 14.0, 19.0, 24.0)
private val GAPS = listOf(0.0, 2.0, 4.0, 6.0)
private const val TINY = 8
private const val AROUND = 24
private const val NEAR = 6
private const val MOST_STEPS = 32
private const val STEP_OUT = 2.5
private const val FINE_SIDE = 1_400
private const val FIRST_SIDE = 900

class Poured(val items: List<SketchItem>, val made: Fill?, val changed: Bounds, val isLocked: Boolean = false)

class Opening(val x: Double, val y: Double, val wide: Double)

object SketchBucket {
    fun pour(
        items: List<SketchItem>,
        x: Double,
        y: Double,
        shown: Bounds,
        dp: Double,
        color: Int,
        id: Long,
        isStopped: () -> Boolean = { false },
        onlyAreas: Boolean = false
    ): Poured? {
        val tiny = items.lastOrNull { isWall(it) && it.bounds.grown(NEAR * dp).holds(x, y) && isTiny(it, dp) }
        if (tiny != null && !isHidden(items, items.indexOf(tiny), tiny.bounds.centerX, tiny.bounds.centerY)) {
            val box = tiny.bounds
            filled(items, -1, box.centerX, box.centerY, box.grown(max(box.width, box.height)), dp, color, id, isStopped)?.let { return it }
        }
        val cover = items.indexOfLast { hides(it, x, y) }
        val line = items.indexOfLast { isWall(it) && isOn(it, x, y) }
        val marker = items.indexOfLast { isLine(it) && !isWall(it) && isOn(it, x, y) }
        if (line >= 0 && line >= cover) {
            return filled(items, line, x, y, shown, dp, color, id, isStopped)
                ?: if (isStopped() || onlyAreas) null else recolored(items, max(line, marker), color)
        }
        filled(items, -1, x, y, shown, dp, color, id, isStopped)?.let { return it }
        if (isStopped()) return null
        val under = items.indexOfLast { covers(it, x, y) }
        if (!onlyAreas && marker >= 0 && marker > max(cover, under)) return recolored(items, marker, color)
        if (under >= 0 && under >= cover) return painted(items, under, color)
        if (onlyAreas) return null
        return lineNear(items, x, y, dp)?.let { recolored(items, it, color) }
    }

    fun opening(items: List<SketchItem>, x: Double, y: Double, shown: Bounds, dp: Double, isStopped: () -> Boolean = { false }): Opening? {
        val walls = Walls(items, 0, 0)
        return search(walls, x, y, shown, dp, isStopped) { raster ->
            WIDE_GAPS.firstNotNullOfOrNull { gap -> if (isStopped()) null else raster.region(x, y, gap * dp, seeksOpening = true)?.opening }
        }
    }

    private fun isTiny(item: SketchItem, dp: Double) =
        max(item.bounds.width, item.bounds.height) - (item.lineWidth ?: 0.0) * 1.25 < TINY * dp

    private fun filled(
        items: List<SketchItem>, line: Int, x: Double, y: Double, shown: Bounds, dp: Double, color: Int, id: Long, isStopped: () -> Boolean
    ): Poured? {
        val cover = items.indexOfLast { hides(it, x, y) }
        val under = items.indexOfLast { covers(it, x, y) }
        var at = max(max(line, cover), under) + 1
        var region = regionAt(Walls(items, line + 1, at), x, y, shown, dp, isStopped) ?: return null
        val area = areaOf(region)
        if (under >= 0 && under > line && under >= cover && area / areaOf(items[under]) in 0.85..1.18) return painted(items, under, color)
        val shape = items.filterIsInstance<Shape>().filter {
            it.rubs.isEmpty() && SketchEdits.isInside(it.body, x, y)
        }.minByOrNull { it.bounds.width * it.bounds.height }
        if (shape != null) {
            val own = items.indexOf(shape)
            val isFree = items.take(own).filterIndexed { i, item ->
                i != line && (item is Words || isLine(item))
            }.none { it.bounds.touches(shape.bounds) }
            if (own >= at - 1 && isFree && abs(area / areaOf(shape) - 1) < 0.06) return painted(items, own, color)
        }
        val joined = (items.size - 1 downTo at).firstOrNull { i -> (items[i] as? Fill)?.let { isShared(it, region) } == true }
        if (joined != null) {
            at = joined + 1
            region = regionAt(Walls(items, line + 1, at), x, y, shown, dp, isStopped) ?: region
        }
        val fill = Fill(id, color, region)
        return Poured(items.take(at) + fill + items.drop(at), fill, fill.bounds)
    }

    private fun isShared(fill: Fill, region: List<DoubleArray>): Boolean {
        val box = fill.bounds
        return (1..7).any { i ->
            (1..7).any { j ->
                val x = box.left + box.width * i / 8
                val y = box.top + box.height * j / 8
                fill.holds(x, y) && !SketchEdits.isRubbedAt(fill, x, y) && region.count { SketchEdits.isInside(it, x, y) } % 2 == 1
            }
        }
    }

    private fun recolored(items: List<SketchItem>, at: Int, color: Int): Poured {
        val ids = SketchEdits.piecesOf(items, items[at])
        val lines = items.filter { it.id in ids }
        val box = checkNotNull(Bounds.of(lines))
        if (lines.any { it.isLocked }) return Poured(items, null, box, isLocked = true)
        return Poured(if (lines.all { it.ink == color }) items else items.map { if (it.id in ids) it.colored(color) else it }, null, box)
    }

    private fun painted(items: List<SketchItem>, at: Int, color: Int): Poured {
        val now = items[at]
        if (now.isLocked) return Poured(items, null, now.bounds, isLocked = true)
        val isSame = if (now is Shape) now.fill == color && now.isSolid else now.ink == color
        val next = if (now is Shape) now.filled(color, true) else now.colored(color)
        return Poured(if (isSame) items else items.mapIndexed { i, item -> if (i == at) next else item }, null, now.bounds)
    }

    private fun isLine(item: SketchItem) = item is Ink || item is Shape || item is Arrow

    internal fun isWall(item: SketchItem) = isLine(item) && (item as? Ink)?.isMarker != true

    private fun isOn(item: SketchItem, x: Double, y: Double) =
        item.bounds.holds(x, y) && whole(item).tracks.any { it.distance(x, y) <= it.half } && !SketchEdits.isRubbedAt(item, x, y)

    private fun hides(item: SketchItem, x: Double, y: Double) = when (item) {
        is Photo -> item.extra.strength == 255 && SketchEdits.isInside(item.corners, x, y)
        is Fill -> item.color ushr 24 == 255 && covers(item, x, y)
        is Shape -> item.isSolid && item.fill ushr 24 == 255 && covers(item, x, y)
        else -> false
    }

    private fun isHidden(items: List<SketchItem>, at: Int, x: Double, y: Double) =
        (at + 1 until items.size).any { items[it] is Photo && hides(items[it], x, y) }

    private fun lineNear(items: List<SketchItem>, x: Double, y: Double, dp: Double): Int? {
        val close = items.indices.filter { i ->
            isLine(items[i]) && items[i].bounds.grown(NEAR * dp).holds(x, y) && whole(items[i]).tracks.any {
                it.distance(x, y) <= it.half + NEAR * dp
            }
        }
        return (1..NEAR).firstNotNullOfOrNull { step -> close.lastOrNull { isBeside(items, it, x, y, step * dp, dp) } }
    }

    internal fun isBeside(items: List<SketchItem>, at: Int, x: Double, y: Double, reach: Double, dp: Double): Boolean {
        val item = whole(items[at])
        return (0 until AROUND).any { i ->
            val px = x + reach * cos(i * 2 * PI / AROUND)
            val py = y + reach * sin(i * 2 * PI / AROUND)
            item.tracks.any { it.distance(px, py) <= it.half + dp } && !SketchEdits.isRubbedAt(item, px, py) &&
                (at + 1 until items.size).none { hides(items[it], px, py) }
        }
    }

    private val SketchItem.isArea get() = this is Fill || (this is Shape && fill != 0)

    private fun covers(item: SketchItem, x: Double, y: Double) =
        item.isArea && item.bounds.holds(x, y) && !SketchEdits.isRubbedAt(item, x, y) &&
        if (item is Fill) item.holds(x, y) else item is Shape && SketchEdits.isInside(item.body, x, y)

    private fun areaOf(contours: List<DoubleArray>) = abs(contours.sumOf(Outline::area))

    private fun areaOf(item: SketchItem) = if (item is Fill) areaOf(item.contours) else abs(Outline.area((item as Shape).body))

    private fun regionAt(walls: Walls, x: Double, y: Double, shown: Bounds, dp: Double, isStopped: () -> Boolean): List<DoubleArray>? =
        search(walls, x, y, shown, dp, isStopped) { coarse ->
            GAPS.firstNotNullOfOrNull { gap ->
                val found = (if (isStopped()) null else coarse.region(x, y, gap * dp)) ?: return@firstNotNullOfOrNull null
                val box = found.bounds
                if (gap * 2 * dp > min(box.width, box.height) / 4) return@firstNotNullOfOrNull null
                val fine = Raster(walls, box.grown(max(box.width, box.height) * 0.06 + 3 / coarse.scale + gap * dp), FINE_SIDE)
                (if (fine.scale > coarse.scale * 1.2) fine.region(x, y, gap * dp) else null ?: found)?.contours(walls)
                    ?: found.contours(walls)
            }
        }

    private inline fun <T : Any> search(
        walls: Walls,
        x: Double,
        y: Double,
        shown: Bounds,
        dp: Double,
        isStopped: () -> Boolean,
        look: (Raster) -> T?
    ): T? {
        val used = Bounds.of(walls.items.drop(walls.from).filter(::isWall)) ?: return null
        if (!used.holds(x, y)) return null
        val all = used.grown(max(used.width, used.height) * 0.02 + dp * 4)
        var window = shown
        repeat(MOST_STEPS) {
            if (isStopped()) return null
            look(Raster(walls, window, FIRST_SIDE))?.let { return it }
            if (window.holds(all)) return null
            val wide = window.width * STEP_OUT / 2
            val tall = window.height * STEP_OUT / 2
            window = Bounds(window.centerX - wide, window.centerY - tall, window.centerX + wide, window.centerY + tall)
        }
        return null
    }
}
