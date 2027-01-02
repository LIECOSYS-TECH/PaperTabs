// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal object SketchCut {
    private const val BITE = 0.3
    private const val MOST_STEPS = 2_000
    private const val SEARCHES = 12
    private const val SHORTEST = 0.25
    private const val ACROSS = 4

    fun pieces(ink: Ink, nextId: () -> Long): List<Ink> {
        if (ink.rubs.isEmpty()) return listOf(ink)
        val rubs = ink.rubs.map { rub -> rub to Track(if (rub.points.size == 2) rub.points + rub.points else rub.points, 0.0) }
        val isThin = rubs.all { (rub, _) -> ink.width <= rub.width }
        val curves = Curves.through(ink.points, ink.weights)
        val narrow = min(ink.width, rubs.minOf { it.first.width })

        fun isRubbed(x: Double, y: Double, more: Double) = rubs.any { (rub, track) ->
            val reach = rub.width / 2 + more
            rub.bounds.grown(more).holds(x, y) && track.distance(x, y, reach * 2 + 1e-9) <= reach
        }

        fun isGone(side: Int, share: Double): Boolean {
            val at = curves.piece(side, 0.0, share)
            val x = at[6]
            val y = at[7]
            val half = ink.width / 2 * (ink.weights?.let { it[side] + (it[min(side + 1, it.size - 1)] - it[side]) * share.toFloat() } ?: 1f)
            if (isThin) return isRubbed(x, y, half * BITE)
            if (!isRubbed(x, y, 0.0)) return false
            var dx = at[6] - at[4]
            var dy = at[7] - at[5]
            if (hypot(dx, dy) < 1e-12) {
                dx = curves.points[side * 6 + 6] - curves.points[side * 6]
                dy = curves.points[side * 6 + 7] - curves.points[side * 6 + 1]
            }
            val long = hypot(dx, dy)
            if (long < 1e-12) return (0 until 8).all { i ->
                isRubbed(x + half * cos(i * Math.PI / 4), y + half * sin(i * Math.PI / 4), 0.0)
            }
            return (-ACROSS..ACROSS).all { i -> isRubbed(x - dy / long * half * i / ACROSS, y + dx / long * half * i / ACROSS, 0.0) }
        }

        val out = ArrayList<Ink>()
        val points = ArrayList<Double>()
        val weights = ArrayList<Float>()
        var isWhole = true

        fun add(side: Int, share: Double) {
            val at = curves.piece(side, 0.0, share)
            val size = points.size
            if (size >= 2 && hypot(points[size - 2] - at[6], points[size - 1] - at[7]) < 1e-12) return
            points += at[6]
            points += at[7]
            ink.weights?.let { w -> weights += w[side] + (w[min(side + 1, w.size - 1)] - w[side]) * share.toFloat() }
        }

        fun close() {
            if (points.isEmpty()) return
            val kept = points.toDoubleArray()
            points.clear()
            val strong = if (ink.weights == null) null else weights.toFloatArray()
            weights.clear()
            val long = (0 until kept.size / 2 - 1).sumOf { hypot(kept[it * 2 + 2] - kept[it * 2], kept[it * 2 + 3] - kept[it * 2 + 1]) }
            if (long < ink.width * SHORTEST) return
            val piece = ink.part(if (out.isEmpty()) ink.id else nextId(), kept, strong, emptyList())
            out += if (isThin) piece else piece.rubbed(ink.rubs.filter { it.bounds.touches(piece.bounds) })
        }

        fun edge(side: Int, kept: Double, gone: Double): Double {
            var a = kept
            var b = gone
            repeat(SEARCHES) { ((a + b) / 2).let { if (isGone(side, it)) b = it else a = it } }
            return a
        }

        var wasGone = isGone(0, 0.0)
        if (wasGone) isWhole = false else add(0, 0.0)
        for (side in 0 until curves.count) {
            val long = hypot(
                curves.points[side * 6 + 6] - curves.points[side * 6],
                curves.points[side * 6 + 7] - curves.points[side * 6 + 1]
            )
            val steps = ceil(long / max(narrow / 4, 1e-12)).coerceIn(1.0, MOST_STEPS.toDouble()).toInt()
            for (step in 1..steps) {
                val before = (step - 1.0) / steps
                val share = step.toDouble() / steps
                val isGone = isGone(side, share)
                if (isGone) isWhole = false
                if (isGone && !wasGone) {
                    add(side, edge(side, before, share))
                    close()
                }
                if (!isGone && wasGone) add(side, edge(side, share, before))
                if (!isGone && step == steps) add(side, 1.0)
                wasGone = isGone
            }
        }
        if (isWhole) return listOf(if (isThin) ink.rubbed(emptyList()) else ink)
        close()
        return out
    }
}
