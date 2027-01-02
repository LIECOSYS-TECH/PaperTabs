// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

object TextLimits {
    const val TITLE = 2_000
    const val LINE = LongText.MAX_LINE_CHARS
    const val LINES = 50_000
    const val FOLDER = 200
    const val SUBJECT = 500
    const val SHARED_CHARS = 200_000
    const val SHARED_LINES = 500
    const val FILE_LINES = 5_000
    const val FILES = 20
    const val MESSAGE_CHARS = 100_000
}

fun String.cutTo(max: Int): String = when {
    length <= max -> this
    max > 0 && this[max - 1].isHighSurrogate() -> substring(0, max - 1)
    else -> substring(0, max)
}

private const val BLACK_FLAG = 0x1F3F4
private val TAGS = 0xE0000..0xE007F

fun cleanText(raw: String): String {
    val out = StringBuilder(raw.length)
    var isInFlag = false
    var i = if (raw.startsWith('\uFEFF')) 1 else 0
    while (i < raw.length) {
        val code = raw.codePointAt(i)
        val size = Character.charCount(code)
        when {
            code == '\r'.code -> if (raw.getOrNull(i + 1) != '\n') out.append('\n')
            code == 0x2028 || code == 0x2029 -> out.append('\n')
            code in TAGS -> if (isInFlag) out.appendCodePoint(code)
            isUnwanted(code) -> Unit
            else -> out.appendCodePoint(code)
        }
        isInFlag = code == BLACK_FLAG || (isInFlag && code in TAGS)
        i += size
    }
    return out.toString()
}

fun cleanLine(raw: String, max: Int): String = cleanText(raw).replace('\n', ' ').cutTo(max)

private fun isUnwanted(code: Int): Boolean =
    (code < 0x20 && code != '\n'.code && code != '\t'.code) ||
        code in 0x7F..0x9F ||
        code == 0x200B || code == 0x2060 ||
        code in 0x202A..0x202E || code in 0x2066..0x2069 ||
        code in 0xFFF9..0xFFFB ||
        code in 0xD800..0xDFFF
