// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import java.text.Normalizer
import java.util.Locale

class SearchText(val folded: String, private val from: IntArray, private val until: IntArray) {
    fun ranges(query: String): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val found = mutableListOf<IntRange>()
        var at = folded.indexOf(query)
        while (at >= 0) {
            found += from[at] until until[at + query.length - 1]
            at = folded.indexOf(query, at + query.length)
        }
        return found
    }

    fun ranges(words: List<String>): List<IntRange> {
        val found = mutableListOf<IntRange>()
        words.flatMap { ranges(it) }.sortedBy { it.first }.forEach { next ->
            val last = found.lastOrNull()
            if (last == null || next.first > last.last + 1) found += next
            else found[found.lastIndex] = last.first..maxOf(last.last, next.last)
        }
        return found
    }
}

fun foldForSearch(text: String): SearchText {
    val folded = StringBuilder(text.length)
    var from = IntArray(text.length)
    var until = IntArray(text.length)
    var at = 0
    while (at < text.length) {
        val code = text.codePointAt(at)
        val end = at + Character.charCount(code)
        val piece = if (code < 0x80) code.toChar().lowercaseChar().toString() else foldLetter(code)
        if (piece.isEmpty() && folded.isNotEmpty()) until[folded.length - 1] = end
        piece.forEach { letter ->
            if (folded.length == from.size) {
                from = from.copyOf(from.size * 2 + 8)
                until = until.copyOf(until.size * 2 + 8)
            }
            from[folded.length] = at
            until[folded.length] = end
            folded.append(letter)
        }
        at = end
    }
    return SearchText(folded.toString(), from, until)
}

fun searchWords(typed: String): List<String> =
    foldForSearch(typed).folded.split(BETWEEN_WORDS).filter { it.isNotEmpty() }.distinct()

private val BETWEEN_WORDS = Regex("""\s+""")

private val foldedLetters = arrayOfNulls<String>(0x700)

private fun foldLetter(code: Int): String {
    if (code in 0x4E00..0x9FFF) return code.toChar().toString()
    if (code >= foldedLetters.size) return foldSlowly(code)
    return foldedLetters[code] ?: foldSlowly(code).also { foldedLetters[code] = it }
}

private val DOTS_BELOW = setOf('\u093C', '\u09BC', '\u0A3C', '\u0ABC', '\u0B3C')

private fun isAccent(letter: Char): Boolean = Character.getType(letter) == Character.NON_SPACING_MARK.toInt() &&
    (letter < '\u0900' || letter in '\u1AB0'..'\u1DFF' || letter in '\u20D0'..'\uFE2F' && letter !in '\u3099'..'\u309A' || letter in DOTS_BELOW)

private fun foldSlowly(code: Int): String {
    val plain = Normalizer.normalize(String(Character.toChars(code)), Normalizer.Form.NFKD).lowercase(Locale.ROOT)
    return buildString(plain.length) {
        plain.forEach { letter ->
            when {
                isAccent(letter) -> Unit
                Character.getType(letter) == Character.DECIMAL_DIGIT_NUMBER.toInt() -> append(Character.digit(letter, 10))
                letter == '\u0640' -> Unit
                letter == '\u064A' || letter == '\u0649' -> append('\u06CC')
                letter == '\u0643' -> append('\u06A9')
                letter == '\u0629' -> append('\u0647')
                else -> append(letter)
            }
        }
    }
}
