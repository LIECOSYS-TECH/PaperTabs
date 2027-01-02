// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.hypot
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.Outline
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchItem

private const val MORPH_POINTS = 96

internal fun morphOf(rough: DoubleArray, made: SketchItem, color: Int, width: Double): Morphing {
    val isClosed = made is Shape
    val target = when (made) {
        is Shape -> made.body
        is Arrow -> made.shaft.flat(made.length / 200)
        else -> rough
    }
    val from = evenly(rough, MORPH_POINTS)
    var to = evenly(target, MORPH_POINTS)
    if (isClosed) {
        val clockwise = Outline.area(from) >= 0
        if (clockwise != Outline.area(to) >= 0) to = reversed(to)
        val near = (0 until MORPH_POINTS).minBy { hypot(to[it * 2] - from[0], to[it * 2 + 1] - from[1]) }
        to = DoubleArray(to.size) { to[(it + near * 2) % to.size] }
    } else if (hypot(to[0] - from[0], to[1] - from[1]) > hypot(to[to.size - 2] - from[0], to[to.size - 1] - from[1])) {
        to = reversed(to)
    }
    return Morphing(from, to, isClosed, made.id, color, width)
}

private fun reversed(points: DoubleArray) = DoubleArray(points.size) { points[points.size - 2 - (it - it % 2) + it % 2] }

private fun evenly(points: DoubleArray, count: Int): DoubleArray {
    val n = points.size / 2
    val along = DoubleArray(n)
    for (i in 1 until n) along[i] = along[i - 1] + hypot(points[i * 2] - points[i * 2 - 2], points[i * 2 + 1] - points[i * 2 - 1])
    val out = DoubleArray(count * 2)
    var at = 0
    for (k in 0 until count) {
        val want = along.last() * k / (count - 1)
        while (at < n - 2 && along[at + 1] < want) at++
        val span = along[minOf(at + 1, n - 1)] - along[at]
        val share = if (span > 0) ((want - along[at]) / span).coerceIn(0.0, 1.0) else 0.0
        val next = minOf(at + 1, n - 1)
        out[k * 2] = points[at * 2] + (points[next * 2] - points[at * 2]) * share
        out[k * 2 + 1] = points[at * 2 + 1] + (points[next * 2 + 1] - points[at * 2 + 1]) * share
    }
    return out
}
