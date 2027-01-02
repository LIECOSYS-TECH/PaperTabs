// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal fun ShapeGuess.polygonOf(ring: List<Dot>): List<Dot>? {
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
            val off =
                if (turned[from].to(turned[to]) < 1e-9) turned[i].to(turned[from]) else abs(offLine(turned[i], turned[from], turned[to]))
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
        meeting(sideOf(turned, before, ids[k], n), sideOf(turned, ids[k], after, n))?.takeIf { it.to(turned[ids[k]]) < 0.08 }
            ?: turned[ids[k]]
    }
    for (k in ids.indices) {
        val from = ids[k]
        val to = ids[(k + 1) % ids.size].let { if (it <= from) it + n else it }
        if ((from..to).any { abs(offLine(turned[it % n], corners[k], corners[(k + 1) % ids.size])) > 0.075 }) return null
    }
    return corners
}

internal class Edge(val p: Dot, val dx: Double, val dy: Double)

private fun ShapeGuess.sideOf(ring: List<Dot>, from: Int, to: Int, n: Int): Edge? {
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
    return Edge(Dot(x, y), cos(angle), sin(angle))
}

private fun ShapeGuess.meeting(a: Edge?, b: Edge?): Dot? {
    if (a == null || b == null) return null
    val cross = a.dx * b.dy - a.dy * b.dx
    if (abs(cross) < 0.2) return null
    val t = ((b.p.x - a.p.x) * b.dy - (b.p.y - a.p.y) * b.dx) / cross
    return Dot(a.p.x + a.dx * t, a.p.y + a.dy * t)
}

internal fun ShapeGuess.shaped(corners: List<Dot>): Guess {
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

private fun ShapeGuess.triangle(corners: List<Dot>): List<Dot> {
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
        return listOf(Dot(a.x, y), Dot(b.x, y), Dot(x, tip.y))
    }
    return corners
}

private fun ShapeGuess.fourSided(corners: List<Dot>): List<Dot> {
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
    fun leanOf(a: Dot, b: Dot) = atan2(b.y - a.y, b.x - a.x).let { it - Math.round(it / (PI / 2)) * PI / 2 }
    val isDiamond = sides.max() < 1.35 * sides.min() && abs(leanOf(corners[0], corners[2])) < LEVEL &&
        abs(leanOf(corners[1], corners[3])) < LEVEL
    if (isDiamond) {
        val isFlat = abs(corners[2].x - corners[0].x) > abs(corners[2].y - corners[0].y)
        var wide = (if (isFlat) across else down) / 2
        var tall = (if (isFlat) down else across) / 2
        if (max(wide, tall) / min(wide, tall) < EVEN) {
            wide = (wide + tall) / 2
            tall = wide
        }
        return listOf(Dot(x, y - tall), Dot(x + wide, y), Dot(x, y + tall), Dot(x - wide, y))
    }
    if (angles.any { abs(it - PI / 2) > 0.33 }) return corners
    var one = (sides[0] + sides[2]) / 2
    var other = (sides[1] + sides[3]) / 2
    if (max(one, other) / min(one, other) < EVEN) {
        one = (one + other) / 2
        other = one
    }
    val lean = (0..3).map { leanOf(corners[it], corners[(it + 1) % 4]) }.let { all ->
        atan2(all.sumOf { sin(4 * it) }, all.sumOf { cos(4 * it) }) / 4
    }
    val base = atan2(corners[1].y - corners[0].y, corners[1].x - corners[0].x)
    val square = Math.round((base - lean) / (PI / 2)) * PI / 2
    val angle = square + if (abs(lean) < LEVEL) 0.0 else lean
    val ux = cos(angle) * one / 2
    val uy = sin(angle) * one / 2
    val vx = -sin(angle) * other / 2
    val vy = cos(angle) * other / 2
    return listOf(
        Dot(x - ux - vx, y - uy - vy),
        Dot(x + ux - vx, y + uy - vy),
        Dot(x + ux + vx, y + uy + vy),
        Dot(x - ux + vx, y - uy + vy)
    )
}

private fun ShapeGuess.regular(corners: List<Dot>): List<Dot>? {
    val n = corners.size
    val x = corners.sumOf { it.x } / n
    val y = corners.sumOf { it.y } / n
    val middle = Dot(x, y)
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
    val unit = List(n) { Dot(cos(angle + step * it), sin(angle + step * it)) }
    var growX = wide / (unit.maxOf { it.x } - unit.minOf { it.x })
    var growY = tall / (unit.maxOf { it.y } - unit.minOf { it.y })
    if (max(growX, growY) / min(growX, growY) < EVEN) {
        growX = sqrt(growX * growY)
        growY = growX
    }
    return unit.map { Dot(x + it.x * growX, y + it.y * growY) }
}
