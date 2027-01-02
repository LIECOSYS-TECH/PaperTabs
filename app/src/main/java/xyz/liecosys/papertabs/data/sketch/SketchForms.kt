// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

const val CYLINDER_CAP = 0.2
private const val BUBBLE_GAP = 0.24
private const val CLOUD_BUMPS = 9
private const val CLOUD_INSIDE = 0.8

internal fun outlinesOf(form: Form, corners: DoubleArray): List<Curves> = when (form) {
    Form.Polygon -> listOf(Curves.straight(corners, true))
    Form.Oval -> listOf(Curves(Curves.arc(0.0, 0.0, 1.0, 1.0, 0.0, 2 * PI), null, true))
    Form.Bubble -> {
        val tipX = corners.getOrElse(0) { -0.6 }
        val tipY = corners.getOrElse(1) { 1.4 }
        val angle = atan2(tipY, tipX)
        val round = Curves.arc(0.0, 0.0, 1.0, 1.0, angle + BUBBLE_GAP, 2 * PI - 2 * BUBBLE_GAP)
        val tip = doubleArrayOf(tipX, tipY)
        listOf(Curves(Curves.chained(round, tip, round.copyOf(2)), null, true))
    }
    Form.Cloud -> {
        fun bump(i: Int): Pair<Double, Double> {
            val angle = 2 * PI * i / CLOUD_BUMPS - PI / 2
            return cos(angle) * CLOUD_INSIDE to sin(angle) * CLOUD_INSIDE
        }
        val parts = (0 until CLOUD_BUMPS).map { i ->
            val (x1, y1) = bump(i)
            val (x2, y2) = bump(i + 1)
            val radius = hypot(x2 - x1, y2 - y1) / 2 * 1.04
            val middleX = (x1 + x2) / 2
            val middleY = (y1 + y2) / 2
            val from = atan2(y1 - middleY, x1 - middleX)
            Curves.arc(middleX, middleY, radius, radius, from, PI)
        }
        val all = Curves.chained(*parts.toTypedArray(), parts[0].copyOf(2))
        val box = Bounds.of(all)
        listOf(
            Curves(
                DoubleArray(all.size) {
                    if (it % 2 == 0) (all[it] - box.centerX) / (box.width / 2) else (all[it] - box.centerY) / (box.height / 2)
                },
                null, true
            )
        )
    }
    Form.Cylinder -> {
        val top = -1.0 + CYLINDER_CAP
        val bottom = 1.0 - CYLINDER_CAP
        val upper = Curves.arc(0.0, top, 1.0, CYLINDER_CAP, PI, PI)
        val lower = Curves.arc(0.0, bottom, 1.0, CYLINDER_CAP, 0.0, PI)
        listOf(
            Curves(Curves.chained(upper, lower, upper.copyOf(2)), null, true),
            Curves(Curves.arc(0.0, top, 1.0, CYLINDER_CAP, PI, -PI), null, false)
        )
    }
}

private const val MOST_DASHES = 1_500
private const val STEPS = 12

internal fun dashed(traces: List<Trace>, dash: Dash, width: Double): List<Trace> {
    if (dash == Dash.Solid || width <= 0.0) return traces
    return traces.flatMap { dashed(it, dash, width) }
}

private fun dashed(trace: Trace, dash: Dash, width: Double): List<Trace> {
    val curves = trace.curves
    val count = curves.count
    val lengths = DoubleArray(count * STEPS + 1)
    var x = curves.points[0]
    var y = curves.points[1]
    for (i in 0 until count) for (step in 1..STEPS) {
        val end = curves.piece(i, 0.0, step / STEPS.toDouble())
        lengths[i * STEPS + step] = lengths[i * STEPS + step - 1] + hypot(end[6] - x, end[7] - y)
        x = end[6]
        y = end[7]
    }
    val whole = lengths.last()
    var on = width * if (dash == Dash.Dashed) 2.6 else 0.01
    var off = width * if (dash == Dash.Dashed) 2.6 else 2.2
    val repeats = whole / (on + off)
    val grow = max(1.0, repeats / MOST_DASHES) * if (curves.isClosed && repeats > 1) repeats / floor(repeats) else 1.0
    on *= grow
    off *= grow
    if (whole <= on) return listOf(trace)
    val out = ArrayList<Trace>()
    var slot = 0
    fun placeOf(length: Double): Double {
        while (slot < lengths.size - 2 && lengths[slot + 1] < length) slot++
        val span = lengths[slot + 1] - lengths[slot]
        return (slot + if (span > 0) ((length - lengths[slot]) / span).coerceIn(0.0, 1.0) else 0.0) / STEPS
    }
    var at = 0.0
    while (at < whole - 1e-9 * whole && out.size <= MOST_DASHES + 1) {
        val from = placeOf(at)
        val to = placeOf(minOf(at + on, whole))
        val parts = ArrayList<DoubleArray>()
        val weights = ArrayList<Float>()
        var i = minOf(from.toInt(), count - 1)
        fun weight(place: Double): Float {
            val known = curves.weights ?: return 1f
            val index = minOf(place.toInt(), count - 1)
            return known[index] + (known[index + 1] - known[index]) * (place - index).toFloat()
        }
        weights += weight(from)
        do {
            val start = (from - i).coerceIn(0.0, 1.0)
            val end = (to - i).coerceIn(start, 1.0)
            parts += curves.piece(i, start, end)
            weights += weight(minOf(to, i + 1.0))
            i++
        } while (i < count && i < to)
        var points = parts[0]
        for (part in parts.drop(1)) points += part.copyOfRange(2, 8)
        out += Trace(Curves(points, weights.toFloatArray().takeIf { curves.weights != null }, false), trace.width)
        at += on + off
    }
    return out
}
