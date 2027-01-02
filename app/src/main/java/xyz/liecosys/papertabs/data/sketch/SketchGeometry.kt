// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class Bounds(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2

    fun grown(by: Double) = Bounds(left - by, top - by, right + by, bottom + by)

    fun joined(other: Bounds) = Bounds(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))

    fun touches(other: Bounds) = left <= other.right && right >= other.left && top <= other.bottom && bottom >= other.top

    fun holds(other: Bounds) = other.left >= left && other.right <= right && other.top >= top && other.bottom <= bottom

    fun holds(x: Double, y: Double) = x in left..right && y in top..bottom

    companion object {
        fun of(points: DoubleArray): Bounds {
            var left = Double.MAX_VALUE
            var top = Double.MAX_VALUE
            var right = -Double.MAX_VALUE
            var bottom = -Double.MAX_VALUE
            for (i in 0 until points.size / 2) {
                left = min(left, points[i * 2])
                right = max(right, points[i * 2])
                top = min(top, points[i * 2 + 1])
                bottom = max(bottom, points[i * 2 + 1])
            }
            return Bounds(left, top, right, bottom)
        }

        fun of(items: List<SketchItem>): Bounds? = items.map { it.bounds }.reduceOrNull(Bounds::joined)
    }
}

class Change(val fromX: Double, val fromY: Double, val toX: Double, val toY: Double, val scaleX: Double = 1.0, val scaleY: Double = 1.0) {
    val size get() = sqrt(abs(scaleX * scaleY))

    fun x(x: Double) = (x - fromX) * scaleX + toX
    fun y(y: Double) = (y - fromY) * scaleY + toY
    fun all(points: DoubleArray) = DoubleArray(points.size) { if (it % 2 == 0) x(points[it]) else y(points[it]) }

    companion object {
        fun move(dx: Double, dy: Double) = Change(0.0, 0.0, dx, dy)
    }
}

class Turn(val x: Double, val y: Double, val angle: Double) {
    private val across = cos(angle)
    private val along = sin(angle)

    fun x(px: Double, py: Double) = x + (px - x) * across - (py - y) * along
    fun y(px: Double, py: Double) = y + (px - x) * along + (py - y) * across
    fun all(points: DoubleArray) = DoubleArray(points.size) { i ->
        val px = points[i - i % 2]
        val py = points[i - i % 2 + 1]
        if (i % 2 == 0) x(px, py) else y(px, py)
    }
}

internal fun even(angle: Double): Double {
    val left = angle - floor(angle / (2 * PI)) * 2 * PI
    return if (left < 1e-9 || 2 * PI - left < 1e-9) 0.0 else left
}
