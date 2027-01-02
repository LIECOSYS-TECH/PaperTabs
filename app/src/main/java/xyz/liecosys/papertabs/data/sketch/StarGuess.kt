// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal fun ShapeGuess.crossedStarOf(ring: List<Dot>): Guess? {
    val sharp = cornersOf(ring).filter { abs(it.turn) > 1.5 }
    if (sharp.size != 5) return null
    val tips = sharp.map { ring[it.at] }
    val middle = Dot(tips.sumOf { it.x } / 5, tips.sumOf { it.y } / 5)
    if (tips.maxOf { it.to(middle) } > 2.2 * tips.minOf { it.to(middle) }) return null
    val steps = tips.indices.map { k ->
        val a = tips[k]
        val b = tips[(k + 1) % 5]
        angleBetween(a.x - middle.x, a.y - middle.y, b.x - middle.x, b.y - middle.y)
    }
    if (steps.any { abs(it) < 1.8 }) return null
    return star(ring, 5, middle, tips)
}

internal fun ShapeGuess.starOf(ring: List<Dot>): Guess? {
    val middle = Dot(ring.sumOf { it.x } / ring.size, ring.sumOf { it.y } / ring.size)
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

private fun ShapeGuess.star(ring: List<Dot>, count: Int, middle: Dot, tips: List<Dot>): Guess {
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
