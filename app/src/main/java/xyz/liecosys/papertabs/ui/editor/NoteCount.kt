// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.icu.text.BreakIterator

internal object NoteCount {
    fun words(title: String, lines: List<String>): Int {
        val pieces = BreakIterator.getWordInstance()
        return count(pieces, title, lines) { pieces.ruleStatus >= BreakIterator.WORD_NONE_LIMIT }
    }

    fun characters(title: String, lines: List<String>): Int =
        count(BreakIterator.getCharacterInstance(), title, lines) { true }

    private fun count(pieces: BreakIterator, title: String, lines: List<String>, counts: () -> Boolean): Int =
        (sequenceOf(title) + lines).sumOf { text ->
            pieces.setText(text)
            pieces.first()
            generateSequence { pieces.next().takeIf { it != BreakIterator.DONE } }.count { counts() }
        }
}
