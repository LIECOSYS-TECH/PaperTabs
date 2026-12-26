// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

sealed interface Guess {
    class Line(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val bend: Double, val hasStart: Boolean, val hasEnd: Boolean) : Guess
    class Closed(val form: Form, val x: Double, val y: Double, val ax: Double, val ay: Double, val bx: Double, val by: Double, val corners: DoubleArray) : Guess
    class Head(val x: Double, val y: Double) : Guess
}

object ShapeGuess {
    private const val COUNT = 128
    private const val CLOSE_ENOUGH = 0.22
    private const val STRAIGHT = 0.055
    private const val LEVEL = 0.2
    private const val EVEN = 1.16
    private const val TIP_NEAR = 0.05

    private class P(val x: Double, val y: Double)

    private fun P.to(o: P) = hypot(o.x - x, o.y - y)

    fun of(points: DoubleArray): Guess? {
        if (points.size < 8) return null
        val box = Bounds.of(points)
        val size = hypot(box.width, box.height)
        if (size <= 0.0) return null
        val raw = List(points.size / 2) { P((points[it * 2] - box.centerX) / size, (points[it * 2 + 1] - box.centerY) / size) }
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

    private fun lengthOf(path: List<P>) = path.zipWithNext { a, b -> a.to(b) }.sum()

    private fun evenly(path: List<P>, count: Int): List<P> {
        val step = lengthOf(path) / (count - 1)
        if (step <= 0.0) return path
        val out = ArrayList<P>(count)
        out += path[0]
        var left = step
        for (i in 1 until path.size) {
            var from = path[i - 1]
            var gap = from.to(path[i])
            while (gap >= left && out.size < count) {
                val share = left / gap
                from = P(from.x + (path[i].x - from.x) * share, from.y + (path[i].y - from.y) * share)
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

    private fun smoothed(path: List<P>) = List(path.size) { i ->
        if (i == 0 || i == path.size - 1) path[i] else P((path[i - 1].x + 2 * path[i].x + path[i + 1].x) / 4, (path[i - 1].y + 2 * path[i].y + path[i + 1].y) / 4)
    }

    private fun turnings(path: List<P>, isClosed: Boolean, reach: Int): DoubleArray {
        val n = path.size
        return DoubleArray(n) { i ->
            if (!isClosed && (i < reach || i >= n - reach)) return@DoubleArray 0.0
            val a = path[Math.floorMod(i - reach, n)]
            val b = path[i]
            val c = path[(i + reach) % n]
            angleBetween(b.x - a.x, b.y - a.y, c.x - b.x, c.y - b.y)
        }
    }

    private fun angleBetween(ax: Double, ay: Double, bx: Double, by: Double) = atan2(ax * by - ay * bx, ax * bx + ay * by)

    private fun offLine(p: P, a: P, b: P): Double {
        val chord = a.to(b)
        return if (chord == 0.0) p.to(a) else ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)) / chord
    }

    private fun guess(path: List<P>): Guess? {
        val length = lengthOf(path)
        val gap = path.first().to(path.last())
        cylinderOf(path)?.let { return it }
        if (gap > 0.09 * length) lineOf(path, length, gap)?.let { return it }
        val closed = closedPart(path, length)
        if (closed != null) shapeOf(closed)?.let { return it }
        return null
    }

    private fun lineOf(path: List<P>, length: Double, gap: Double): Guess? {
        if (gap > 0.93 * length && path.all { abs(offLine(it, path.first(), path.last())) < STRAIGHT * gap }) {
            return level(path.first(), path.last(), 0.0, false, false)
        }
        var from = 0
        var to = path.size - 1
        var far = 0.0
        for (i in path.indices) for (j in i + 1 until path.size) {
            val d = path[i].to(path[j])
            if (d > far) {
                far = d
                from = i
                to = j
            }
        }
        val a = path[from]
        val b = path[to]
        to = (from + 1..to).first { path[it].to(b) < TIP_NEAR * far }
        from = (0 until to).last { path[it].to(a) < TIP_NEAR * far }
        shaftOf(path, from, to)?.let { return it }
        val (start, end) = sharpTips(path, length)
        if (start != from || end != to) shaftOf(path, start, end)?.let { return it }
        return headOf(path, length)
    }

    private fun sharpTips(path: List<P>, length: Double): Pair<Int, Int> {
        val n = path.size
        val turns = turnings(path, false, 4)
        val sharp = turns.indices.filter { i -> abs(turns[i]) > 1.5 && (-4..4).all { d -> abs(turns.getOrElse(i + d) { 0.0 }) <= abs(turns[i]) } }
        val end = sharp.firstOrNull { i -> i > n / 3 && (i until n).all { path[it].to(path[i]) < 0.3 * length } } ?: (n - 1)
        val start = sharp.lastOrNull { i -> i < n * 2 / 3 && i < end && (0..i).all { path[it].to(path[i]) < 0.3 * length } } ?: 0
        return start to end
    }

    private fun shaftOf(path: List<P>, from: Int, to: Int): Guess? {
        if (to - from < 8) return null
        val a = path[from]
        val b = path[to]
        val chord = a.to(b)
        val shaft = path.subList(from, to + 1)
        val shaftLength = lengthOf(shaft)
        val head = path.subList(to, path.size)
        val tail = path.subList(0, from + 1).asReversed()
        val starts = isHead(tail, a, shaft, shaftLength)
        val ends = isHead(head, b, shaft.asReversed(), shaftLength)
        if ((lengthOf(tail) > 0.09 * shaftLength && !starts) || (lengthOf(head) > 0.09 * shaftLength && !ends)) return null
        if (chord <= 0.0 || shaftLength > 1.8 * chord) return null
        val bend = bendOf(shaft, a, b, chord) ?: return null
        if (!starts && !ends && abs(bend) > 0.02 && isBent(path)) return null
        return level(a, b, if (abs(bend) < STRAIGHT) 0.0 else bend, starts, ends)
    }

    private fun isBent(path: List<P>) = turnings(path, false, 6).any { abs(it) > 0.9 }

    private fun bendOf(shaft: List<P>, a: P, b: P, chord: Double): Double? {
        var top = 0.0
        var bottom = 0.0
        val offs = shaft.map { p ->
            val along = (((p.x - a.x) * (b.x - a.x) + (p.y - a.y) * (b.y - a.y)) / (chord * chord)).coerceIn(0.0, 1.0)
            val shape = 4 * along * (1 - along)
            val off = offLine(p, a, b) / chord
            top += shape * off
            bottom += shape * shape
            shape to off
        }
        val bend = if (bottom == 0.0) 0.0 else top / bottom
        val worst = offs.maxOf { (shape, off) -> abs(off - bend * shape) }
        return bend.takeIf { worst < 0.055 + abs(bend) * 0.22 && abs(bend) < 0.62 }
    }

    private fun isHead(part: List<P>, tip: P, shaft: List<P>, shaftLength: Double): Boolean {
        val length = lengthOf(part)
        if (length < 0.1 * shaftLength || length > 1.9 * shaftLength) return false
        val reach = part.maxOf { it.to(tip) }
        if (reach > 0.55 * shaftLength || reach < 0.05 * shaftLength) return false
        val behind = shaft.minBy { abs(it.to(tip) - reach) }
        val sides = part.map { offLine(it, tip, behind) }
        val wide = sides.max() - sides.min()
        if (wide < 0.35 * reach) return false
        val backward = part.count { (it.x - tip.x) * (behind.x - tip.x) + (it.y - tip.y) * (behind.y - tip.y) >= -0.02 * reach * reach }
        return backward > 0.7 * part.size
    }

    private fun headOf(path: List<P>, length: Double): Guess? {
        val turns = turnings(path, false, 8)
        val at = turns.indices.maxBy { abs(turns[it]) }
        if (abs(turns[at]) < 1.1) return null
        val tip = path[at]
        val first = path.first().to(tip)
        val second = tip.to(path.last())
        if (first < 0.25 * length || second < 0.25 * length || first + second < 0.93 * length) return null
        val open = path.first().to(path.last())
        if (open < 0.25 * (first + second)) return null
        return Guess.Head(tip.x, tip.y)
    }

    private fun level(a: P, b: P, bend: Double, hasStart: Boolean, hasEnd: Boolean): Guess {
        val angle = atan2(b.y - a.y, b.x - a.x)
        val step = PI / 2
        val near = Math.round(angle / step) * step
        if (bend != 0.0 || abs(angle - near) > 0.07) return Guess.Line(a.x, a.y, b.x, b.y, bend, hasStart, hasEnd)
        val x = (a.x + b.x) / 2
        val y = (a.y + b.y) / 2
        val half = a.to(b) / 2
        return Guess.Line(x - cos(near) * half, y - sin(near) * half, x + cos(near) * half, y + sin(near) * half, 0.0, hasStart, hasEnd)
    }

    private fun closedPart(path: List<P>, length: Double): List<P>? {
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

    private fun areaOf(ring: List<P>): Double {
        var sum = 0.0
        for (i in ring.indices) {
            val b = ring[(i + 1) % ring.size]
            sum += ring[i].x * b.y - b.x * ring[i].y
        }
        return sum / 2
    }

    private class Corner(val at: Int, val turn: Double)

    private fun cornersOf(ring: List<P>): List<Corner> {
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

    private fun shapeOf(ring: List<P>): Guess? {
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

    private fun isSharp(ring: List<P>, count: Int): Boolean {
        val turns = turnings(ring, true, 1)
        val picked = corners(ring, count)
        val window = 4
        val inside = picked.sumOf { at -> (-window..window).sumOf { turns[Math.floorMod(at + it, ring.size)] } }
        val chance = count * (2 * window + 1) / ring.size.toDouble()
        val share = inside / turns.sum()
        return (share - chance) / (1 - chance).coerceAtLeast(0.05) > if (count > 6) 0.72 else 0.5
    }

    private fun corners(ring: List<P>, count: Int): List<Int> {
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

    private fun boxed(form: Form, ring: List<P>, corners: DoubleArray = DoubleArray(0)): Guess {
        val left = ring.minOf { it.x }
        val right = ring.maxOf { it.x }
        val top = ring.minOf { it.y }
        val bottom = ring.maxOf { it.y }
        return Guess.Closed(form, (left + right) / 2, (top + bottom) / 2, (right - left) / 2, 0.0, 0.0, (bottom - top) / 2, corners)
    }

    private fun isCloud(ring: List<P>): Boolean {
        val n = ring.size
        val notches = cornersOf(ring).filter { it.turn < -0.4 }.map { it.at }
        if (notches.size < 4) return false
        val bulging = notches.indices.count { k ->
            val from = notches[k]
            val to = notches[(k + 1) % notches.size].let { if (it <= from) it + n else it }
            val a = ring[from]
            val b = ring[to % n]
            val offs = (from..to).map { -offLine(ring[it % n], a, b) / a.to(b) }
            offs.max() > 0.2 && offs.average() > 0.52 * offs.max()
        }
        return bulging >= notches.size - 1
    }

    private fun crossedStarOf(ring: List<P>): Guess? {
        val sharp = cornersOf(ring).filter { abs(it.turn) > 1.5 }
        if (sharp.size != 5) return null
        val tips = sharp.map { ring[it.at] }
        val middle = P(tips.sumOf { it.x } / 5, tips.sumOf { it.y } / 5)
        if (tips.maxOf { it.to(middle) } > 2.2 * tips.minOf { it.to(middle) }) return null
        val steps = tips.indices.map { k ->
            val a = tips[k]
            val b = tips[(k + 1) % 5]
            angleBetween(a.x - middle.x, a.y - middle.y, b.x - middle.x, b.y - middle.y)
        }
        if (steps.any { abs(it) < 1.8 }) return null
        return star(ring, 5, middle, tips)
    }

    private fun cylinderOf(ring: List<P>): Guess? {
        val left = ring.minOf { it.x }
        val right = ring.maxOf { it.x }
        val top = ring.minOf { it.y }
        val bottom = ring.maxOf { it.y }
        val tall = bottom - top
        val wide = right - left
        if (tall < 0.5 * wide) return null
        val middle = ring.filter { abs(it.x - (left + right) / 2) < 0.16 * wide }.sortedBy { it.y }
        if (middle.size < 3) return null
        val levels = ArrayList<MutableList<P>>()
        middle.forEach { p -> if (levels.isEmpty() || p.y - levels.last().last().y > 0.07 * tall) levels += mutableListOf(p) else levels.last() += p }
        if (levels.size != 3) return null
        val second = levels[1].sumOf { it.y } / levels[1].size
        if (second - top > 0.6 * tall || second - top < 0.06 * tall) return null
        fun hasSide(offOf: (P) -> Double) = listOf(0.4, 0.55, 0.7).all { part ->
            ring.any { p -> offOf(p) < 0.14 * wide && abs(p.y - top - part * tall) < 0.08 * tall }
        }
        if (!hasSide { it.x - left } || !hasSide { right - it.x }) return null
        return boxed(Form.Cylinder, ring)
    }

    private fun starOf(ring: List<P>): Guess? {
        val middle = P(ring.sumOf { it.x } / ring.size, ring.sumOf { it.y } / ring.size)
        val far = ring.map { it.to(middle) }
        val n = ring.size
        fun round(i: Int) = (-2..2).sumOf { far[Math.floorMod(i + it, n)] } / 5
        val soft = List(n, ::round)
        val mean = soft.average()
        fun peaks(sign: Int): List<Int> {
            val out = ArrayList<Int>()
            for (i in 0 until n) {
                val here = soft[i] * sign
                if (here <= mean * sign) continue
                if ((-5..5).all { d -> soft[Math.floorMod(i + d, n)] * sign < here || (soft[Math.floorMod(i + d, n)] * sign == here && d >= 0) }) out += i
            }
            return out
        }
        val tips = peaks(1)
        val dips = peaks(-1)
        if (tips.size !in 4..9 || dips.size != tips.size) return null
        val inner = dips.map { far[it] }.average()
        val outer = tips.map { far[it] }.average()
        if (inner > 0.76 * outer) return null
        if (tips.any { far[it] < 0.7 * outer } || dips.any { far[it] > 1.45 * inner }) return null
        val turns = turnings(ring, true, 5)
        fun turnNear(at: Int, sign: Int) = (-4..4).maxOf { turns[Math.floorMod(at + it, n)] * sign }
        val pointed = tips.count { turnNear(it, 1) > 0.9 }
        val notched = dips.count { turnNear(it, -1) > 0.3 }
        if (pointed < tips.size - 1 || notched < dips.size - 1) return null
        val all = (tips + dips).sorted()
        val isStraight = all.indices.all { k ->
            val from = all[k]
            val to = all[(k + 1) % all.size].let { if (it <= from) it + n else it }
            val a = ring[from]
            val b = ring[to % n]
            (from..to).all { abs(offLine(ring[it % n], a, b)) < 0.17 * a.to(b) }
        }
        if (!isStraight) return null
        return star(ring, tips.size, middle, tips.map { ring[it] })
    }

    private fun star(ring: List<P>, count: Int, middle: P, tips: List<P>): Guess {
        val up = tips.minBy { it.y }
        val lean = atan2(up.x - middle.x, middle.y - up.y)
        val turn = if (abs(lean) < LEVEL) 0.0 else lean
        val share = if (count == 4) 0.42 else if (count == 5) 0.42 else 0.55
        val corners = DoubleArray(count * 4)
        for (i in 0 until count * 2) {
            val angle = -PI / 2 + turn + PI * i / count
            val far = if (i % 2 == 0) 1.0 else share
            corners[i * 2] = cos(angle) * far
            corners[i * 2 + 1] = sin(angle) * far
        }
        return fittedTo(corners, ring)
    }

    private fun fittedTo(corners: DoubleArray, ring: List<P>): Guess {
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

    private fun bubbleOf(ring: List<P>): Guess? {
        val n = ring.size
        val turns = turnings(ring, true, 4)
        val tips = turns.indices.filter { turns[it] > 1.35 }.sortedByDescending { turns[it] }
        for (tip in tips.take(6)) {
            var before = -1
            var after = -1
            for (d in 3..n / 5) {
                val b = Math.floorMod(tip - d, n)
                val a = (tip + d) % n
                if (turns[b] < -0.35 && (before == -1 || turns[b] < turns[before])) before = b
                if (turns[a] < -0.35 && (after == -1 || turns[a] < turns[after])) after = a
            }
            if (before == -1 || after == -1) continue
            val body = ArrayList<P>()
            var i = after
            while (i != before) {
                body += ring[i]
                i = (i + 1) % n
            }
            if (body.size < n / 2) continue
            val left = body.minOf { it.x }
            val right = body.maxOf { it.x }
            val top = body.minOf { it.y }
            val bottom = body.maxOf { it.y }
            val x = (left + right) / 2
            val y = (top + bottom) / 2
            val wide = (right - left) / 2
            val tall = (bottom - top) / 2
            if (wide <= 0.0 || tall <= 0.0) continue
            val u = (ring[tip].x - x) / wide
            val v = (ring[tip].y - y) / tall
            val mouth = ring[before].to(ring[after])
            if (hypot(u, v) < 1.12 || mouth > 0.8 * max(wide, tall) * 2 * 0.6) continue
            if (body.any { hypot((it.x - x) / wide, (it.y - y) / tall) !in 0.68..1.46 }) continue
            return Guess.Closed(Form.Bubble, x, y, wide, 0.0, 0.0, tall, doubleArrayOf(u, v))
        }
        return null
    }

    private fun ovalOf(ring: List<P>): Guess.Closed? {
        val x = ring.sumOf { it.x } / ring.size
        val y = ring.sumOf { it.y } / ring.size
        var xx = 0.0
        var xy = 0.0
        var yy = 0.0
        ring.forEach {
            xx += (it.x - x) * (it.x - x)
            xy += (it.x - x) * (it.y - y)
            yy += (it.y - y) * (it.y - y)
        }
        val turn = 0.5 * atan2(2 * xy, xx - yy)
        fun along(p: P, angle: Double) = (p.x - x) * cos(angle) + (p.y - y) * sin(angle)
        val us = ring.map { along(it, turn) }
        val vs = ring.map { along(it, turn + PI / 2) }
        var wide = (us.max() - us.min()) / 2
        var tall = (vs.max() - vs.min()) / 2
        if (tall < 0.05 * wide) return null
        val midU = (us.max() + us.min()) / 2
        val midV = (vs.max() + vs.min()) / 2
        val off = ring.indices.map { abs(hypot((us[it] - midU) / wide, (vs[it] - midV) / tall) - 1) }
        if (off.average() > 0.1 || off.max() > 0.32) return null
        val centerX = x + midU * cos(turn) - midV * sin(turn)
        val centerY = y + midU * sin(turn) + midV * cos(turn)
        val lean = abs(turn).let { min(it, abs(PI / 2 - it)) }
        if (max(wide, tall) / min(wide, tall) < EVEN) {
            val radius = (wide + tall) / 2
            return Guess.Closed(Form.Oval, centerX, centerY, radius, 0.0, 0.0, radius, DoubleArray(0))
        }
        if (lean < LEVEL) {
            if (abs(turn) > PI / 4) wide = tall.also { tall = wide }
            return Guess.Closed(Form.Oval, centerX, centerY, wide, 0.0, 0.0, tall, DoubleArray(0))
        }
        return Guess.Closed(Form.Oval, centerX, centerY, cos(turn) * wide, sin(turn) * wide, -sin(turn) * tall, cos(turn) * tall, DoubleArray(0))
    }

    private fun polygonOf(ring: List<P>): List<P>? {
        val n = ring.size
        val turns = turnings(ring, true, 5)
        val start = turns.indices.maxBy { abs(turns[it]) }
        val turned = List(n) { ring[(start + it) % n] } + ring[start]
        val kept = sortedSetOf(0, n)
        fun split(from: Int, to: Int) {
            if (to - from < 4) return
            var at = -1
            var most = 0.0
            for (i in from + 1 until to) {
                val off = if (turned[from].to(turned[to]) < 1e-9) turned[i].to(turned[from]) else abs(offLine(turned[i], turned[from], turned[to]))
                if (off > most) {
                    most = off
                    at = i
                }
            }
            if (most < 0.045) return
            kept += at
            split(from, at)
            split(at, to)
        }
        split(0, n)
        var ids = kept.toList().dropLast(1)
        while (ids.size > 3) {
            val drop = ids.indices.firstOrNull { k ->
                val a = turned[ids[Math.floorMod(k - 1, ids.size)]]
                val b = turned[ids[k]]
                val c = turned[ids[(k + 1) % ids.size]]
                abs(angleBetween(b.x - a.x, b.y - a.y, c.x - b.x, c.y - b.y)) < 0.3 || a.to(b) < 0.07
            } ?: break
            ids = ids.filterIndexed { k, _ -> k != drop }
        }
        if (ids.size !in 3..12) return null
        val corners = ids.indices.map { k ->
            val before = ids[Math.floorMod(k - 1, ids.size)].let { if (it >= ids[k]) it - n else it }
            val after = ids[(k + 1) % ids.size].let { if (it <= ids[k]) it + n else it }
            meeting(sideOf(turned, before, ids[k], n), sideOf(turned, ids[k], after, n))?.takeIf { it.to(turned[ids[k]]) < 0.08 } ?: turned[ids[k]]
        }
        for (k in ids.indices) {
            val from = ids[k]
            val to = ids[(k + 1) % ids.size].let { if (it <= from) it + n else it }
            if ((from..to).any { abs(offLine(turned[it % n], corners[k], corners[(k + 1) % ids.size])) > 0.075 }) return null
        }
        return corners
    }

    private class Side(val p: P, val dx: Double, val dy: Double)

    private fun sideOf(ring: List<P>, from: Int, to: Int, n: Int): Side? {
        val trim = (to - from) / 6 + 1
        val part = (from + trim..to - trim).map { ring[Math.floorMod(it, n)] }
        if (part.size < 3) return null
        val x = part.sumOf { it.x } / part.size
        val y = part.sumOf { it.y } / part.size
        var xx = 0.0
        var xy = 0.0
        var yy = 0.0
        part.forEach {
            xx += (it.x - x) * (it.x - x)
            xy += (it.x - x) * (it.y - y)
            yy += (it.y - y) * (it.y - y)
        }
        val angle = 0.5 * atan2(2 * xy, xx - yy)
        return Side(P(x, y), cos(angle), sin(angle))
    }

    private fun meeting(a: Side?, b: Side?): P? {
        if (a == null || b == null) return null
        val cross = a.dx * b.dy - a.dy * b.dx
        if (abs(cross) < 0.2) return null
        val t = ((b.p.x - a.p.x) * b.dy - (b.p.y - a.p.y) * b.dx) / cross
        return P(a.p.x + a.dx * t, a.p.y + a.dy * t)
    }

    private fun shaped(corners: List<P>): Guess {
        val neat = when (corners.size) {
            3 -> triangle(corners)
            4 -> fourSided(corners)
            else -> regular(corners) ?: corners
        }
        val left = neat.minOf { it.x }
        val right = neat.maxOf { it.x }
        val top = neat.minOf { it.y }
        val bottom = neat.maxOf { it.y }
        val x = (left + right) / 2
        val y = (top + bottom) / 2
        val wide = (right - left) / 2
        val tall = (bottom - top) / 2
        val unit = DoubleArray(neat.size * 2) { if (it % 2 == 0) (neat[it / 2].x - x) / wide else (neat[it / 2].y - y) / tall }
        return Guess.Closed(Form.Polygon, x, y, wide, 0.0, 0.0, tall, unit)
    }

    private fun triangle(corners: List<P>): List<P> {
        for (k in 0..2) {
            val a = corners[k]
            val b = corners[(k + 1) % 3]
            val tip = corners[(k + 2) % 3]
            val angle = atan2(b.y - a.y, b.x - a.x)
            val lean = angle - Math.round(angle / PI) * PI
            if (abs(lean) > LEVEL) continue
            val y = (a.y + b.y) / 2
            val middle = (a.x + b.x) / 2
            val wide = abs(b.x - a.x)
            val x = when {
                abs(tip.x - middle) < 0.13 * wide -> middle
                abs(tip.x - a.x) < 0.09 * wide -> a.x
                abs(tip.x - b.x) < 0.09 * wide -> b.x
                else -> tip.x
            }
            return listOf(P(a.x, y), P(b.x, y), P(x, tip.y))
        }
        return corners
    }

    private fun fourSided(corners: List<P>): List<P> {
        val x = corners.sumOf { it.x } / 4
        val y = corners.sumOf { it.y } / 4
        val sides = List(4) { corners[it].to(corners[(it + 1) % 4]) }
        val angles = List(4) { k ->
            val a = corners[(k + 3) % 4]
            val b = corners[k]
            val c = corners[(k + 1) % 4]
            abs(angleBetween(b.x - a.x, b.y - a.y, c.x - b.x, c.y - b.y))
        }
        val across = corners[0].to(corners[2])
        val down = corners[1].to(corners[3])
        fun leanOf(a: P, b: P) = atan2(b.y - a.y, b.x - a.x).let { it - Math.round(it / (PI / 2)) * PI / 2 }
        val isDiamond = sides.max() < 1.35 * sides.min() && abs(leanOf(corners[0], corners[2])) < LEVEL && abs(leanOf(corners[1], corners[3])) < LEVEL
        if (isDiamond) {
            val isFlat = abs(corners[2].x - corners[0].x) > abs(corners[2].y - corners[0].y)
            var wide = (if (isFlat) across else down) / 2
            var tall = (if (isFlat) down else across) / 2
            if (max(wide, tall) / min(wide, tall) < EVEN) {
                wide = (wide + tall) / 2
                tall = wide
            }
            return listOf(P(x, y - tall), P(x + wide, y), P(x, y + tall), P(x - wide, y))
        }
        if (angles.any { abs(it - PI / 2) > 0.33 }) return corners
        var one = (sides[0] + sides[2]) / 2
        var other = (sides[1] + sides[3]) / 2
        if (max(one, other) / min(one, other) < EVEN) {
            one = (one + other) / 2
            other = one
        }
        val lean = (0..3).map { leanOf(corners[it], corners[(it + 1) % 4]) }.let { all -> atan2(all.sumOf { sin(4 * it) }, all.sumOf { cos(4 * it) }) / 4 }
        val base = atan2(corners[1].y - corners[0].y, corners[1].x - corners[0].x)
        val square = Math.round((base - lean) / (PI / 2)) * PI / 2
        val angle = square + if (abs(lean) < LEVEL) 0.0 else lean
        val ux = cos(angle) * one / 2
        val uy = sin(angle) * one / 2
        val vx = -sin(angle) * other / 2
        val vy = cos(angle) * other / 2
        return listOf(P(x - ux - vx, y - uy - vy), P(x + ux - vx, y + uy - vy), P(x + ux + vx, y + uy + vy), P(x - ux + vx, y - uy + vy))
    }

    private fun regular(corners: List<P>): List<P>? {
        val n = corners.size
        val x = corners.sumOf { it.x } / n
        val y = corners.sumOf { it.y } / n
        val middle = P(x, y)
        val far = corners.map { it.to(middle) }
        if (far.max() > 1.45 * far.min()) return null
        val sides = List(n) { corners[it].to(corners[(it + 1) % n]) }
        if (sides.max() > 1.75 * sides.min()) return null
        var sine = 0.0
        var cosine = 0.0
        corners.forEach { p ->
            val angle = atan2(p.y - y, p.x - x) * n
            sine += sin(angle)
            cosine += cos(angle)
        }
        val turn = atan2(sine, cosine) / n
        val step = 2 * PI / n
        fun off(target: Double) = (turn - target).let { it - Math.round(it / step) * step }
        val flat = PI / 2 + step / 2
        val pointed = -PI / 2
        val angle = when {
            abs(off(flat)) < LEVEL -> flat
            abs(off(pointed)) < LEVEL -> pointed
            else -> turn
        }
        val wide = corners.maxOf { it.x } - corners.minOf { it.x }
        val tall = corners.maxOf { it.y } - corners.minOf { it.y }
        val unit = List(n) { P(cos(angle + step * it), sin(angle + step * it)) }
        var growX = wide / (unit.maxOf { it.x } - unit.minOf { it.x })
        var growY = tall / (unit.maxOf { it.y } - unit.minOf { it.y })
        if (max(growX, growY) / min(growX, growY) < EVEN) {
            growX = sqrt(growX * growY)
            growY = growX
        }
        return unit.map { P(x + it.x * growX, y + it.y * growY) }
    }
}
