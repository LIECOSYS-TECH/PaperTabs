// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import xyz.liecosys.papertabs.data.local.NoteLineEntity

fun <T> numberLines(lines: List<T>, typeOf: (T) -> String, textOf: (T) -> String): IntArray {
    var count = 0
    return IntArray(lines.size) { index ->
        val line = lines[index]
        val isBlank = textOf(line).isBlank()
        when {
            typeOf(line) == NoteLineEntity.TYPE_NUMBER -> if (isBlank) count + 1 else ++count
            typeOf(line) == NoteLineEntity.TYPE_TEXT && isBlank -> 0
            else -> {
                count = 0
                0
            }
        }
    }
}

fun numberLines(lines: List<NoteLineEntity>): IntArray =
    numberLines(lines, { if (it.isChecklist) NoteLineEntity.TYPE_CHECKBOX else it.lineType }, { it.text })
