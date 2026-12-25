// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import androidx.annotation.StringRes
import xyz.liecosys.papertabs.R
import android.content.Context
import java.security.SecureRandom
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PassphraseTier { EMPTY, WEAK, FAIR, GOOD, STRONG }

data class PassphraseStrength(
    val tier: PassphraseTier,
    val score: Float,
    @param:StringRes val label: Int?,
    @param:StringRes val warning: Int?
)

class PassphraseMeter(common: List<String>, private val words: List<String>) {
    private val commonBits = HashMap<String, Double>(common.size * 2).apply {
        common.forEachIndexed { index, word -> putIfAbsent(word, bits(index + 2.0)) }
    }
    private val wordBits = bits(words.size.toDouble())
    private val wordSet = words.toHashSet()

    fun suggest(random: SecureRandom = SecureRandom()): String =
        List(SUGGESTED_WORDS) { words[random.nextInt(words.size)] }.joinToString("-")

    fun measure(passphrase: String): PassphraseStrength {
        val text = BackupCryptoManager.normalizePassphrase(passphrase)
        if (text.isEmpty()) return PassphraseStrength(PassphraseTier.EMPTY, 0f, null, null)
        if (text.length < BackupCryptoManager.MIN_PASSPHRASE_LENGTH) {
            return PassphraseStrength(PassphraseTier.WEAK, 0.12f, R.string.passphrase_short, HINT)
        }
        val effort = effortBits(text)
        return when {
            effort < 40 -> PassphraseStrength(PassphraseTier.WEAK, 0.28f, R.string.passphrase_is_weak, TOO_EASY)
            effort < 52 -> PassphraseStrength(PassphraseTier.FAIR, 0.55f, R.string.passphrase_fair, HINT)
            effort < 64 -> PassphraseStrength(PassphraseTier.GOOD, 0.78f, R.string.passphrase_good, null)
            else -> PassphraseStrength(PassphraseTier.STRONG, 1f, R.string.passphrase_strong, null)
        }
    }

    internal fun effortBits(passphrase: String): Double {
        val text = passphrase.take(MAX_MEASURED)
        val lower = text.lowercase()
        val best = DoubleArray(text.length + 1) { Double.MAX_VALUE }
        best[0] = 0.0
        for (end in 1..text.length) {
            for (start in 0 until end) {
                val cost = pieceBits(text, lower, start, end) ?: continue
                best[end] = min(best[end], best[start] + cost)
            }
        }
        val lettersOnly = lower.filter { it.isLetter() }
        val isCommon = lower in commonBits || (lettersOnly.length > 3 && lettersOnly in commonBits)
        return if (isCommon) min(best[text.length], KNOWN_PASSWORD_BITS) else best[text.length]
    }

    private fun pieceBits(text: String, lower: String, start: Int, end: Int): Double? {
        val length = end - start
        if (length == 1) return charBits(text[start])
        var cost: Double? = null
        fun consider(bits: Double) {
            cost = min(cost ?: Double.MAX_VALUE, bits)
        }
        if (isRepeat(lower, start, end)) consider(charBits(text[start]) + bits(length.toDouble()))
        if (length >= 3) {
            if (isRun(lower, start, end)) consider(RUN_BITS + bits(length.toDouble()))
            if (length % 2 == 0 && lower.regionMatches(start, lower, start + length / 2, length / 2)) {
                pieceBits(text, lower, start, start + length / 2)?.let { consider(it + 1) }
            }
        }
        if (length in 3..MAX_WORD) {
            val piece = lower.substring(start, end)
            val capitals = (start until end).count { text[it].isUpperCase() }
            val capitalBits = when (capitals) {
                0 -> 0.0
                1, length -> 1.0
                else -> capitals.toDouble()
            }
            commonBits[piece]?.let { consider(it + capitalBits) }
            commonBits[unleet(piece)]?.let { consider(it + capitalBits + 1) }
            if (piece in wordSet) consider(wordBits + capitalBits)
            if (piece.all { it in '0'..'9' }) numberBits(piece)?.let(::consider)
        }
        return cost
    }

    private fun numberBits(digits: String): Double? = when (digits.length) {
        4 -> if (digits.toInt() in 1900..2099) YEAR_BITS else null
        6, 8 -> if (looksLikeDate(digits)) DATE_BITS else null
        else -> null
    }

    private fun looksLikeDate(digits: String): Boolean {
        fun part(from: Int, count: Int) = digits.substring(from, from + count).toInt()
        fun dayAndMonth(a: Int, b: Int) = (a in 1..31 && b in 1..12) || (a in 1..12 && b in 1..31)
        return if (digits.length == 6) {
            dayAndMonth(part(0, 2), part(2, 2)) || dayAndMonth(part(2, 2), part(4, 2))
        } else {
            (part(4, 4) in 1900..2099 && dayAndMonth(part(0, 2), part(2, 2))) ||
                (part(0, 4) in 1900..2099 && dayAndMonth(part(4, 2), part(6, 2)))
        }
    }

    private fun isRepeat(text: String, start: Int, end: Int) = (start + 1 until end).all { text[it] == text[start] }

    private fun isRun(text: String, start: Int, end: Int): Boolean {
        val step = text[start + 1] - text[start]
        if (abs(step) == 1 && (start + 1 until end).all { text[it] - text[it - 1] == step }) return true
        val row = KEY_ROWS.firstOrNull { text[start] in it } ?: return false
        val rowStep = row.indexOf(text[start + 1]) - row.indexOf(text[start])
        return text[start + 1] in row && abs(rowStep) == 1 && (start + 1 until end).all {
            text[it] in row && row.indexOf(text[it]) - row.indexOf(text[it - 1]) == rowStep
        }
    }

    private fun charBits(char: Char): Double = when {
        char in '0'..'9' -> DIGIT_BITS
        char.isLetter() -> LETTER_BITS
        else -> SIGN_BITS
    }

    private fun unleet(text: String) = buildString {
        text.forEach { append(LEET[it] ?: it) }
    }

    companion object {
        @StringRes val HINT = R.string.passphrase_hint
        @StringRes private val TOO_EASY = R.string.passphrase_too_easy
        private const val SUGGESTED_WORDS = 6
        private const val MAX_MEASURED = 100
        private const val MAX_WORD = 24
        private const val KNOWN_PASSWORD_BITS = 20.0
        private const val RUN_BITS = 4.0
        private const val YEAR_BITS = 7.0
        private const val DATE_BITS = 15.0
        private const val DIGIT_BITS = 3.33
        private const val LETTER_BITS = 4.7
        private const val SIGN_BITS = 5.0
        private val KEY_ROWS = listOf("1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm", "qwertzuiop", "azertyuiop")
        private val LEET = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '@' to 'a', '$' to 's')

        private fun bits(guesses: Double) = ln(guesses) / ln(2.0)

        @Volatile
        private var loaded: PassphraseMeter? = null

        suspend fun load(context: Context): PassphraseMeter = loaded ?: withContext(Dispatchers.IO) {
            fun read(name: String) = context.assets.open("passphrases/$name").bufferedReader().use { it.readLines() }
            PassphraseMeter(read("common.txt"), read("words.txt")).also { loaded = it }
        }
    }
}
