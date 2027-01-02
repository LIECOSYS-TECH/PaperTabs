// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.max

enum class Paper(val number: Int) { Dots(0), Plain(1), Lines(2), Squares(3) }

enum class Dash(val number: Int) { Solid(0), Dashed(1), Dotted(2) }

enum class Form(val number: Int) { Polygon(0), Oval(1), Bubble(2), Cloud(3), Cylinder(4) }

enum class Side(val number: Int) { Start(0), Middle(1), End(2) }

class Extra(
    val isLocked: Boolean = false, val group: Long = 0, val angle: Double = 0.0, val strength: Int = 255, val isMirrored: Boolean = false,
    val isBold: Boolean = false, val side: Side = Side.Start, val font: String = "", val isWrapped: Boolean = false
) {
    val isPlain get() = !isLocked && group == 0L && angle == 0.0 && strength == 255 && !isMirrored && !isBold && side == Side.Start &&
        font.isEmpty() && !isWrapped

    fun copy(
        isLocked: Boolean = this.isLocked, group: Long = this.group, angle: Double = this.angle,
        strength: Int = this.strength, isMirrored: Boolean = this.isMirrored,
        isBold: Boolean = this.isBold, side: Side = this.side, font: String = this.font, isWrapped: Boolean = this.isWrapped
    ) = Extra(isLocked, group, angle, strength, isMirrored, isBold, side, font, isWrapped)

    companion object {
        val None = Extra()
    }
}

class Rub(val points: DoubleArray, val width: Double) {
    val bounds: Bounds by lazy { Bounds.of(points).grown(width / 2) }

    fun changed(by: Change) = Rub(by.all(points), width * by.size)
    fun turned(by: Turn) = Rub(by.all(points), width)
}

sealed class SketchItem {
    abstract val id: Long
    open val rubs: List<Rub> get() = emptyList()
    abstract val bounds: Bounds

    abstract val extra: Extra
    val isLocked get() = extra.isLocked

    abstract fun withId(id: Long): SketchItem
    abstract fun with(extra: Extra): SketchItem
    open fun loose(): SketchItem = this
    open fun forget() = Unit
    abstract fun changed(by: Change): SketchItem
    abstract fun turned(by: Turn): SketchItem
    open fun flipped(at: Double, isAcross: Boolean): SketchItem = changed(
        if (isAcross) Change(at, 0.0, at, 0.0, -1.0, 1.0) else Change(0.0, at, 0.0, at, 1.0, -1.0)
    )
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

internal fun tracksOf(traces: List<Trace>): List<Track> = traces.map { trace ->
    val box = trace.curves.bounds
    Track(trace.curves.flat(max(max(box.width, box.height) / 2_000, trace.width / 8)), trace.width / 2)
}

internal fun cornersOf(x: Double, y: Double, wide: Double, tall: Double, angle: Double): DoubleArray {
    val points = doubleArrayOf(x, y, x + wide, y, x + wide, y + tall, x, y + tall)
    return if (angle == 0.0) points else Turn(x + wide / 2, y + tall / 2, angle).all(points)
}
