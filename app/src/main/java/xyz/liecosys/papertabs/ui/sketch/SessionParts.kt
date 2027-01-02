// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Change
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Turn

internal class Carried(val ids: Set<Long>, val change: Change, val arrows: List<SketchItem>, val turn: Turn? = null)

internal class GuideLine(val x1: Double, val y1: Double, val x2: Double, val y2: Double)

internal enum class Offered { Paste, Unlock }

internal class Offer(val kind: Offered, val x: Double, val y: Double, val id: Long = 0)

internal class Seeking(val item: SketchItem, val items: List<SketchItem>, val pixel: Double, val chosen: Set<Long>)

internal class Said(val what: Int, val isRedo: Boolean)

internal class Step(val sketch: Sketch, val what: Int, val where: Bounds?, val cost: Long)

internal class Trail(val radius: Double) {
    val points = Points()
    var revision by mutableLongStateOf(Long.MAX_VALUE)
}

internal class Spreading(val x: Double, val y: Double, val reach: Bounds?, val old: Sketch, val from: Shown, val revision: Long) {
    val grown = Animatable(0f)
}

internal class Crossing(val from: Shown, val view: SketchView) {
    val share = Animatable(0f)
}

internal class Sweep {
    var isBegun = false
    var made: Sketch? = null
    val areas = ArrayList<Fill>()
}

internal class Pour(val x: Double, val y: Double, val view: SketchView, val color: Int, val sweep: Sweep? = null) {
    var isSlow by mutableStateOf(false)
}

internal const val SHEET_CLOSES_MS = 220L

internal class Flight(val to: SketchView, val isTour: Boolean = false, val isQuick: Boolean = false, val waitsMs: Long = 0)

internal class Dropped(val carried: Carried, val revision: Long)

internal class Points {
    private var store = DoubleArray(256)
    var size = 0
        private set

    fun add(x: Double, y: Double) {
        if (size * 2 == store.size) store = store.copyOf(store.size * 2)
        store[size * 2] = x
        store[size * 2 + 1] = y
        size++
    }

    fun clear() {
        size = 0
    }

    fun x(i: Int) = store[i * 2]
    fun y(i: Int) = store[i * 2 + 1]
    fun part(from: Int, to: Int): DoubleArray = store.copyOfRange(from * 2, to * 2)
    fun all(): DoubleArray = part(0, size)
}

internal interface LivePen {
    val isMarker: Boolean
    fun inks(): List<SketchItem>
}

internal class Morphing(
    val from: DoubleArray,
    val to: DoubleArray,
    val isClosed: Boolean,
    val hidden: Long,
    val color: Int,
    val width: Double
)
