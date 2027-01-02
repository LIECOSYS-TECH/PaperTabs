// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.BitSet

internal sealed interface SpanKind {
    data class Web(val url: String) : SpanKind
    data class Phone(val number: String) : SpanKind
    data class Email(val address: String) : SpanKind
    data class Date(val at: LocalDateTime, val hasTime: Boolean) : SpanKind
}

internal data class SmartSpan(val start: Int, val end: Int, val text: String, val kind: SpanKind)

private const val MOST_PARTS = 30
private val EMAIL = Regex("""[\p{L}\p{N}._%+-]++@[\p{L}\p{N}-]++(?:\.[\p{L}\p{N}-]+){0,$MOST_PARTS}\.\p{L}{2,}""")
private const val ADDRESS_END = """[^\s<>"，。（）、！？]"""
private val WEB = Regex(
    """(?:https?://|(?<![\p{L}\p{N}_.@-])www\.)$ADDRESS_END+|(?<![\p{L}\p{N}_.@/-])(?:[a-z0-9-]++\.){1,$MOST_PARTS}(?:com|org|net|edu|gov|xyz|io|app|dev|info|me|co|pk|cn|ai|uk|in|de)(?![\p{L}\p{N}_-])(?:/$ADDRESS_END*)?""",
    RegexOption.IGNORE_CASE
)
private val PHONE = Regex("""(?<![\p{L}\p{N}+./-])\+?\(?\d(?:[ -]?\(?\d\)?){6,16}(?![\p{L}\p{N}/-]|\.\d)""")
private val CHINA_MOBILE = Regex("""1[3-9]\d{9}""")
private val DASHED = Regex("""\d{3}-\d{3}-\d{4}""")

private const val MONTH = """(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"""
private const val ORDINAL = "(?:st|nd|rd|th)?"
private val DAY_MONTH = Regex("""(?<![\p{L}\p{N}./-])(\d{1,2})$ORDINAL $MONTH(?![\p{L}])\.?(?:,? (\d{4})(?!\d))?""", RegexOption.IGNORE_CASE)
private val MONTH_DAY = Regex("""(?<![\p{L}\p{N}])$MONTH\.? (\d{1,2})$ORDINAL(?![\p{L}\p{N}:])(?:,? (\d{4})(?!\d))?""", RegexOption.IGNORE_CASE)
private val ISO_DATE = Regex("""(?<![\p{L}\p{N}./-])(\d{4})-(\d{1,2})-(\d{1,2})(?![\p{N}-])""")
private val SLASH_DATE = Regex("""(?<![\p{L}\p{N}./-])(\d{1,2})([/.])(\d{1,2})\2(\d{4})(?![\p{N}/])""")
private val TIME = Regex("""(?:,? +(?:at +)?|T)(?:(\d{1,2})(?::([0-5]\d))? ?([ap])\.?m\.?(?![\p{L}])|([01]?\d|2[0-3]):([0-5]\d)(?!\d))""", RegexOption.IGNORE_CASE)

