// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import xyz.liecosys.papertabs.data.sketch.Side

private const val TEXT_STEPS = 100

internal class Typing(
    val id: Long?, val isLabel: Boolean, val x: Double, val y: Double, size: Double, color: Int, val before: String, isBold: Boolean =
        false, side: Side = Side.Start
) {
    var text by mutableStateOf(before)
    var size by mutableDoubleStateOf(size)
    var color by mutableIntStateOf(color)
    var isBold by mutableStateOf(isBold)
    var side by mutableStateOf(side)
    private val start = listOf(before, size, color, isBold, side)
    private val steps = ArrayDeque<String>()

    fun write(next: String) {
        if (next == text) return
        if (steps.size == TEXT_STEPS) steps.removeFirst()
        steps.addLast(text)
        text = next
    }

    fun stepBack(): Boolean {
        text = steps.removeLastOrNull() ?: return false
        return true
    }

    val isSame get() = listOf(text, size, color, isBold, side) == start
}
