// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import org.junit.Assert.assertEquals
import org.junit.Test

class TextSanitizerTest {

    @Test
    fun removesBidiOverridesEmbeddingsAndIsolates() {
        val input = "abc\u202Edef\u202A\u202B\u202C\u202D\u2066\u2067\u2068\u2069ghi"
        assertEquals("abcdefghi", stripUnsafeTextChars(input))
    }

    @Test
    fun keepsRightToLeftMarksAndNormalText() {
        val input = "\u05E9\u05DC\u05D5\u05DD\u200F, \u0645\u0631\u062D\u0628\u0627\u061C \u200E hello \uD83D\uDE00"
        assertEquals(input, stripUnsafeTextChars(input))
    }

    @Test
    fun keepsNewlineTabAndCarriageReturn_butRemovesOtherControls() {
        val input = "a\nb\tc\rd\u0000e\u0007f\u007Fg\u0085h"
        assertEquals("a\nb\tc\rdefgh", stripUnsafeTextChars(input))
    }
}
