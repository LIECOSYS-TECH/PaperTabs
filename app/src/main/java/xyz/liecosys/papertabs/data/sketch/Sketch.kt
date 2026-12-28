// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

const val BLACK_INK = 0xFF1E1D1A.toInt()
const val WHITE_INK = 0xFFFFFFFF.toInt()
const val MARKER_ALPHA = 110
const val LIGHT_FILL_ALPHA = 70

enum class Paper(val number: Int) { Dots(0), Plain(1), Lines(2), Squares(3) }

enum class Dash(val number: Int) { Solid(0), Dashed(1), Dotted(2) }

enum class Form(val number: Int) { Polygon(0), Oval(1), Bubble(2), Cloud(3), Cylinder(4) }

class Bounds(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2

    fun grown(by: Double) = Bounds(left - by, top - by, right + by, bottom + by)

    fun joined(other: Bounds) = Bounds(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))

    fun touches(other: Bounds) = left <= other.right && right >= other.left && top <= other.bottom && bottom >= other.top

    fun holds(other: Bounds) = other.left >= left && other.right <= right && other.top >= top && other.bottom <= bottom

    fun holds(x: Double, y: Double) = x in left..right && y in top..bottom

    companion object {
        fun of(points: DoubleArray): Bounds {
            var left = Double.MAX_VALUE
            var top = Double.MAX_VALUE
            var right = -Double.MAX_VALUE
            var bottom = -Double.MAX_VALUE
            for (i in 0 until points.size / 2) {
                left = min(left, points[i * 2])
                right = max(right, points[i * 2])
                top = min(top, points[i * 2 + 1])
                bottom = max(bottom, points[i * 2 + 1])
            }
            return Bounds(left, top, right, bottom)
        }

        fun of(items: List<SketchItem>): Bounds? = items.map { it.bounds }.reduceOrNull(Bounds::joined)
    }
}

class Change(val fromX: Double, val fromY: Double, val toX: Double, val toY: Double, val scaleX: Double = 1.0, val scaleY: Double = 1.0) {
    val size get() = sqrt(kotlin.math.abs(scaleX * scaleY))

    fun x(x: Double) = (x - fromX) * scaleX + toX
    fun y(y: Double) = (y - fromY) * scaleY + toY
    fun all(points: DoubleArray) = DoubleArray(points.size) { if (it % 2 == 0) x(points[it]) else y(points[it]) }

    companion object {
        fun move(dx: Double, dy: Double) = Change(0.0, 0.0, dx, dy)
    }
}

class Rub(val points: DoubleArray, val width: Double) {
    val bounds: Bounds by lazy { Bounds.of(points).grown(width / 2) }

    fun changed(by: Change) = Rub(by.all(points), width * by.size)
}

sealed class SketchItem {
    abstract val id: Long
    open val rubs: List<Rub> get() = emptyList()
    abstract val bounds: Bounds

    abstract fun withId(id: Long): SketchItem
    abstract fun changed(by: Change): SketchItem
    open fun rubbed(rubs: List<Rub>): SketchItem = this
    open fun colored(color: Int): SketchItem = this
    open val ink: Int? get() = null
    open val lineWidth: Double? get() = null
    open val lineDash: Dash? get() = null
    open fun lined(width: Double, dash: Dash): SketchItem = this
    open val traces: List<Trace> get() = emptyList()
    open val tracks: List<Track> get() = emptyList()
    open val pointCount: Int get() = 8
}

private fun tracksOf(traces: List<Trace>): List<Track> = traces.map { trace ->
    val box = trace.curves.bounds
    Track(trace.curves.flat(max(max(box.width, box.height) / 2_000, trace.width / 8)), trace.width / 2)
}

class InkForm internal constructor(points: DoubleArray, weights: FloatArray?, width: Double, dash: Dash) {
    val traces: List<Trace> by lazy { listOf(Trace(Curves.through(points, weights), width)).let { dashed(it, dash, width) } }
    val tracks: List<Track> by lazy { tracksOf(traces) }
    val bounds: Bounds by lazy { Bounds.of(points).grown(width * WIDEST / 2) }

    private companion object {
        const val WIDEST = 1.25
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
        dash: Dash = this.dash, rubs: List<Rub> = this.rubs
    ) = Ink(
        id, color, width, isMarker, points, weights, dash, rubs,
        form.takeIf { points === this.points && width == this.width && dash == this.dash }
    )

