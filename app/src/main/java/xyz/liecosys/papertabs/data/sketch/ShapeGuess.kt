// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

sealed interface Guess {
    class Line(
        val x1: Double,
        val y1: Double,
        val x2: Double,
        val y2: Double,
        val bend: Double,
        val hasStart: Boolean,
        val hasEnd: Boolean
    ) : Guess
    class Closed(
        val form: Form,
        val x: Double,
        val y: Double,
        val ax: Double,
        val ay: Double,
        val bx: Double,
        val by: Double,
        val corners: DoubleArray
    ) : Guess
    class Head(val x: Double, val y: Double) : Guess
}

internal class Dot(val x: Double, val y: Double)

internal fun Dot.to(o: Dot) = hypot(o.x - x, o.y - y)

object ShapeGuess {
    private const val COUNT = 128
    private const val CLOSE_ENOUGH = 0.22
    internal const val STRAIGHT = 0.055
    internal const val LEVEL = 0.2
    internal const val EVEN = 1.16
    internal const val TIP_NEAR = 0.05

    fun of(points: DoubleArray): Guess? {
        if (points.size < 8) return null
        val box = Bounds.of(points)
        val size = hypot(box.width, box.height)
        if (size <= 0.0) return null
        val raw = List(points.size / 2) { Dot((points[it * 2] - box.centerX) / size, (points[it * 2 + 1] - box.centerY) / size) }
        val path = smoothed(evenly(raw, COUNT))
        val guess = guess(path) ?: return null
        fun x(v: Double) = v * size + box.centerX
        fun y(v: Double) = v * size + box.centerY
        return when (guess) {
            is Guess.Line -> Guess.Line(x(guess.x1), y(guess.y1), x(guess.x2), y(guess.y2), guess.bend, guess.hasStart, guess.hasEnd)
            is Guess.Head -> Guess.Head(x(guess.x), y(guess.y))
            is Guess.Closed -> Guess.Closed(
                guess.form, x(guess.x), y(guess.y), guess.ax * size, guess.ay * size, guess.bx * size, guess.by * size, guess.corners
            )
        }
    }

    internal fun lengthOf(path: List<Dot>) = path.zipWithNext { a, b -> a.to(b) }.sum()

    private fun evenly(path: List<Dot>, count: Int): List<Dot> {
        val step = lengthOf(path) / (count - 1)
        if (step <= 0.0) return path
        val out = ArrayList<Dot>(count)
        out += path[0]
        var left = step
        for (i in 1 until path.size) {
            var from = path[i - 1]
            var gap = from.to(path[i])
            while (gap >= left && out.size < count) {
                val share = left / gap
                from = Dot(from.x + (path[i].x - from.x) * share, from.y + (path[i].y - from.y) * share)
                out += from
                gap = from.to(path[i])
                left = step
                if (gap == 0.0) break
            }
            left -= gap
        }
        while (out.size < count) out += path.last()
        return out
    }

    private fun smoothed(path: List<Dot>) = List(path.size) { i ->
        if (i == 0 || i == path.size - 1) path[i] else Dot(
            (path[i - 1].x + 2 * path[i].x + path[i + 1].x) / 4,
            (path[i - 1].y + 2 * path[i].y + path[i + 1].y) / 4
        )
    }

    internal fun turnings(path: List<Dot>, isClosed: Boolean, reach: Int): DoubleArray {
        val n = path.size
        return DoubleArray(n) { i ->
            if (!isClosed && (i < reach || i >= n - reach)) return@DoubleArray 0.0
            val a = path[Math.floorMod(i - reach, n)]
            val b = path[i]
            val c = path[(i + reach) % n]
            angleBetween(b.x - a.x, b.y - a.y, c.x - b.x, c.y - b.y)
        }
    }

    internal fun angleBetween(ax: Double, ay: Double, bx: Double, by: Double) = atan2(ax * by - ay * bx, ax * bx + ay * by)

