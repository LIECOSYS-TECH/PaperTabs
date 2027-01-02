// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

class Fill(
    override val id: Long,
    val color: Int,
    val contours: List<DoubleArray>,
    override val rubs: List<Rub> = emptyList(),
    override val extra: Extra = Extra.None
) : SketchItem() {
    override val bounds: Bounds by lazy { contours.map(Bounds::of).reduce(Bounds::joined) }
    override val tracks: List<Track> by lazy { contours.map { Track(it + it.copyOf(2), 0.0) } }
    override val pointCount get() = contours.sumOf { it.size / 2 }
    override val ink get() = color

    fun holds(x: Double, y: Double) = contours.count { SketchEdits.isInside(it, x, y) } % 2 == 1

    override fun withId(id: Long) = Fill(id, color, contours, rubs, extra)
    override fun rubbed(rubs: List<Rub>) = Fill(id, color, contours, rubs, extra)
    override fun colored(color: Int) = Fill(id, color, contours, rubs, extra)
    override fun changed(by: Change) = Fill(id, color, contours.map(by::all), rubs.map { it.changed(by) }, extra)
    override fun turned(by: Turn) = Fill(id, color, contours.map(by::all), rubs.map { it.turned(by) }, extra)
    override fun with(extra: Extra) = Fill(id, color, contours, rubs, extra)
}
