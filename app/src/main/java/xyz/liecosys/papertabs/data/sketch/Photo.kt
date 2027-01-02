// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI

class SketchImage(val bytes: ByteArray, val width: Int, val height: Int)

class Photo(
    override val id: Long,
    val x: Double,
    val y: Double,
    val wide: Double,
    val tall: Double,
    val image: SketchImage,
    override val extra: Extra = Extra.None
) : SketchItem() {
    val middleX get() = x + wide / 2
    val middleY get() = y + tall / 2
    val corners: DoubleArray by lazy { cornersOf(x, y, wide, tall, extra.angle) }
    override val bounds: Bounds by lazy { if (extra.angle == 0.0) Bounds(x, y, x + wide, y + tall) else Bounds.of(corners) }

    fun copy(
        id: Long = this.id, x: Double = this.x, y: Double = this.y, wide: Double = this.wide, tall: Double = this.tall,
        image: SketchImage = this.image, extra: Extra = this.extra
    ) = Photo(id, x, y, wide, tall, image, extra)

    override fun withId(id: Long) = copy(id = id)
    override fun with(extra: Extra) = copy(extra = extra)
    override fun changed(by: Change) = at(by.x(middleX), by.y(middleY), by.size)
    override fun turned(by: Turn) = at(by.x(middleX, middleY), by.y(middleX, middleY), 1.0).let {
        it.copy(extra = extra.copy(angle = even(extra.angle + by.angle)))
    }
    override fun flipped(at: Double, isAcross: Boolean) =
        at(if (isAcross) 2 * at - middleX else middleX, if (isAcross) middleY else 2 * at - middleY, 1.0)
        .copy(extra = extra.copy(isMirrored = !extra.isMirrored, angle = even(if (isAcross) -extra.angle else PI - extra.angle)))

    private fun at(middleX: Double, middleY: Double, grown: Double) =
        copy(x = middleX - wide * grown / 2, y = middleY - tall * grown / 2, wide = wide * grown, tall = tall * grown)
}