    internal fun offLine(p: Dot, a: Dot, b: Dot): Double {
        val chord = a.to(b)
        return if (chord == 0.0) p.to(a) else ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)) / chord
    }

    private fun guess(path: List<Dot>): Guess? {
        val length = lengthOf(path)
        val gap = path.first().to(path.last())
        cylinderOf(path)?.let { return it }
        if (gap > 0.09 * length) lineOf(path, length, gap)?.let { return it }
        val closed = closedPart(path, length)
        if (closed != null) shapeOf(closed)?.let { return it }
        return null
    }

    private fun closedPart(path: List<Dot>, length: Double): List<Dot>? {
        val n = path.size
        var best: Pair<Int, Int>? = null
        var least = Double.MAX_VALUE
        val edge = n / 6
        for (i in 0..edge) for (j in n - 1 - edge until n) {
            val cost = path[i].to(path[j]) + (i + n - 1 - j) * length / n * 0.12
            if (cost < least) {
                least = cost
                best = i to j
            }
        }
        val (i, j) = best ?: return null
        if (path[i].to(path[j]) > CLOSE_ENOUGH * min(1.0, length / 2)) return null
        val part = path.subList(i, j + 1)
        val ring = evenly(part + part.first(), COUNT + 1).dropLast(1)
        return if (areaOf(ring) < 0) ring.asReversed() else ring
    }

    private fun areaOf(ring: List<Dot>): Double {
        var sum = 0.0
        for (i in ring.indices) {
            val b = ring[(i + 1) % ring.size]
            sum += ring[i].x * b.y - b.x * ring[i].y
        }
        return sum / 2
    }

    internal class Corner(val at: Int, val turn: Double)

    internal fun cornersOf(ring: List<Dot>): List<Corner> {
        val n = ring.size
        val reach = 5
        val turns = turnings(ring, true, reach)
        val out = ArrayList<Corner>()
        for (i in 0 until n) {
            val here = abs(turns[i])
            if (here < 0.5) continue
            val isTop = (-reach..reach).all { d ->
                val other = abs(turns[Math.floorMod(i + d, n)])
                other < here || (other == here && d >= 0)
            }
            if (isTop) out += Corner(i, turns[i])
        }
        return out
    }

    private fun shapeOf(ring: List<Dot>): Guess? {
        crossedStarOf(ring)?.let { return it }
        starOf(ring)?.let { return it }
        if (isCloud(ring)) return boxed(Form.Cloud, ring)
        bubbleOf(ring)?.let { return it }
        val polygon = polygonOf(ring)
        val oval = ovalOf(ring)
        if (polygon == null || oval == null) return polygon?.let(::shaped) ?: oval
        val round = hypot(oval.ax, oval.ay) / hypot(oval.bx, oval.by)
        val isLong = round > 1.3 || round < 1 / 1.3
        return if (isSharp(ring, polygon.size) && (polygon.size <= 6 || !isLong)) shaped(polygon) else oval
    }

    private fun isSharp(ring: List<Dot>, count: Int): Boolean {
        val turns = turnings(ring, true, 1)
        val picked = corners(ring, count)
        val window = 4
        val inside = picked.sumOf { at -> (-window..window).sumOf { turns[Math.floorMod(at + it, ring.size)] } }
        val chance = count * (2 * window + 1) / ring.size.toDouble()
        val share = inside / turns.sum()
        return (share - chance) / (1 - chance).coerceAtLeast(0.05) > if (count > 6) 0.72 else 0.5
    }

    internal fun corners(ring: List<Dot>, count: Int): List<Int> {
        val turns = turnings(ring, true, 5)
        val left = turns.indices.sortedByDescending { abs(turns[it]) }.toMutableList()
        val out = ArrayList<Int>()
        while (out.size < count && left.isNotEmpty()) {
            val at = left.removeAt(0)
            if (out.none { gapOf(it, at, ring.size) < 7 }) out += at
        }
        return out
    }

    private fun gapOf(a: Int, b: Int, n: Int) = abs(a - b).let { min(it, n - it) }

    internal fun boxed(form: Form, ring: List<Dot>, corners: DoubleArray = DoubleArray(0)): Guess {
        val left = ring.minOf { it.x }
        val right = ring.maxOf { it.x }
        val top = ring.minOf { it.y }
        val bottom = ring.maxOf { it.y }
        return Guess.Closed(form, (left + right) / 2, (top + bottom) / 2, (right - left) / 2, 0.0, 0.0, (bottom - top) / 2, corners)
    }

    internal fun fittedTo(corners: DoubleArray, ring: List<Dot>): Guess {
        val box = Bounds.of(corners)
        val left = ring.minOf { it.x }
        val right = ring.maxOf { it.x }
        val top = ring.minOf { it.y }
        val bottom = ring.maxOf { it.y }
        val even = (right - left) / box.width / ((bottom - top) / box.height)
        var wide = (right - left) / 2
        var tall = (bottom - top) / 2
        if (even in 1 / EVEN..EVEN) {
            val unit = ((right - left) / box.width + (bottom - top) / box.height) / 2
            wide = unit * box.width / 2
            tall = unit * box.height / 2
        }
        val unit = DoubleArray(corners.size) {
            if (it % 2 == 0) (corners[it] - box.centerX) / (box.width / 2) else (corners[it] - box.centerY) / (box.height / 2)
        }
        return Guess.Closed(Form.Polygon, (left + right) / 2, (top + bottom) / 2, wide, 0.0, 0.0, tall, unit)
    }
}
