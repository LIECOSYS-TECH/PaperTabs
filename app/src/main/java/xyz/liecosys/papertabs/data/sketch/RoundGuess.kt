// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal fun ShapeGuess.isCloud(ring: List<Dot>): Boolean {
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

internal fun ShapeGuess.cylinderOf(ring: List<Dot>): Guess? {
    val left = ring.minOf { it.x }
    val right = ring.maxOf { it.x }
    val top = ring.minOf { it.y }
    val bottom = ring.maxOf { it.y }
    val tall = bottom - top
    val wide = right - left
    if (tall < 0.5 * wide) return null
    val middle = ring.filter { abs(it.x - (left + right) / 2) < 0.16 * wide }.sortedBy { it.y }
    if (middle.size < 3) return null
    val levels = ArrayList<MutableList<Dot>>()
    middle.forEach { p ->
        if (levels.isEmpty() || p.y - levels.last().last().y > 0.07 * tall) levels += mutableListOf(p) else levels.last() += p
    }
    if (levels.size != 3) return null
    val second = levels[1].sumOf { it.y } / levels[1].size
    if (second - top > 0.6 * tall || second - top < 0.06 * tall) return null
    fun hasSide(offOf: (Dot) -> Double) = listOf(0.4, 0.55, 0.7).all { part ->
        ring.any { p -> offOf(p) < 0.14 * wide && abs(p.y - top - part * tall) < 0.08 * tall }
    }
    if (!hasSide { it.x - left } || !hasSide { right - it.x }) return null
    return boxed(Form.Cylinder, ring)
}

internal fun ShapeGuess.bubbleOf(ring: List<Dot>): Guess? {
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
        val body = ArrayList<Dot>()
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

internal fun ShapeGuess.ovalOf(ring: List<Dot>): Guess.Closed? {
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
    fun along(p: Dot, angle: Double) = (p.x - x) * cos(angle) + (p.y - y) * sin(angle)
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
    return Guess.Closed(
        Form.Oval, centerX, centerY, cos(turn) * wide, sin(turn) * wide, -sin(turn) * tall, cos(turn) * tall, DoubleArray(0)
    )
}
