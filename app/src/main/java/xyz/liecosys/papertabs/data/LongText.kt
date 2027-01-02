// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

object LongText {
    const val MAX_LINE_CHARS = 100_000
    private const val ZERO_WIDTH_JOINER = 0x200D
    private const val LONGEST_CLUSTER = 64

    fun split(text: String, max: Int = MAX_LINE_CHARS): List<String> {
        if (text.length <= max) return listOf(text)
        val parts = mutableListOf<String>()
        var start = 0
        while (text.length - start > max) {
            val limit = start + max
            val lineBreak = text.lastIndexOf('\n', limit)
            if (lineBreak > start) {
                parts += text.substring(start, lineBreak)
                start = lineBreak + 1
                continue
            }
            val space = text.lastIndexOf(' ', limit - 1)
            val cut = if (space > start) space + 1 else characterBoundary(text, start, limit)
            parts += text.substring(start, cut)
            start = cut
        }
        parts += text.substring(start)
        return parts
    }

    private fun characterBoundary(text: String, start: Int, limit: Int): Int {
        var cut = limit
        while (cut > start && limit - cut < LONGEST_CLUSTER) {
            if (isBoundary(text, start, cut)) return cut
            cut--
        }
        return if (Character.isLowSurrogate(text[limit])) limit - 1 else limit
    }

    private fun isBoundary(text: String, start: Int, at: Int): Boolean {
        if (Character.isLowSurrogate(text[at])) return false
        val next = text.codePointAt(at)
        if (text.codePointBefore(at) == ZERO_WIDTH_JOINER || joinsPrevious(next)) return false
        if (!isFlagHalf(next)) return true
        var halves = 0
        var i = at
        while (i > start && isFlagHalf(text.codePointBefore(i))) {
            halves++
            i -= 2
        }
        return halves % 2 == 0
    }

    private fun isFlagHalf(code: Int) = code in 0x1F1E6..0x1F1FF

    private fun joinsPrevious(code: Int): Boolean =
        code == ZERO_WIDTH_JOINER || code in 0x1F3FB..0x1F3FF || code in 0xE0020..0xE007F ||
            when (Character.getType(code).toByte()) {
                Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> true
                else -> false
            }
}
