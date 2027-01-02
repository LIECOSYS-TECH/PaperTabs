// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class Track(val points: DoubleArray, val half: Double) {
    private val sides = max(points.size / 2 - 1, 1)
    private val groups = (sides + GROUP - 1) / GROUP
    private val boxes = DoubleArray(groups * 4).also { out ->
        for (group in 0 until groups) {
            var left = Double.MAX_VALUE
            var top = Double.MAX_VALUE
            var right = -Double.MAX_VALUE
            var bottom = -Double.MAX_VALUE
            for (i in group * GROUP..min((group + 1) * GROUP, points.size / 2 - 1)) {
                left = min(left, points[i * 2])
                right = max(right, points[i * 2])
                top = min(top, points[i * 2 + 1])
                bottom = max(bottom, points[i * 2 + 1])
            }
            out[group * 4] = left
            out[group * 4 + 1] = top
            out[group * 4 + 2] = right
            out[group * 4 + 3] = bottom
        }
    }

    private fun end(i: Int) = min(i + 1, points.size / 2 - 1)

    fun distance(x: Double, y: Double, most: Double = Double.MAX_VALUE): Double {
        var least = most
        for (group in 0 until groups) {
            val dx = max(max(boxes[group * 4] - x, x - boxes[group * 4 + 2]), 0.0)
            val dy = max(max(boxes[group * 4 + 1] - y, y - boxes[group * 4 + 3]), 0.0)
            if (dx > least || dy > least) continue
            for (i in group * GROUP until min((group + 1) * GROUP, sides)) {
                val j = end(i)
                least = min(least, SketchEdits.distance(x, y, points[i * 2], points[i * 2 + 1], points[j * 2], points[j * 2 + 1]))
            }
        }
        return least
    }

    fun nearest(x: Double, y: Double, most: Double): DoubleArray? {
        var least = most
        var found: DoubleArray? = null
        for (group in 0 until groups) {
            val dx = max(max(boxes[group * 4] - x, x - boxes[group * 4 + 2]), 0.0)
            val dy = max(max(boxes[group * 4 + 1] - y, y - boxes[group * 4 + 3]), 0.0)
            if (dx > least || dy > least) continue
            for (i in group * GROUP until min((group + 1) * GROUP, sides)) {
                val j = end(i)
                val sideX = points[j * 2] - points[i * 2]
                val sideY = points[j * 2 + 1] - points[i * 2 + 1]
                val whole = sideX * sideX + sideY * sideY
                val share = if (whole == 0.0) 0.0 else (
                    ((x - points[i * 2]) * sideX + (y - points[i * 2 + 1]) * sideY) / whole
                ).coerceIn(0.0, 1.0)
                val px = points[i * 2] + sideX * share
                val py = points[i * 2 + 1] + sideY * share
                val away = hypot(px - x, py - y)
                if (away <= least) {
                    least = away
                    found = doubleArrayOf(px, py)
                }
            }
        }
        return found
    }

    fun isNear(
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        reach: Double,
        isWanted: (Double, Double) -> Boolean = { _, _ -> true }
    ): Boolean {
        val left = min(x1, x2) - reach
        val right = max(x1, x2) + reach
        val top = min(y1, y2) - reach
        val bottom = max(y1, y2) + reach
        for (group in 0 until groups) {
            if (boxes[group * 4] > right || boxes[group * 4 + 2] < left || boxes[group * 4 + 1] > bottom || boxes[group * 4 + 3] < top) {
                continue
            }
            for (i in group * GROUP until min((group + 1) * GROUP, sides)) {
                val j = end(i)
                val ax = points[i * 2]
                val ay = points[i * 2 + 1]
                val bx = points[j * 2]
                val by = points[j * 2 + 1]
                if (min(ax, bx) > right || max(ax, bx) < left || min(ay, by) > bottom || max(ay, by) < top) continue
                if (isCrossing(ax, ay, bx, by, x1, y1, x2, y2) ||
                    SketchEdits.distance(x1, y1, ax, ay, bx, by) <= reach || SketchEdits.distance(x2, y2, ax, ay, bx, by) <= reach ||
                    SketchEdits.distance(ax, ay, x1, y1, x2, y2) <= reach || SketchEdits.distance(bx, by, x1, y1, x2, y2) <= reach
                ) {
                    if (isWanted((ax + bx) / 2, (ay + by) / 2)) return true
                }
            }
        }
        return false
    }

    fun meets(other: Track, isWanted: (Double, Double) -> Boolean): Boolean {
        val reach = half + other.half
        for (group in 0 until groups) {
            for (theirs in 0 until other.groups) {
                if (boxes[group * 4] - reach > other.boxes[theirs * 4 + 2] || boxes[group * 4 + 2] + reach < other.boxes[theirs * 4] ||
                    boxes[group * 4 + 1] - reach > other.boxes[theirs * 4 + 3] || boxes[group * 4 + 3] + reach < other.boxes[theirs * 4 + 1]
                ) continue
                for (i in group * GROUP until min((group + 1) * GROUP, sides)) {
                    val j = end(i)
                    if (other.isNearGroup(theirs, points[i * 2], points[i * 2 + 1], points[j * 2], points[j * 2 + 1], reach, isWanted)) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun isNearGroup(
        group: Int,
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        reach: Double,
        isWanted: (Double, Double) -> Boolean
    ): Boolean {
        for (i in group * GROUP until min((group + 1) * GROUP, sides)) {
            val j = end(i)
            val ax = points[i * 2]
            val ay = points[i * 2 + 1]
            val bx = points[j * 2]
            val by = points[j * 2 + 1]
            if (min(ax, bx) - reach > max(x1, x2) || max(ax, bx) + reach < min(x1, x2) ||
                min(ay, by) - reach > max(y1, y2) || max(ay, by) + reach < min(y1, y2)
            ) continue
            if (isCrossing(ax, ay, bx, by, x1, y1, x2, y2) ||
                SketchEdits.distance(x1, y1, ax, ay, bx, by) <= reach || SketchEdits.distance(x2, y2, ax, ay, bx, by) <= reach ||
                SketchEdits.distance(ax, ay, x1, y1, x2, y2) <= reach || SketchEdits.distance(bx, by, x1, y1, x2, y2) <= reach
            ) {
                if (isWanted((ax + bx + x1 + x2) / 4, (ay + by + y1 + y2) / 4)) return true
            }
        }
        return false
    }

    fun evenly(count: Int): DoubleArray {
        val out = DoubleArray(count * 2)
        var whole = 0.0
        for (i in 0 until sides) whole += hypot(points[end(i) * 2] - points[i * 2], points[end(i) * 2 + 1] - points[i * 2 + 1])
        var side = 0
        var passed = 0.0
        for (k in 0 until count) {
            val want = whole * (k + 0.5) / count
            var long = hypot(points[end(side) * 2] - points[side * 2], points[end(side) * 2 + 1] - points[side * 2 + 1])
            while (side < sides - 1 && passed + long < want) {
                passed += long
                side++
                long = hypot(points[end(side) * 2] - points[side * 2], points[end(side) * 2 + 1] - points[side * 2 + 1])
            }
            val share = if (long > 0) ((want - passed) / long).coerceIn(0.0, 1.0) else 0.0
            for (axis in 0..1) out[k * 2 + axis] = points[side * 2 + axis] + (
                points[end(side) * 2 + axis] - points[side * 2 + axis]
            ) * share
        }
        return out
    }

    private companion object {
        const val GROUP = 24

        fun side(ax: Double, ay: Double, bx: Double, by: Double, x: Double, y: Double) = (bx - ax) * (y - ay) - (by - ay) * (x - ax)

        fun isCrossing(ax: Double, ay: Double, bx: Double, by: Double, cx: Double, cy: Double, dx: Double, dy: Double) =
            (side(ax, ay, bx, by, cx, cy) > 0) != (side(ax, ay, bx, by, dx, dy) > 0) &&
                (side(cx, cy, dx, dy, ax, ay) > 0) != (side(cx, cy, dx, dy, bx, by) > 0)
    }
}
