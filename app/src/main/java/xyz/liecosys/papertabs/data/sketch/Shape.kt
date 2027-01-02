// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

class Shape(
    override val id: Long,
    val form: Form,
    val x: Double,
    val y: Double,
    val ax: Double,
    val ay: Double,
    val bx: Double,
    val by: Double,
    val corners: DoubleArray,
    val color: Int,
    val width: Double,
    val fill: Int = 0,
    val isSolid: Boolean = false,
    val dash: Dash = Dash.Solid,
    val label: String = "",
    val labelSize: Double = 0.0,
    override val rubs: List<Rub> = emptyList(),
    override val extra: Extra = Extra.None
) : SketchItem() {
    val outlines: List<Curves> by lazy { outlinesOf(form, corners).map { it.placed(this) } }
    override val traces: List<Trace> by lazy { dashed(outlines.map { Trace(it, width) }, dash, width) }
    override val tracks: List<Track> by lazy { tracksOf(traces) }
    val body: DoubleArray by lazy { outlines[0].flat((hull.width + hull.height) / 2000) }
    private val hull: Bounds by lazy { outlines.map { it.bounds }.reduce(Bounds::joined) }
    override val bounds: Bounds by lazy { hull.grown(width / 2) }
    override val ink get() = color
    override val lineWidth get() = width
    override val lineDash get() = dash

    val words: Words? by lazy {
        if (label.isBlank()) return@lazy null
        val wide = max(hull.width * LABEL_SHARE, labelSize)
        Words(
            id, x - wide / 2, y, label, labelSize, color, wide, 0.0, isCentered = true,
            extra = Extra(angle = extra.angle, isBold = extra.isBold, side = extra.side, font = extra.font)
        )
    }

    fun placeX(u: Double, v: Double) = x + ax * u + bx * v
    fun placeY(u: Double, v: Double) = y + ay * u + by * v

    private fun copy(
        id: Long = this.id, x: Double = this.x, y: Double = this.y, ax: Double = this.ax, ay: Double = this.ay, bx: Double = this.bx,
        by: Double = this.by, color: Int = this.color, width: Double = this.width, fill: Int = this.fill, isSolid: Boolean = this.isSolid,
        dash: Dash = this.dash, label: String = this.label, labelSize: Double = this.labelSize, rubs: List<Rub> = this.rubs,
        extra: Extra = this.extra
    ) = Shape(id, form, x, y, ax, ay, bx, by, corners, color, width, fill, isSolid, dash, label, labelSize, rubs, extra)

    override fun withId(id: Long) = copy(id = id)
    override fun loose() = copy()
    override fun with(extra: Extra) = copy(extra = extra)
    override fun rubbed(rubs: List<Rub>) = copy(rubs = rubs)
    override fun colored(color: Int) = copy(color = color)
    override fun lined(width: Double, dash: Dash) = copy(width = width, dash = dash)
    fun filled(fill: Int, isSolid: Boolean) = copy(fill = fill, isSolid = isSolid)
    fun labelled(label: String, size: Double) = copy(label = label, labelSize = size)

    override fun changed(by: Change) = stretched(by).copy(width = width * by.size, labelSize = labelSize * by.size)

    override fun turned(by: Turn) = copy(
        x = by.x(x, y), y = by.y(x, y), ax = ax * cos(by.angle) - ay * sin(by.angle), ay = ax * sin(by.angle) + ay * cos(by.angle),
        bx = bx * cos(by.angle) - this.by * sin(by.angle), by = bx * sin(by.angle) + this.by * cos(by.angle),
        rubs = rubs.map { it.turned(by) }, extra = extra.copy(angle = even(extra.angle + by.angle))
    )

    override fun flipped(at: Double, isAcross: Boolean) = (super.flipped(at, isAcross) as Shape).let {
        it.copy(extra = it.extra.copy(angle = even(-extra.angle)))
    }

    fun even(): Shape {
        val first = hypot(ax, ay)
        val second = hypot(bx, by)
        val size = (first + second) / 2
        if (first == 0.0 || second == 0.0) return this
        return copy(ax = ax / first * size, ay = ay / first * size, bx = bx / second * size, by = by / second * size)
    }

    fun stretched(by: Change) = copy(
        x = by.x(x), y = by.y(y), ax = ax * by.scaleX, ay = ay * by.scaleY, bx = bx * by.scaleX, by = this.by * by.scaleY,
        rubs = rubs.map { it.changed(by) }
    )

    private companion object {
        const val LABEL_SHARE = 0.8
    }
}