internal fun findSpans(text: String, today: LocalDate, dayFirst: Boolean): List<SmartSpan> {
    if (text.length < 4 || text.none { it.isDigit() || it == '.' || it == '@' || it == ':' }) return emptyList()
    val found = mutableListOf<SmartSpan>()
    val taken = BitSet()
    fun add(start: Int, end: Int, kind: SpanKind) {
        if (taken.nextSetBit(start).let { it != -1 && it < end }) return
        taken.set(start, end)
        found += SmartSpan(start, end, text.substring(start, end), kind)
    }
    emailsIn(text).forEach { add(it.range.first, it.range.last + 1, SpanKind.Email(it.value)) }
    WEB.findAll(text).forEach { match ->
        val address = trimmedAddress(match.value)
        if (address.substringAfter("://").isEmpty() || address.equals("www", ignoreCase = true)) return@forEach
        val url = if (address.contains("://")) address else "https://$address"
        add(match.range.first, match.range.first + address.length, SpanKind.Web(url))
    }
    fun addDate(match: MatchResult, day: Int?, month: Int?, year: Int?) {
        if (day == null || month == null) return
        var date = dateOf(year ?: today.year, month, day) ?: return
        if (year == null && date.isBefore(today)) date = dateOf(today.year + 1, month, day) ?: return
        var end = match.range.last + 1
        val time = TIME.matchAt(text, end)?.let { found -> timeOf(found)?.also { end = found.range.last + 1 } }
        add(match.range.first, end, SpanKind.Date(date.atTime(time ?: LocalTime.of(9, 0)), time != null))
    }
    DAY_MONTH.findAll(text).forEach { m ->
        val (day, month, year) = m.destructured
        if (isMonth(month)) addDate(m, day.toInt(), monthOf(month), year.toIntOrNull())
    }
    MONTH_DAY.findAll(text).forEach { m ->
        val (month, day, year) = m.destructured
        if (isMonth(month)) addDate(m, day.toInt(), monthOf(month), year.toIntOrNull())
    }
    ISO_DATE.findAll(text).forEach { m ->
        val (year, month, day) = m.destructured
        addDate(m, day.toInt(), month.toInt(), year.toInt())
    }
    SLASH_DATE.findAll(text).forEach { m ->
        val (first, _, second, year) = m.destructured
        val a = first.toInt()
        val b = second.toInt()
        val isDayFirst = a > 12 || (b <= 12 && dayFirst)
        addDate(m, if (isDayFirst) a else b, if (isDayFirst) b else a, year.toInt())
    }
    PHONE.findAll(text).forEach { match ->
        val value = match.value
        val digits = value.filter { it.isDigit() }
        val isPhone = when {
            value.startsWith("+") -> digits.length in 8..15
            value.startsWith("0") || value.startsWith("(") -> digits.length in 9..15
            else -> CHINA_MOBILE.matches(value) || DASHED.matches(value)
        }
        if (isPhone) add(match.range.first, match.range.last + 1, SpanKind.Phone(value.filter { it.isDigit() || it == '+' }))
    }
    return found.sortedBy { it.start }
}

private fun isInAddress(sign: Int) =
    Character.isLetter(sign) || sign < 128 && sign.toChar() in "._%+-" || when (Character.getType(sign).toByte()) {
    Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
    else -> false
}

private fun emailsIn(text: String): List<MatchResult> {
    val found = ArrayList<MatchResult>()
    var from = 0
    var at = text.indexOf('@')
    while (at != -1) {
        var start = at
        while (start > from) {
            val before = text.codePointBefore(start)
            if (!isInAddress(before)) break
            start -= Character.charCount(before)
        }
        val match = if (start < at) EMAIL.matchAt(text, start.coerceAtLeast(from)) else null
        if (match != null) found += match
        from = if (match == null) at + 1 else match.range.last + 1
        at = text.indexOf('@', maxOf(from, at + 1))
    }
    return found
}

private const val OPENING = "([{"
private const val CLOSING = ")]}"

private fun trimmedAddress(value: String): String {
    val extra = IntArray(CLOSING.length) { kind -> value.count { it == CLOSING[kind] } - value.count { it == OPENING[kind] } }
    var end = value.length
    while (end > 0) {
        val last = value[end - 1]
        val kind = CLOSING.indexOf(last)
        if (if (kind == -1) last !in ".,;:!?'*_" else extra[kind] <= 0) break
        if (kind != -1) extra[kind]--
        end--
    }
    return value.substring(0, end)
}

private fun isMonth(word: String) =
    !(word.equals("may", true) || word.equals("mar", true) || word.equals("march", true)) || word[0].isUpperCase()

private fun monthOf(word: String) = "janfebmaraprmayjunjulaugsepoctnovdec".indexOf(word.take(3).lowercase()) / 3 + 1

private fun dateOf(year: Int, month: Int, day: Int): LocalDate? =
    if (year in 1900..2200) runCatching { LocalDate.of(year, month, day) }.getOrNull() else null

private fun timeOf(match: MatchResult): LocalTime? {
    val (hour12, minute12, half, hour24, minute24) = match.destructured
    if (hour24.isNotEmpty()) return LocalTime.of(hour24.toInt(), minute24.toInt())
    val hour = hour12.toInt()
    if (hour !in 1..12) return null
    return LocalTime.of(hour % 12 + if (half.equals("p", true)) 12 else 0, minute12.toIntOrNull() ?: 0)
}
