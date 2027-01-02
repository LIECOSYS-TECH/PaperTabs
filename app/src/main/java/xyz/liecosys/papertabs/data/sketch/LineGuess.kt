// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal fun ShapeGuess.lineOf(path: List<Dot>, length: Double, gap: Double): Guess? {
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

private fun ShapeGuess.sharpTips(path: List<Dot>, length: Double): Pair<Int, Int> {
    val n = path.size
    val turns = turnings(path, false, 4)
    val sharp = turns.indices.filter { i ->
        abs(turns[i]) > 1.5 && (-4..4).all { d -> abs(turns.getOrElse(i + d) { 0.0 }) <= abs(turns[i]) }
    }
    val end = sharp.firstOrNull { i -> i > n / 3 && (i until n).all { path[it].to(path[i]) < 0.3 * length } } ?: (n - 1)
    val start = sharp.lastOrNull { i -> i < n * 2 / 3 && i < end && (0..i).all { path[it].to(path[i]) < 0.3 * length } } ?: 0
    return start to end
}

private fun ShapeGuess.shaftOf(path: List<Dot>, from: Int, to: Int): Guess? {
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

private fun ShapeGuess.isBent(path: List<Dot>) = turnings(path, false, 6).any { abs(it) > 0.9 }

private fun ShapeGuess.bendOf(shaft: List<Dot>, a: Dot, b: Dot, chord: Double): Double? {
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

private fun ShapeGuess.isHead(part: List<Dot>, tip: Dot, shaft: List<Dot>, shaftLength: Double): Boolean {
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

private fun ShapeGuess.headOf(path: List<Dot>, length: Double): Guess? {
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

private fun ShapeGuess.level(a: Dot, b: Dot, bend: Double, hasStart: Boolean, hasEnd: Boolean): Guess {
    val angle = atan2(b.y - a.y, b.x - a.x)
    val step = PI / 2
    val near = Math.round(angle / step) * step
    if (bend != 0.0 || abs(angle - near) > 0.07) return Guess.Line(a.x, a.y, b.x, b.y, bend, hasStart, hasEnd)
    val x = (a.x + b.x) / 2
    val y = (a.y + b.y) / 2
    val half = a.to(b) / 2
    return Guess.Line(x - cos(near) * half, y - sin(near) * half, x + cos(near) * half, y + sin(near) * half, 0.0, hasStart, hasEnd)
}
