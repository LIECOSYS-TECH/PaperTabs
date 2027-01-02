// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val MORPH_POINTS = 72
private const val OLD_IS_GONE = 0.55f
private const val NEW_BEGINS = 0.3f
private const val CLOSED_WITHIN = 0.6f

internal typealias IconLine = List<Offset>

internal class LinePair(private val from: IconLine, private val to: IconLine, turns: Boolean) {
    private val fromMiddle = middleOf(from)
    private val toMiddle = middleOf(to)
    private val turn = if (turns) turnBetween() else 0f

    private fun turnBetween(): Float {
        var across = 0f
        var along = 0f
        for (i in from.indices) {
            val a = from[i] - fromMiddle
            val b = to[i] - toMiddle
            across += a.x * b.y - a.y * b.x
            along += a.x * b.x + a.y * b.y
        }
        return atan2(across, along)
    }

    fun blend(part: Float, into: FloatArray) {
        val middleX = fromMiddle.x + (toMiddle.x - fromMiddle.x) * part
        val middleY = fromMiddle.y + (toMiddle.y - fromMiddle.y) * part
        val cosA = cos(turn * part)
        val sinA = sin(turn * part)
        val cosB = cos(-turn * (1f - part))
        val sinB = sin(-turn * (1f - part))
        for (i in from.indices) {
            val ax = from[i].x - fromMiddle.x
            val ay = from[i].y - fromMiddle.y
            val bx = to[i].x - toMiddle.x
            val by = to[i].y - toMiddle.y
            val oldX = ax * cosA - ay * sinA
            val oldY = ax * sinA + ay * cosA
            into[2 * i] = middleX + oldX + (bx * cosB - by * sinB - oldX) * part
            into[2 * i + 1] = middleY + oldY + (bx * sinB + by * cosB - oldY) * part
        }
    }
}

internal class IconMorph(from: List<IconLine>, to: List<IconLine>, byNumber: Boolean) {
    val pairs: List<LinePair>
    private val gone: List<IconLine>
    private val fresh: List<IconLine>
    private val room = FloatArray(MORPH_POINTS * 2)

    init {
        val matches = if (byNumber && from.size == to.size) from.indices.map { it to it } else matchLines(from, to)
        val olds = matches.map { it.first }.toSet()
        val news = matches.map { it.second }.toSet()
        pairs = matches.map { (old, new) -> pairOf(from[old], to[new]) }
        gone = from.filterIndexed { index, _ -> index !in olds }.map { evenly(it) }
        fresh = to.filterIndexed { index, _ -> index !in news }.map { evenly(it) }
    }

    fun each(part: Float, line: (FloatArray, Int, Int) -> Unit) {
        for (pair in pairs) {
            pair.blend(part, room)
            line(room, 0, MORPH_POINTS)
        }
        val left = 1f - part / OLD_IS_GONE
        if (left > 0f) {
            val cut = ((1f - left) / 2f * MORPH_POINTS).roundToInt()
            for (old in gone) if (MORPH_POINTS - 2 * cut >= 2) line(fill(old), cut, MORPH_POINTS - cut)
        }
        val drawn = (part - NEW_BEGINS) / (1f - NEW_BEGINS)
        if (drawn > 0f) {
            val end = (drawn * MORPH_POINTS).roundToInt()
            for (new in fresh) if (end >= 2) line(fill(new), 0, end)
        }
    }

    private fun fill(line: IconLine): FloatArray {
        line.forEachIndexed { i, point ->
            room[2 * i] = point.x
            room[2 * i + 1] = point.y
        }
        return room
    }

    fun shapeAt(part: Float): List<IconLine> = buildList {
        each(part) { points, start, end -> add(List(end - start) { Offset(points[2 * (start + it)], points[2 * (start + it) + 1]) }) }
    }
}

internal fun matchLines(from: List<IconLine>, to: List<IconLine>): List<Pair<Int, Int>> {
    val olds = from.map { middleOf(evenly(it)) to lengthOf(it) }
    val news = to.map { middleOf(evenly(it)) to lengthOf(it) }
    val ways = from.indices.flatMap { old ->
        to.indices.map { new ->
            Triple(old, new, (olds[old].first - news[new].first).getDistance() + abs(olds[old].second - news[new].second))
        }
    }.sortedBy { it.third }
    val usedOld = HashSet<Int>()
    val usedNew = HashSet<Int>()
    return ways.filter { (old, new, _) ->
        if (old in usedOld || new in usedNew) false else usedOld.add(old) && usedNew.add(new)
    }.map { it.first to it.second }
}

private fun pairOf(old: IconLine, new: IconLine): LinePair {
    val from = evenly(old)
    val to = evenly(new)
    val closed = isClosed(old) || isClosed(new)
    return when {
        isClosed(new) -> LinePair(from, bestStart(from, to), turns = false)
        isClosed(old) -> LinePair(bestStart(to, from), to, turns = false)
        else -> LinePair(from, listOf(to, to.asReversed()).minBy { apart(from, it) }, turns = !closed)
    }
}

private fun bestStart(still: IconLine, round: IconLine): IconLine {
    val ring = round.dropLast(1)
    val step = 2
    return listOf(ring, ring.asReversed()).flatMap { way ->
        (way.indices step step).map { start -> List(MORPH_POINTS) { way[(start + it) % way.size] } }
    }.minBy { apart(still, it) }
}

private fun apart(a: IconLine, b: IconLine): Float {
    var sum = 0f
    for (i in a.indices) sum += (a[i] - b[i]).getDistanceSquared()
    return sum
}

internal fun isClosed(line: IconLine): Boolean =
    line.size > 3 && (line.first() - line.last()).getDistance() < CLOSED_WITHIN && lengthOf(line) > 4 * CLOSED_WITHIN

private fun middleOf(line: IconLine): Offset =
    if (line.isEmpty()) Offset.Zero else Offset(
        line.sumOf { it.x.toDouble() }.toFloat() / line.size,
        line.sumOf { it.y.toDouble() }.toFloat() / line.size
    )

private fun lengthOf(line: IconLine): Float {
    var sum = 0f
    for (i in 1 until line.size) sum += (line[i] - line[i - 1]).getDistance()
    return sum
}

internal fun evenly(points: IconLine): IconLine {
    if (points.isEmpty()) return List(MORPH_POINTS) { Offset.Zero }
    val way = FloatArray(points.size)
    for (i in 1 until points.size) way[i] = way[i - 1] + hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
    val total = way.last()
    if (total < 1e-4f) return List(MORPH_POINTS) { points[0] }
    var at = 0
    return List(MORPH_POINTS) { step ->
        val target = step.toFloat() / (MORPH_POINTS - 1) * total
        while (at < points.size - 2 && way[at + 1] < target) at++
        val share = ((target - way[at]) / (way[at + 1] - way[at]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
        points[at] + (points[at + 1] - points[at]) * share
    }
}
