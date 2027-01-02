// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

class Trace(val curves: Curves, val width: Double)

class Curves(val points: DoubleArray, val weights: FloatArray?, val isClosed: Boolean) {
    val count get() = (points.size / 2 - 1) / 3
    val bounds: Bounds by lazy { Bounds.of(points) }

    fun placed(shape: Shape) = Curves(
        DoubleArray(points.size) { i ->
            val u = points[i - i % 2]
            val v = points[i - i % 2 + 1]
            if (i % 2 == 0) shape.placeX(u, v) else shape.placeY(u, v)
        }, weights, isClosed
    )

    fun flat(tolerance: Double, near: Bounds? = null): DoubleArray = flatten(tolerance, near).points

    fun flatten(tolerance: Double, near: Bounds?, brush: Brush? = null): Flat {
        val out = Flat()
        val start = weights?.get(0) ?: 1f
        if (brush != null && brush.covers(points[0], points[1], start)) return out.also { it.isCovering = true }
        out.add(points[0], points[1], start, true)
        for (i in 0 until count) {
            if (out.isCovering) return out
            val at = i * 6
            split(
                out, tolerance, near, brush, 0,
                points[at], points[at + 1], points[at + 2], points[at + 3], points[at + 4], points[at + 5], points[at + 6], points[at + 7],
                weights?.get(i) ?: 1f, weights?.get(i + 1) ?: 1f
            )
        }
        return out
    }

    private fun split(
        out: Flat, tolerance: Double, near: Bounds?, brush: Brush?, depth: Int,
        x0: Double, y0: Double, x1: Double, y1: Double, x2: Double, y2: Double, x3: Double, y3: Double, from: Float, to: Float
    ) {
        if (out.isCovering) return
        if (brush != null && brush.covers(x3, y3, to)) {
            out.isCovering = true
            return
        }
        if (near != null) {
            val isAway = brush != null &&
                brush.misses(
                    min(min(x0, x1), min(x2, x3)),
                    min(min(y0, y1), min(y2, y3)),
                    max(max(x0, x1), max(x2, x3)),
                    max(max(y0, y1), max(y2, y3)),
                    max(from, to)
                ) ||
                max(max(x0, x1), max(x2, x3)) < near.left || min(min(x0, x1), min(x2, x3)) > near.right ||
                max(max(y0, y1), max(y2, y3)) < near.top || min(min(y0, y1), min(y2, y3)) > near.bottom
            if (isAway) {
                out.add(x3, y3, to, false)
                return
            }
        }
        val dx = x3 - x0
        val dy = y3 - y0
        val chord = hypot(dx, dy)
        val off = if (chord < 1e-300) {
            max(hypot(x1 - x0, y1 - y0), hypot(x2 - x0, y2 - y0))
        } else {
            val along1 = ((x1 - x0) * dx + (y1 - y0) * dy) / chord
            val along2 = ((x2 - x0) * dx + (y2 - y0) * dy) / chord
            val side = max(abs((x1 - x0) * dy - (y1 - y0) * dx), abs((x2 - x0) * dy - (y2 - y0) * dx)) / chord
            max(side, max(max(-along1, along1 - chord), max(-along2, along2 - chord)))
        }
        if (off <= tolerance || depth >= DEEPEST) {
            out.add(x3, y3, to, true)
            return
        }
        val x01 = (x0 + x1) / 2
        val y01 = (y0 + y1) / 2
        val x12 = (x1 + x2) / 2
        val y12 = (y1 + y2) / 2
        val x23 = (x2 + x3) / 2
        val y23 = (y2 + y3) / 2
        val xa = (x01 + x12) / 2
        val ya = (y01 + y12) / 2
        val xb = (x12 + x23) / 2
        val yb = (y12 + y23) / 2
        val x = (xa + xb) / 2
        val y = (ya + yb) / 2
        val middle = (from + to) / 2
        split(out, tolerance, near, brush, depth + 1, x0, y0, x01, y01, xa, ya, x, y, from, middle)
        split(out, tolerance, near, brush, depth + 1, x, y, xb, yb, x23, y23, x3, y3, middle, to)
    }

    fun piece(index: Int, from: Double, to: Double): DoubleArray {
        val p = DoubleArray(8) { points[index * 6 + it] }
        fun at(axis: Int, a: Double, b: Double, c: Double): Double {
            fun mix(u: Double, v: Double, t: Double) = u + (v - u) * t
            val q0 = mix(p[axis], p[2 + axis], a)
            val q1 = mix(p[2 + axis], p[4 + axis], a)
            val q2 = mix(p[4 + axis], p[6 + axis], a)
            return mix(mix(q0, q1, b), mix(q1, q2, b), c)
        }
        return doubleArrayOf(
            at(0, from, from, from), at(1, from, from, from), at(0, from, from, to), at(1, from, from, to),
            at(0, from, to, to), at(1, from, to, to), at(0, to, to, to), at(1, to, to, to)
        )
    }

