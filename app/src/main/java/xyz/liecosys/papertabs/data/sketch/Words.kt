// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

class Words(
    override val id: Long,
    val x: Double,
    val y: Double,
    val text: String,
    val size: Double,
    val color: Int,
    val wide: Double,
    val tall: Double,
    val isCentered: Boolean = false,
    override val extra: Extra = Extra.None
) : SketchItem() {
    val middleX get() = x + wide / 2
    val middleY get() = if (isCentered) y else y + tall / 2
    val corners: DoubleArray by lazy { cornersOf(x, y, wide, tall, extra.angle) }
    override val bounds: Bounds by lazy { if (extra.angle == 0.0 || isCentered) Bounds(x, y, x + wide, y + tall) else Bounds.of(corners) }
    override val ink get() = color

    fun copy(
        id: Long = this.id, x: Double = this.x, y: Double = this.y, text: String = this.text, size: Double = this.size,
        color: Int = this.color, wide: Double = this.wide, tall: Double = this.tall, extra: Extra = this.extra
    ) = Words(id, x, y, text, size, color, wide, tall, isCentered, extra)

    override fun withId(id: Long) = copy(id = id)
    override fun with(extra: Extra) = copy(extra = extra)
    override fun colored(color: Int) = copy(color = color)
    override fun changed(by: Change) = at(by.x(middleX), by.y(middleY), by.size)
    override fun turned(by: Turn) = at(by.x(middleX, middleY), by.y(middleX, middleY), 1.0).let {
        it.copy(extra = it.extra.copy(angle = even(extra.angle + by.angle)))
    }
    override fun flipped(at: Double, isAcross: Boolean) =
        at(if (isAcross) 2 * at - middleX else middleX, if (isAcross) middleY else 2 * at - middleY, 1.0).let {
            it.copy(extra = it.extra.copy(angle = even(-extra.angle)))
        }

    private fun at(middleX: Double, middleY: Double, grown: Double) = copy(
        x = middleX - wide * grown / 2, y = if (isCentered) middleY else middleY - tall * grown / 2,
        size = size * grown, wide = wide * grown, tall = tall * grown
    )
}
