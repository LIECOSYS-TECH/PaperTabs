// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object SketchEdits {
    private const val LASSO_SHARE = 0.6
    private const val LASSO_POINTS = 96
    private const val ARROW_GAP = 1.5

    fun distance(x: Double, y: Double, x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val dx = x2 - x1
        val dy = y2 - y1
        val whole = dx * dx + dy * dy
        val share = if (whole == 0.0) 0.0 else (((x - x1) * dx + (y - y1) * dy) / whole).coerceIn(0.0, 1.0)
        return hypot(x - x1 - dx * share, y - y1 - dy * share)
    }

    fun isInside(points: DoubleArray, x: Double, y: Double): Boolean {
        var isIn = false
        val count = points.size / 2
        var j = count - 1
        for (i in 0 until count) {
            val yi = points[i * 2 + 1]
            val yj = points[j * 2 + 1]
            if ((yi > y) != (yj > y) && x < (points[j * 2] - points[i * 2]) * (y - yi) / (yj - yi) + points[i * 2]) isIn = !isIn
            j = i
        }
        return isIn
    }

    private fun lineDistance(points: DoubleArray, x: Double, y: Double): Double {
        var least = Double.MAX_VALUE
        if (points.size == 2) return hypot(points[0] - x, points[1] - y)
        for (i in 0 until points.size / 2 - 1) {
            least = minOf(least, distance(x, y, points[i * 2], points[i * 2 + 1], points[i * 2 + 2], points[i * 2 + 3]))
        }
        return least
    }

    internal fun isRubbedAt(item: SketchItem, x: Double, y: Double) =
        item.rubs.any { it.bounds.holds(x, y) && lineDistance(it.points, x, y) <= it.width / 2 }

    private fun away(item: SketchItem, x: Double, y: Double, reach: Double): Double {
        if (!item.bounds.grown(reach).holds(x, y) || isRubbedAt(item, x, y)) return Double.MAX_VALUE
        return when (item) {
            is Fill if item.holds(x, y) -> 0.0
            is Words, is Photo -> if (item.bounds.holds(x, y)) 0.0 else Double.MAX_VALUE
            is Shape if (item.fill != 0 || item.label.isNotBlank()) && isInside(item.body, x, y) -> 0.0
            else -> item.tracks.minOfOrNull { max(it.distance(x, y) - it.half, 0.0) }?.takeIf { it <= reach } ?: Double.MAX_VALUE
        }
    }

    fun itemAt(items: List<SketchItem>, x: Double, y: Double, reach: Double): SketchItem? {
        var nearest: SketchItem? = null
        var least = Double.MAX_VALUE
        for (item in items.asReversed()) {
            val away = away(item, x, y, reach)
            if (away == 0.0) return nearest?.takeIf { least <= reach / 2 } ?: item
            if (away < least) {
                least = away
                nearest = item
            }
        }
        return nearest ?: shapeAt(items, x, y)
    }

    fun wholeThing(items: List<SketchItem>, start: SketchItem): Set<Long> {
        if (start !is Ink) return setOf(start.id)
        val left = items.filterTo(ArrayList()) { it is Ink && it.id != start.id && it.color == start.color && it.isMarker == start.isMarker }
        val found = arrayListOf<SketchItem>(start)
        var at = 0
        while (at < found.size) {
            val one = found[at++]
            left.removeAll { other -> isMeeting(one, other).also { if (it) found += other } }
        }
        return found.mapTo(HashSet()) { it.id }
    }

    private fun isMeeting(one: SketchItem, other: SketchItem): Boolean {
        if (!one.bounds.touches(other.bounds)) return false
        return one.tracks.any { mine -> other.tracks.any { mine.meets(it) { x, y -> !isRubbedAt(one, x, y) && !isRubbedAt(other, x, y) } } }
    }

    fun canBeRubbed(item: SketchItem) = item is Ink || item is Shape || item is Arrow || item is Fill

    fun rubbed(items: List<SketchItem>, path: DoubleArray, radius: Double): List<SketchItem> {
        val whole = Bounds.of(path).grown(radius)
        val sides = path.size / 2 - 1
        var isChanged = false
        val next = items.mapNotNull { item ->
            if (!canBeRubbed(item) || !item.bounds.touches(whole)) return@mapNotNull item
            val box = item.bounds.grown(radius)
            val runs = ArrayList<DoubleArray>()
            var from = -1
            var isHit = false
            for (i in 0..sides) {
                val a = i * 2
                val isBeside = i < sides && min(path[a], path[a + 2]) <= box.right && max(path[a], path[a + 2]) >= box.left &&
                    min(path[a + 1], path[a + 3]) <= box.bottom && max(path[a + 1], path[a + 3]) >= box.top
                if (isBeside && from == -1) from = i
                if (!isBeside && from != -1) {
                    runs += path.copyOfRange(from * 2, i * 2 + 2)
                    from = -1
                }
                if (isBeside && !isHit) isHit = isTouched(item, path[a], path[a + 1], path[a + 2], path[a + 3], radius)
            }
            if (!isHit) return@mapNotNull item
            isChanged = true
            item.rubbed(item.rubs + runs.map { Rub(it, radius * 2) }).takeUnless(::isRubbedOut)
        }
        return if (isChanged) settled(next) else items
    }

    fun shapeAt(items: List<SketchItem>, x: Double, y: Double): Shape? =
        items.filterIsInstance<Shape>().filter { it.bounds.holds(x, y) && isInside(it.body, x, y) }.minByOrNull { it.bounds.width * it.bounds.height }

    fun inLasso(items: List<SketchItem>, lasso: DoubleArray): Set<Long> {
        val box = Bounds.of(lasso)
        return items.filter { item ->
            if (!item.bounds.touches(box)) return@filter false
            val b = item.bounds
            val points = if (item.tracks.isEmpty()) DoubleArray(18) { i -> if (i % 2 == 0) b.left + b.width * (i / 2 % 3) / 2 else b.top + b.height * (i / 6) / 2 }
            else item.tracks.map { it.evenly(max(LASSO_POINTS / item.tracks.size, 2)) }.reduce(DoubleArray::plus)
            var seen = 0
            var inside = 0
            for (i in 0 until points.size / 2) {
                val x = points[i * 2]
                val y = points[i * 2 + 1]
                if (isRubbedAt(item, x, y)) continue
                seen++
                if (isInside(lasso, x, y)) inside++
            }
            seen > 0 && inside >= seen * LASSO_SHARE
        }.mapTo(HashSet()) { it.id }
    }

    fun canHold(item: SketchItem) = item is Shape || item is Words || item is Photo

    fun holderAt(items: List<SketchItem>, x: Double, y: Double, reach: Double): SketchItem? =
        items.filter { canHold(it) && it.bounds.grown(reach).holds(x, y) }.filter { item ->
            val edge = edgeOf(item)
            isInside(edge, x, y) || lineDistance(edge + edge.copyOf(2), x, y) <= reach
        }.minByOrNull { it.bounds.width * it.bounds.height }

    private fun edgeOf(item: SketchItem): DoubleArray = if (item is Shape) item.body else item.bounds.grown(item.bounds.height * 0.05).let {
        doubleArrayOf(it.left, it.top, it.right, it.top, it.right, it.bottom, it.left, it.bottom)
    }

    private fun middleOf(item: SketchItem) = if (item is Shape) item.x to item.y else item.bounds.centerX to item.bounds.centerY

    fun attached(arrow: Arrow, items: List<SketchItem>, reach: Double): Arrow {
        val from = holderAt(items, arrow.x1, arrow.y1, reach)
        val to = holderAt(items, arrow.x2, arrow.y2, reach)
        if (from == null && to == null || from === to) return arrow.copy(from = 0, to = 0)
        if (!arrow.hasStart && !arrow.hasEnd && (from == null || to == null)) return arrow.copy(from = 0, to = 0)
        return arrow.copy(from = from?.id ?: 0, to = to?.id ?: 0)
    }

    fun settled(items: List<SketchItem>): List<SketchItem> {
        if (items.none { it is Arrow && (it.from != 0L || it.to != 0L) }) return items
        val byId = items.associateBy { it.id }
        var isChanged = false
        val next = items.map { item ->
            if (item !is Arrow || (item.from == 0L && item.to == 0L)) return@map item
            settled(item, byId).also { if (it !== item) isChanged = true }
        }
        return if (isChanged) next else items
    }

    private fun settled(arrow: Arrow, byId: Map<Long, SketchItem>): Arrow {
        val from = byId[arrow.from]?.takeIf(::canHold)
        val to = byId[arrow.to]?.takeIf(::canHold)
        val known = if (from?.id == arrow.from.takeIf { it != 0L } && to?.id == arrow.to.takeIf { it != 0L }) arrow
        else arrow.copy(from = from?.id ?: 0, to = to?.id ?: 0)
        if (from == null && to == null) return known
        val (ax, ay) = from?.let(::middleOf) ?: (arrow.x1 to arrow.y1)
        val (bx, by) = to?.let(::middleOf) ?: (arrow.x2 to arrow.y2)
        val straight = known.spanned(ax, ay, bx, by)
        val gap = arrow.width * ARROW_GAP
        val (x1, y1) = from?.let { edgeToward(it, ax, ay, straight.controlX, straight.controlY, gap) ?: edgeToward(it, ax, ay, bx, by, gap) } ?: (ax to ay)
        val (x2, y2) = to?.let { edgeToward(it, bx, by, straight.controlX, straight.controlY, gap) ?: edgeToward(it, bx, by, ax, ay, gap) } ?: (bx to by)
        return known.spanned(x1, y1, x2, y2)
    }

    private fun edgeToward(item: SketchItem, x: Double, y: Double, toX: Double, toY: Double, gap: Double): Pair<Double, Double>? {
        val edge = edgeOf(item)
        val far = hypot(toX - x, toY - y)
        if (far == 0.0) return null
        val dx = (toX - x) / far
        val dy = (toY - y) / far
        var best = -1.0
        val count = edge.size / 2
        for (i in 0 until count) {
            val j = (i + 1) % count
            val ex = edge[j * 2] - edge[i * 2]
            val ey = edge[j * 2 + 1] - edge[i * 2 + 1]
            val cross = dx * ey - dy * ex
            if (abs(cross) < 1e-300) continue
            val px = edge[i * 2] - x
            val py = edge[i * 2 + 1] - y
            val along = (px * ey - py * ex) / cross
            val share = (px * dy - py * dx) / cross
            if (share in 0.0..1.0 && along > best) best = along
        }
        if (best < 0 || best >= far) return null
        val out = minOf(best + gap, far)
        return x + dx * out to y + dy * out
    }

    fun withHead(arrow: Arrow, x: Double, y: Double, reach: Double): Arrow? = when {
        hypot(arrow.x2 - x, arrow.y2 - y) <= reach && !arrow.hasEnd -> arrow.copy(hasEnd = true)
        hypot(arrow.x1 - x, arrow.y1 - y) <= reach && !arrow.hasStart -> arrow.copy(hasStart = true)
        else -> null
    }

    fun changed(items: List<SketchItem>, chosen: Set<Long>, by: Change): List<SketchItem> = settled(items.map { item ->
        if (item.id !in chosen) return@map item
        val next = item.changed(by)
        if (next is Arrow) next.copy(from = next.from.takeIf { it in chosen } ?: 0, to = next.to.takeIf { it in chosen } ?: 0) else next
    })

    fun without(items: List<SketchItem>, gone: Set<Long>) = settled(items.filter { it.id !in gone })

    fun copies(items: List<SketchItem>, firstId: Long, dx: Double, dy: Double): List<SketchItem> {
        val ids = items.withIndex().associate { (index, item) -> item.id to firstId + index }
        return items.map { item ->
            val next = item.changed(Change.move(dx, dy)).withId(ids.getValue(item.id))
            if (next is Arrow) next.copy(from = ids[next.from] ?: 0, to = ids[next.to] ?: 0) else next
        }
    }

    fun isTouched(item: SketchItem, x1: Double, y1: Double, x2: Double, y2: Double, radius: Double): Boolean {
        if (!canBeRubbed(item)) return false
        if (item.tracks.any { it.isNear(x1, y1, x2, y2, radius + it.half) { x, y -> !isRubbedAt(item, x, y) } }) return true
        if (item is Fill) return (item.holds(x1, y1) && !isRubbedAt(item, x1, y1)) || (item.holds(x2, y2) && !isRubbedAt(item, x2, y2))
        return item is Shape && item.fill != 0 && (isInside(item.body, x1, y1) || isInside(item.body, x2, y2))
    }

    fun isRubbedOut(item: SketchItem): Boolean {
        if (item.rubs.isEmpty() || item is Words || item is Photo || (item is Shape && item.label.isNotBlank())) return false
        val reached = item.rubs.map { it.bounds }.reduce(Bounds::joined)
        if (item is Fill && !reached.holds(item.bounds)) return false
        if (item.traces.any { !reached.holds(it.curves.bounds) }) return false
        val rubs = item.rubs.map { it to it.points }
        fun isGone(x: Double, y: Double, half: Double) = rubs.any { (rub, points) ->
            rub.bounds.holds(x, y) && lineDistance(points, x, y) + half * 0.9 <= rub.width / 2 * 1.02
        } || (half > 0 && (0 until 8).all { step ->
            val angle = step * Math.PI / 4
            val px = x + half * 0.95 * kotlin.math.cos(angle)
            val py = y + half * 0.95 * kotlin.math.sin(angle)
            rubs.any { (rub, points) -> rub.bounds.holds(px, py) && lineDistance(points, px, py) <= rub.width / 2 }
        })
        if (item is Fill || (item is Shape && item.fill != 0)) {
            val b = item.bounds
            for (i in 1..15) for (j in 1..15) {
                val x = b.left + b.width * i / 16
                val y = b.top + b.height * j / 16
                if ((if (item is Shape) isInside(item.body, x, y) else (item as Fill).holds(x, y)) && !isGone(x, y, 0.0)) return false
            }
        }
        return item.traces.all { trace ->
            val flat = trace.curves.flatten(trace.width / 8, null)
            val half = trace.width / 2
            (0 until flat.size).all { i ->
                if (!isGone(flat.x(i), flat.y(i), half * flat.weight(i))) return@all false
                if (i == 0) return@all true
                val steps = (hypot(flat.x(i) - flat.x(i - 1), flat.y(i) - flat.y(i - 1)) / max(half, 1e-300)).coerceAtMost(2_000.0).toInt()
                (1..steps).all { s ->
                    val share = s / (steps + 1.0)
                    isGone(flat.x(i - 1) + (flat.x(i) - flat.x(i - 1)) * share, flat.y(i - 1) + (flat.y(i) - flat.y(i - 1)) * share, half * flat.weight(i))
                }
            }
        }
    }
}
