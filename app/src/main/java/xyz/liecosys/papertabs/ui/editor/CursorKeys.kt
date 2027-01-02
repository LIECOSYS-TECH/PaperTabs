// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.LayoutDirection
import xyz.liecosys.papertabs.ui.components.directionOf

internal sealed interface CursorMove {
    val by: Int

    class ToRow(override val by: Int, val x: Float) : CursorMove
    class ToEdge(override val by: Int) : CursorMove
    class ToLine(override val by: Int) : CursorMove
}

internal fun cursorMove(event: KeyEvent, field: LineField): CursorMove? {
    if (event.isCtrlPressed || event.isAltPressed) return null
    if (event.key == Key.Tab) return CursorMove.ToLine(if (event.isShiftPressed) -1 else 1)
    val selection = field.value.selection
    val layout = field.layout
    if (event.isShiftPressed || !selection.collapsed || layout == null || layout.layoutInput.text.length != field.value.text.length) {
        return null
    }
    val at = selection.end
    val row = layout.getLineForOffset(at)
    val isRtl = directionOf(field.value.text) == LayoutDirection.Rtl
    return when (event.key) {
        Key.DirectionUp -> if (row == 0) CursorMove.ToRow(-1, layout.getHorizontalPosition(at, true)) else null
        Key.DirectionDown -> if (row == layout.lineCount - 1) CursorMove.ToRow(1, layout.getHorizontalPosition(at, true)) else null
        if (isRtl) Key.DirectionRight else Key.DirectionLeft -> if (at == 0) CursorMove.ToEdge(-1) else null
        if (isRtl) Key.DirectionLeft else Key.DirectionRight -> if (at == field.value.text.length) CursorMove.ToEdge(1) else null
        else -> null
    }
}

internal fun landingOffset(move: CursorMove, target: LineField?, length: Int): Int = when (move) {
    is CursorMove.ToEdge -> if (move.by < 0) length else 0
    is CursorMove.ToLine -> length
    is CursorMove.ToRow -> target?.layout?.let { layout ->
        layout.getOffsetForPosition(Offset(move.x, if (move.by < 0) layout.size.height - 1f else 1f))
    } ?: if (move.by < 0) length else 0
}
