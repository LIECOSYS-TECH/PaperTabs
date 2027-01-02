// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class Arrow(
    override val id: Long,
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val bend: Double,
    val hasStart: Boolean,
    val hasEnd: Boolean,
    val color: Int,
    val width: Double,
    val dash: Dash = Dash.Solid,
    val from: Long = 0,
    val to: Long = 0,
    override val rubs: List<Rub> = emptyList(),
    override val extra: Extra = Extra.None
) : SketchItem() {
    val length get() = hypot(x2 - x1, y2 - y1)
    val controlX get() = (x1 + x2) / 2 - (y2 - y1) * bend * 2
    val controlY get() = (y1 + y2) / 2 + (x2 - x1) * bend * 2
    val middleX get() = (x1 + x2) / 2 - (y2 - y1) * bend
    val middleY get() = (y1 + y2) / 2 + (x2 - x1) * bend
    val shaft: Curves by lazy { Curves.bent(x1, y1, controlX, controlY, x2, y2) }
    override val tracks: List<Track> by lazy { tracksOf(traces) }
    override val traces: List<Trace> by lazy {
        dashed(listOf(Trace(shaft, width)), dash, width) +
            listOfNotNull(
                headOf(controlX, controlY, x1, y1).takeIf { hasStart },
                headOf(controlX, controlY, x2, y2).takeIf { hasEnd }
            )
    }
    override val bounds: Bounds by lazy { traces.map { it.curves.bounds }.reduce(Bounds::joined).grown(width / 2) }
    override val ink get() = color
    override val lineWidth get() = width
    override val lineDash get() = dash

    private fun headOf(fromX: Double, fromY: Double, tipX: Double, tipY: Double): Trace {
        val far = hypot(tipX - fromX, tipY - fromY).coerceAtLeast(1e-12)
        val dx = (tipX - fromX) / far
        val dy = (tipY - fromY) / far
        val long = min(max(width * HEAD_WIDTHS, length * HEAD_SHARE), length * HEAD_MOST)
        fun barb(side: Double) = doubleArrayOf(
            tipX - (dx * HEAD_COS - side * dy * HEAD_SIN) * long,
            tipY - (dy * HEAD_COS + side * dx * HEAD_SIN) * long
        )
        return Trace(Curves.straight(barb(1.0) + doubleArrayOf(tipX, tipY) + barb(-1.0), false), width)
    }

    fun copy(
        id: Long = this.id, x1: Double = this.x1, y1: Double = this.y1, x2: Double = this.x2, y2: Double = this.y2,
        bend: Double = this.bend,
        hasStart: Boolean = this.hasStart, hasEnd: Boolean = this.hasEnd, color: Int = this.color, width: Double = this.width,
        dash: Dash = this.dash, from: Long = this.from, to: Long = this.to, rubs: List<Rub> = this.rubs, extra: Extra = this.extra
    ) = Arrow(id, x1, y1, x2, y2, bend, hasStart, hasEnd, color, width, dash, from, to, rubs, extra)

    fun spanned(nx1: Double, ny1: Double, nx2: Double, ny2: Double): Arrow {
        if (nx1 == x1 && ny1 == y1 && nx2 == x2 && ny2 == y2) return this
        val dx = x2 - x1
        val dy = y2 - y1
        val whole = dx * dx + dy * dy
        val moved = if (rubs.isEmpty() || whole == 0.0) rubs else {
            val re = ((nx2 - nx1) * dx + (ny2 - ny1) * dy) / whole
            val im = ((ny2 - ny1) * dx - (nx2 - nx1) * dy) / whole
            rubs.map { rub ->
                Rub(DoubleArray(rub.points.size) { i ->
                    val u = rub.points[i - i % 2] - x1
                    val v = rub.points[i - i % 2 + 1] - y1
                    if (i % 2 == 0) nx1 + u * re - v * im else ny1 + u * im + v * re
                }, rub.width)
            }
        }
        return copy(x1 = nx1, y1 = ny1, x2 = nx2, y2 = ny2, rubs = moved)
    }

    override fun withId(id: Long) = copy(id = id)
    override fun loose() = copy()
    override fun with(extra: Extra) = copy(extra = extra)
    override fun rubbed(rubs: List<Rub>) = copy(rubs = rubs)
    override fun colored(color: Int) = copy(color = color)
    override fun lined(width: Double, dash: Dash) = copy(width = width, dash = dash)
    override fun changed(by: Change) = copy(
        x1 = by.x(x1), y1 = by.y(y1), x2 = by.x(x2), y2 = by.y(y2),
        bend = if (by.scaleX * by.scaleY < 0) -bend else bend, width = width * by.size,
        rubs = rubs.map { it.changed(by) }
    )
    override fun turned(by: Turn) =
        copy(x1 = by.x(x1, y1), y1 = by.y(x1, y1), x2 = by.x(x2, y2), y2 = by.y(x2, y2), rubs = rubs.map { it.turned(by) })

    private companion object {
        const val HEAD_WIDTHS = 5.0
        const val HEAD_SHARE = 0.12
        const val HEAD_MOST = 0.45
        const val HEAD_COS = 0.88
        const val HEAD_SIN = 0.47
    }
}