    companion object {
        private const val DEEPEST = 40

        fun straight(corners: DoubleArray, isClosed: Boolean): Curves {
            val count = corners.size / 2
            val sides = if (isClosed) count else count - 1
            val out = DoubleArray(sides * 6 + 2)
            out[0] = corners[0]
            out[1] = corners[1]
            for (i in 0 until sides) {
                val a = i * 2
                val b = (i + 1) % count * 2
                for (axis in 0..1) {
                    out[i * 6 + 2 + axis] = corners[a + axis] + (corners[b + axis] - corners[a + axis]) / 3
                    out[i * 6 + 4 + axis] = corners[a + axis] + (corners[b + axis] - corners[a + axis]) * 2 / 3
                    out[i * 6 + 6 + axis] = corners[b + axis]
                }
            }
            return Curves(out, null, isClosed)
        }

        fun bent(x1: Double, y1: Double, cx: Double, cy: Double, x2: Double, y2: Double) = Curves(
            doubleArrayOf(
                x1, y1, x1 + (cx - x1) * 2 / 3, y1 + (cy - y1) * 2 / 3, x2 + (cx - x2) * 2 / 3, y2 + (cy - y2) * 2 / 3, x2, y2
            ), null, false
        )

        fun through(points: DoubleArray, weights: FloatArray?): Curves {
            val count = points.size / 2
            if (count == 1) {
                return Curves(DoubleArray(8) { points[it % 2] }, weights?.let { floatArrayOf(it[0], it[0]) }, false)
            }
            val out = DoubleArray((count - 1) * 6 + 2)
            out[0] = points[0]
            out[1] = points[1]
            for (i in 0 until count - 1) for (axis in 0..1) {
                val before = points[max(i - 1, 0) * 2 + axis]
                val from = points[i * 2 + axis]
                val to = points[(i + 1) * 2 + axis]
                val after = points[min(i + 2, count - 1) * 2 + axis]
                out[i * 6 + 2 + axis] = from + (to - before) / 6
                out[i * 6 + 4 + axis] = to - (after - from) / 6
                out[i * 6 + 6 + axis] = to
            }
            return Curves(out, weights, false)
        }

        fun arc(centerX: Double, centerY: Double, radiusX: Double, radiusY: Double, from: Double, sweep: Double): DoubleArray {
            val parts = max(1, ceil(abs(sweep) / (PI / 8) - 1e-9).toInt())
            val step = sweep / parts
            val pull = 4.0 / 3 * tan(step / 4)
            val out = DoubleArray(parts * 6 + 2)
            for (i in 0..parts) {
                val angle = from + step * i
                val x = cos(angle)
                val y = sin(angle)
                out[i * 6] = centerX + radiusX * x
                out[i * 6 + 1] = centerY + radiusY * y
                if (i > 0) {
                    out[i * 6 - 2] = centerX + radiusX * (x + pull * y)
                    out[i * 6 - 1] = centerY + radiusY * (y - pull * x)
                }
                if (i < parts) {
                    out[i * 6 + 2] = centerX + radiusX * (x - pull * y)
                    out[i * 6 + 3] = centerY + radiusY * (y + pull * x)
                }
            }
            return out
        }

        fun chained(vararg parts: DoubleArray): DoubleArray {
            var out = parts[0]
            for (part in parts.drop(1)) {
                val x = out[out.size - 2]
                val y = out[out.size - 1]
                if (hypot(part[0] - x, part[1] - y) > 1e-9) {
                    out += doubleArrayOf(
                        x + (part[0] - x) / 3, y + (part[1] - y) / 3, x + (part[0] - x) * 2 / 3, y + (part[1] - y) * 2 / 3, part[0], part[1]
                    )
                }
                out += part.copyOfRange(2, part.size)
            }
            return out
        }
    }
}

class Brush(private val near: Bounds, private val half: Double, private val tolerance: Double) {
    fun covers(x: Double, y: Double, weight: Float) =
        hypot(max(x - near.left, near.right - x), max(y - near.top, near.bottom - y)) <= half * weight - tolerance

    fun misses(left: Double, top: Double, right: Double, bottom: Double, weight: Float) =
        hypot(
            max(0.0, max(near.left - right, left - near.right)),
            max(0.0, max(near.top - bottom, top - near.bottom))
        ) > half * weight + tolerance
}

class Flat {
    var isCovering = false
    private var store = DoubleArray(64)
    private var weights = FloatArray(32)
    private var near = BooleanArray(32)
    var size = 0
        private set

    val points: DoubleArray get() = store.copyOf(size * 2)

    fun add(x: Double, y: Double, weight: Float, isNear: Boolean) {
        if (size == weights.size) {
            store = store.copyOf(size * 4)
            weights = weights.copyOf(size * 2)
            near = near.copyOf(size * 2)
        }
        store[size * 2] = x
        store[size * 2 + 1] = y
        weights[size] = weight
        near[size] = isNear
        size++
    }

    fun x(i: Int) = store[i * 2]
    fun y(i: Int) = store[i * 2 + 1]
    fun weight(i: Int) = weights[i]
    fun isNear(i: Int) = near[i]
}
