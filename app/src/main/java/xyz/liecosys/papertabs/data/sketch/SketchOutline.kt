// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class Outline(val tolerance: Double, private val near: Bounds?) {
    val contours = ArrayList<DoubleArray>()

    fun fill(curves: Curves) = add(curves.flat(tolerance, near), isFilled = true)

    fun fill(points: DoubleArray) = add(points, isFilled = true)

    fun stroke(trace: Trace) {
        val half = trace.width / 2
        val flat = trace.curves.flatten(tolerance, near?.grown(half * WIDEST), near?.let { Brush(it, half, tolerance) })
        if (near != null && flat.isCovering) {
            contours += doubleArrayOf(near.left, near.top, near.right, near.top, near.right, near.bottom, near.left, near.bottom)
            return
        }
        val last = flat.size - 1
        for (i in 0..last) {
            val isBeside = flat.isNear(i) || (i < last && flat.isNear(i + 1))
            if (!isBeside) continue
            val isRepeat = i == last && trace.curves.isClosed
            if (!isRepeat && (i == 0 || i == last || turns(flat, i, half))) circle(flat.x(i), flat.y(i), half * flat.weight(i))
            if (i < last && flat.isNear(i + 1)) {
                segment(flat.x(i), flat.y(i), half * flat.weight(i), flat.x(i + 1), flat.y(i + 1), half * flat.weight(i + 1))
            }
        }
    }

    private fun turns(flat: Flat, i: Int, half: Double): Boolean {
        val ax = flat.x(i) - flat.x(i - 1)
        val ay = flat.y(i) - flat.y(i - 1)
        val bx = flat.x(i + 1) - flat.x(i)
        val by = flat.y(i + 1) - flat.y(i)
        val size = hypot(ax, ay) * hypot(bx, by)
        if (size == 0.0) return true
        val cross = abs(ax * by - ay * bx) / size
        return ax * bx + ay * by < 0 || cross * half * WIDEST > tolerance / 4
    }

    private fun segment(x1: Double, y1: Double, r1: Double, x2: Double, y2: Double, r2: Double) {
        val length = hypot(x2 - x1, y2 - y1)
        if (length == 0.0) return
        val nx = -(y2 - y1) / length
        val ny = (x2 - x1) / length
        add(
            doubleArrayOf(
                x1 - nx * r1, y1 - ny * r1, x2 - nx * r2, y2 - ny * r2, x2 + nx * r2, y2 + ny * r2, x1 + nx * r1, y1 + ny * r1
            ), isFilled = false
        )
    }

    private fun circle(x: Double, y: Double, radius: Double) {
        if (radius <= 0.0) return
        val box = Bounds(x - radius, y - radius, x + radius, y + radius)
        if (near != null && !near.touches(box)) return
        val steps = if (tolerance >= radius) 6 else ceil(PI / acos(1 - tolerance / radius)).coerceAtLeast(6.0).toInt()
        if (steps <= MOST_STEPS) {
            add(DoubleArray(steps * 2) {
                val angle = 2 * PI * (it / 2) / steps
                if (it % 2 == 0) x + radius * cos(angle) else y + radius * sin(angle)
            }, isFilled = false)
        } else {
            add(Curves(Curves.arc(x, y, radius, radius, 0.0, 2 * PI), null, true).flat(tolerance, near), isFilled = false)
        }
    }

    private fun add(points: DoubleArray, isFilled: Boolean) {
        val cut = if (near == null || near.holds(Bounds.of(points))) points else clipped(points, near)
        if (cut.size < 6) return
        if (isFilled || area(cut) >= 0) contours += cut else contours += reversed(cut)
    }

    companion object {
        private const val MOST_STEPS = 160
        private const val WIDEST = 1.3

        fun area(points: DoubleArray): Double {
            var sum = 0.0
            val count = points.size / 2
            val ox = points[0]
            val oy = points[1]
            for (i in 0 until count) {
                val j = (i + 1) % count
                sum += (points[i * 2] - ox) * (points[j * 2 + 1] - oy) - (points[j * 2] - ox) * (points[i * 2 + 1] - oy)
            }
            return sum / 2
        }

        private fun reversed(points: DoubleArray) = DoubleArray(points.size) { points[points.size - 2 - (it - it % 2) + it % 2] }

        fun clipped(points: DoubleArray, box: Bounds): DoubleArray {
            var now = cut(points, 0, box.left, true)
            now = cut(now, 0, box.right, false)
            now = cut(now, 1, box.top, true)
            return cut(now, 1, box.bottom, false)
        }

        private fun cut(points: DoubleArray, axis: Int, edge: Double, keepsMore: Boolean): DoubleArray {
            val count = points.size / 2
            if (count == 0) return points
            var out = DoubleArray(points.size + 8)
            var size = 0
            fun put(x: Double, y: Double) {
                if (size + 2 > out.size) out = out.copyOf(out.size * 2)
                out[size++] = x
                out[size++] = y
            }
            fun isIn(i: Int) = if (keepsMore) points[i * 2 + axis] >= edge else points[i * 2 + axis] <= edge
            for (i in 0 until count) {
                val j = (i + 1) % count
                if (isIn(i)) put(points[i * 2], points[i * 2 + 1])
                if (isIn(i) != isIn(j)) {
                    val from = points[i * 2 + axis]
                    val to = points[j * 2 + axis]
                    val share = (edge - from) / (to - from)
                    val other = points[i * 2 + 1 - axis] + (points[j * 2 + 1 - axis] - points[i * 2 + 1 - axis]) * share
                    if (axis == 0) put(edge, other) else put(other, edge)
                }
            }
            return out.copyOf(size)
        }
    }
}
