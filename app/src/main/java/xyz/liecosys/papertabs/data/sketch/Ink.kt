// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

class InkForm internal constructor(
    private val points: DoubleArray,
    private val weights: FloatArray?,
    private val width: Double,
    private val dash: Dash
) {
    @Volatile
    private var knownTraces: List<Trace>? = null
    @Volatile
    private var knownTracks: List<Track>? = null
    val traces: List<Trace> get() = knownTraces
        ?: listOf(Trace(Curves.through(points, weights), width)).let { dashed(it, dash, width) }.also { knownTraces = it }
    val tracks: List<Track> get() = knownTracks ?: tracksOf(traces).also { knownTracks = it }

    fun forget() {
        knownTraces = null
        knownTracks = null
    }

    val bounds: Bounds by lazy { Bounds.of(points).grown(width * WIDEST / 2) }

    private companion object {
        const val WIDEST = 1.45
    }
}

class Ink(
    override val id: Long,
    val color: Int,
    val width: Double,
    val isMarker: Boolean,
    val points: DoubleArray,
    val weights: FloatArray? = null,
    val dash: Dash = Dash.Solid,
    override val rubs: List<Rub> = emptyList(),
    override val extra: Extra = Extra.None,
    known: InkForm? = null
) : SketchItem() {
    private val form = known ?: InkForm(points, weights, width, dash)
    override val traces get() = form.traces
    override val tracks get() = form.tracks
    override val bounds get() = form.bounds
    override val pointCount get() = points.size / 2
    override val ink get() = color
    override val lineWidth get() = width
    override val lineDash get() = dash.takeUnless { isMarker }

    private fun copy(
        id: Long = this.id, color: Int = this.color, width: Double = this.width, points: DoubleArray = this.points,
        dash: Dash = this.dash, rubs: List<Rub> = this.rubs, extra: Extra = this.extra
    ) = Ink(
        id, color, width, isMarker, points, weights, dash, rubs, extra,
        form.takeIf { points === this.points && width == this.width && dash == this.dash }
    )

    override fun withId(id: Long) = copy(id = id)
    override fun with(extra: Extra) = copy(extra = extra)
    override fun loose() = part(id, points, weights, rubs)
    override fun forget() = form.forget()
    fun part(id: Long, points: DoubleArray, weights: FloatArray?, rubs: List<Rub>) =
        Ink(id, color, width, isMarker, points, weights, dash, rubs, extra)
    override fun rubbed(rubs: List<Rub>) = copy(rubs = rubs)
    override fun colored(color: Int) = copy(color = color)
    override fun lined(width: Double, dash: Dash) = copy(width = width, dash = if (isMarker) Dash.Solid else dash)
    override fun turned(by: Turn) = copy(points = by.all(points), rubs = rubs.map { it.turned(by) })
    override fun changed(by: Change) = copy(width = width * by.size, points = by.all(points), rubs = rubs.map { it.changed(by) })
}
