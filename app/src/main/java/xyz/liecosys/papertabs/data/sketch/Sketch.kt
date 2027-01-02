// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

const val BLACK_INK = 0xFF1E1D1A.toInt()
const val WHITE_INK = 0xFFFFFFFF.toInt()
const val MARKER_ALPHA = 110
const val DARK_MARKER_ALPHA = 122
const val LIGHT_FILL_ALPHA = 70

class Spot(val x: Double, val y: Double, val scale: Double, val number: Int, val name: String = "") {
    val isLast get() = number == LAST

    companion object {
        const val LAST = 0
    }
}

class Sketch(
    val items: List<SketchItem> = emptyList(),
    val spots: List<Spot> = emptyList(),
    val paper: Paper = Paper.Dots,
    val board: Int = 0
) {
    val used: Bounds? by lazy { Bounds.of(items) }
    val isEmpty get() = items.isEmpty()
    val nextGroup: Long get() = (items.maxOfOrNull { it.extra.group } ?: 0L) + 1
    val nextId: Long by lazy { (items.maxOfOrNull { it.id } ?: 0L) + 1 }

    fun with(items: List<SketchItem> = this.items, spots: List<Spot> = this.spots, paper: Paper = this.paper, board: Int = this.board) =
        Sketch(items, spots, paper, board)
}
