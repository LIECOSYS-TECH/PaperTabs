// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import xyz.liecosys.papertabs.data.local.NoteLineEntity

fun <T> numberLines(lines: List<T>, typeOf: (T) -> String, textOf: (T) -> String, isIndented: (T) -> Boolean = { false }): IntArray {
    var count = 0
    var inner = 0
    return IntArray(lines.size) { index ->
        val line = lines[index]
        val isBlank = textOf(line).isBlank()
        when {
            typeOf(line) == NoteLineEntity.TYPE_NUMBER && isIndented(line) -> if (isBlank) inner + 1 else ++inner
            typeOf(line) == NoteLineEntity.TYPE_NUMBER -> {
                inner = 0
                if (isBlank) count + 1 else ++count
            }
            typeOf(line) == NoteLineEntity.TYPE_TEXT && isBlank -> 0
            else -> {
                inner = 0
                if (!isIndented(line)) count = 0
                0
            }
        }
    }
}

fun numberLines(lines: List<NoteLineEntity>): IntArray =
    numberLines(lines, { if (it.isChecklist) NoteLineEntity.TYPE_CHECKBOX else it.lineType }, { it.text }, { it.isIndented })
