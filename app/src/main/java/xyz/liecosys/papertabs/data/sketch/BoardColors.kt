// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import androidx.core.graphics.ColorUtils
import kotlin.math.max
import kotlin.math.min

object BoardColors {
    private const val HARD_TO_SEE = 1.5

    private fun light(color: Int) = ColorUtils.calculateLuminance(color or 0xFF000000.toInt())

    fun contrast(one: Int, other: Int): Double {
        val a = light(one)
        val b = light(other)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    fun isDark(board: Int) = board != 0 && contrast(board, WHITE_INK) > contrast(board, BLACK_INK)

    fun isHardToSee(color: Int, board: Int) = contrast(color, board) < HARD_TO_SEE

    fun swapped(color: Int, from: Int, to: Int) =
        if (color or 0xFF000000.toInt() == from) (to and 0xFFFFFF) or (color and 0xFF000000.toInt()) else color

    fun onBoard(color: Int, board: Int) = if (isDark(board)) swapped(color, BLACK_INK, WHITE_INK) else color

    fun with(sketch: Sketch, board: Int): Sketch {
        val before = isDark(sketch.board)
        val after = isDark(board)
        if (before == after) return sketch.with(board = board)
        val from = if (after) BLACK_INK else WHITE_INK
        val to = if (after) WHITE_INK else BLACK_INK
        return sketch.with(board = board, items = sketch.items.map { item ->
            val ink = item.ink
            val next = if (ink != null && swapped(ink, from, to) != ink) item.colored(swapped(ink, from, to)) else item
            if (
                next is Shape &&
                next.fill != 0 &&
                swapped(next.fill, from, to) != next.fill
            ) next.filled(swapped(next.fill, from, to), next.isSolid) else next
        })
    }
}