    override fun withId(id: Long) = copy(id = id)
    override fun rubbed(rubs: List<Rub>) = copy(rubs = rubs)
    override fun colored(color: Int) = copy(color = color)
    override fun lined(width: Double, dash: Dash) = copy(width = width, dash = if (isMarker) Dash.Solid else dash)
    override fun changed(by: Change) = copy(width = width * by.size, points = by.all(points), rubs = rubs.map { it.changed(by) })
}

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
    override val rubs: List<Rub> = emptyList()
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
        Words(id, x - wide / 2, y, label, labelSize, color, wide, 0.0, isCentered = true)
    }

    fun placeX(u: Double, v: Double) = x + ax * u + bx * v
    fun placeY(u: Double, v: Double) = y + ay * u + by * v

    private fun copy(
        id: Long = this.id, x: Double = this.x, y: Double = this.y, ax: Double = this.ax, ay: Double = this.ay, bx: Double = this.bx,
        by: Double = this.by, color: Int = this.color, width: Double = this.width, fill: Int = this.fill, isSolid: Boolean = this.isSolid,
        dash: Dash = this.dash, label: String = this.label, labelSize: Double = this.labelSize, rubs: List<Rub> = this.rubs
    ) = Shape(id, form, x, y, ax, ay, bx, by, corners, color, width, fill, isSolid, dash, label, labelSize, rubs)

    override fun withId(id: Long) = copy(id = id)
    override fun rubbed(rubs: List<Rub>) = copy(rubs = rubs)
    override fun colored(color: Int) = copy(color = color)
    override fun lined(width: Double, dash: Dash) = copy(width = width, dash = dash)
    fun filled(fill: Int, isSolid: Boolean) = copy(fill = fill, isSolid = isSolid)
    fun labelled(label: String, size: Double) = copy(label = label, labelSize = size)

    override fun changed(by: Change) = stretched(by).copy(width = width * by.size, labelSize = labelSize * by.size)

    fun stretched(by: Change) = copy(
        x = by.x(x), y = by.y(y), ax = ax * by.scaleX, ay = ay * by.scaleY, bx = bx * by.scaleX, by = this.by * by.scaleY,
        rubs = rubs.map { it.changed(by) }
    )

    private companion object {
        const val LABEL_SHARE = 0.8
    }
}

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
    override val rubs: List<Rub> = emptyList()
) : SketchItem() {
    val length get() = kotlin.math.hypot(x2 - x1, y2 - y1)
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
        val far = kotlin.math.hypot(tipX - fromX, tipY - fromY).coerceAtLeast(1e-12)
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
        id: Long = this.id, x1: Double = this.x1, y1: Double = this.y1, x2: Double = this.x2, y2: Double = this.y2, bend: Double = this.bend,
        hasStart: Boolean = this.hasStart, hasEnd: Boolean = this.hasEnd, color: Int = this.color, width: Double = this.width,
        dash: Dash = this.dash, from: Long = this.from, to: Long = this.to, rubs: List<Rub> = this.rubs
    ) = Arrow(id, x1, y1, x2, y2, bend, hasStart, hasEnd, color, width, dash, from, to, rubs)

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
    override fun rubbed(rubs: List<Rub>) = copy(rubs = rubs)
    override fun colored(color: Int) = copy(color = color)
    override fun lined(width: Double, dash: Dash) = copy(width = width, dash = dash)
    override fun changed(by: Change) = copy(
        x1 = by.x(x1), y1 = by.y(y1), x2 = by.x(x2), y2 = by.y(y2), width = width * by.size, rubs = rubs.map { it.changed(by) }
    )

    private companion object {
        const val HEAD_WIDTHS = 5.0
        const val HEAD_SHARE = 0.12
        const val HEAD_MOST = 0.45
        const val HEAD_COS = 0.88
        const val HEAD_SIN = 0.47
    }
}

class Words(
    override val id: Long,
    val x: Double,
    val y: Double,
    val text: String,
    val size: Double,
    val color: Int,
    val wide: Double,
    val tall: Double,
    val isCentered: Boolean = false
) : SketchItem() {
    override val bounds get() = Bounds(x, y, x + wide, y + tall)
    override val ink get() = color

    fun copy(
        id: Long = this.id, x: Double = this.x, y: Double = this.y, text: String = this.text, size: Double = this.size,
        color: Int = this.color, wide: Double = this.wide, tall: Double = this.tall
    ) = Words(id, x, y, text, size, color, wide, tall, isCentered)

    override fun withId(id: Long) = copy(id = id)
    override fun colored(color: Int) = copy(color = color)
    override fun changed(by: Change) = copy(x = by.x(x), y = by.y(y), size = size * by.size, wide = wide * by.size, tall = tall * by.size)
}

class Fill(
    override val id: Long,
    val color: Int,
    val contours: List<DoubleArray>,
    override val rubs: List<Rub> = emptyList()
) : SketchItem() {
    override val bounds: Bounds by lazy { contours.map(Bounds::of).reduce(Bounds::joined) }
    override val tracks: List<Track> by lazy { contours.map { Track(it + it.copyOf(2), 0.0) } }
    override val pointCount get() = contours.sumOf { it.size / 2 }
    override val ink get() = color

    fun holds(x: Double, y: Double) = contours.count { SketchEdits.isInside(it, x, y) } % 2 == 1

    override fun withId(id: Long) = Fill(id, color, contours, rubs)
    override fun rubbed(rubs: List<Rub>) = Fill(id, color, contours, rubs)
    override fun colored(color: Int) = Fill(id, color, contours, rubs)
    override fun changed(by: Change) = Fill(id, color, contours.map(by::all), rubs.map { it.changed(by) })
}

class SketchImage(val bytes: ByteArray, val width: Int, val height: Int)

class Photo(
    override val id: Long,
    val x: Double,
    val y: Double,
    val wide: Double,
    val tall: Double,
    val image: SketchImage
) : SketchItem() {
    override val bounds get() = Bounds(x, y, x + wide, y + tall)
    override fun withId(id: Long) = Photo(id, x, y, wide, tall, image)
    override fun changed(by: Change) = Photo(id, by.x(x), by.y(y), wide * by.size, tall * by.size, image)
}

class Spot(val x: Double, val y: Double, val scale: Double, val number: Int)

class Sketch(
    val items: List<SketchItem> = emptyList(),
    val spots: List<Spot> = emptyList(),
    val paper: Paper = Paper.Dots,
    val board: Int = 0
) {
    val used: Bounds? by lazy { Bounds.of(items) }
    val isEmpty get() = items.isEmpty()
    val nextId: Long by lazy { (items.maxOfOrNull { it.id } ?: 0L) + 1 }

    fun with(items: List<SketchItem> = this.items, spots: List<Spot> = this.spots, paper: Paper = this.paper, board: Int = this.board) =
        Sketch(items, spots, paper, board)
}
