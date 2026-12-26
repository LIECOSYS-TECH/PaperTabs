// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import java.text.Normalizer
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.cleanText
import xyz.liecosys.papertabs.data.cutTo
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.numberLines

internal enum class NoteText { Markdown, Plain, Message }

internal class ParsedNote(val title: String, val lines: List<MarkedLine>, val isCut: Boolean)

private const val FILE_NAME_CHARS = 48
private const val NOTE_FILE = "papertabs-note"
private val NAMELESS_FILE = Regex("""^(papertabs-note.*|PaperTab_\d+)$""")
private val COPY_NUMBER = Regex(""" \(\d+\)$""")
private val UNSAFE_IN_NAMES = Regex("""[^\p{L}\p{M}\p{N}._ -]""")
private val WINDOWS_NAMES = Regex("""^(con|prn|aux|nul|com\d|lpt\d)(\..*)?$""", RegexOption.IGNORE_CASE)

private val NEEDS_SLASH = Regex("""^(\s*)(\\*(?:#{1,6}|[-*•☑✓☐])\s)""")
private val HAS_SLASH = Regex("""^(\s*)\\(\\*(?:#{1,6}|[-*•☑✓☐])\s)""")
private val NUMBER_NEEDS_SLASH = Regex("""^(\s*\d{1,6})(\\*\.\s)""")
private val NUMBER_HAS_SLASH = Regex("""^(\s*\d{1,6})\\(\\*\.\s)""")
private val BOX_NEEDS_SLASH = Regex("""^(\\*\[[ xX]] )""")
private val BOX_HAS_SLASH = Regex("""^\\(\\*\[[ xX]] )""")

internal fun parseMarkedRows(rows: List<String>): List<MarkedLine?> {
    var count = 0
    return rows.map { raw ->
        if (raw.isBlank()) return@map null
        val mark = parseMarkedLine(raw)
        if (mark?.lineType != NoteLineEntity.TYPE_NUMBER) {
            count = 0
            return@map mark
        }
        val number = raw.trimStart().substringBefore('.').toInt()
        val continues = number == 1 || (count > 0 && number == count + 1)
        count = if (!continues) 0 else if (mark.text.isBlank()) number - 1 else number
        mark.takeIf { continues }
    }
}

private fun protect(row: String): String {
    val slashed = NEEDS_SLASH.replace(row, "$1\\\\$2")
    return if (slashed != row) slashed else NUMBER_NEEDS_SLASH.replace(row, "$1\\\\$2")
}

private fun unprotect(row: String): String {
    val plain = HAS_SLASH.replace(row, "$1$2")
    return if (plain != row) plain else NUMBER_HAS_SLASH.replace(row, "$1$2")
}

internal fun writeNote(title: String, lines: List<MarkedLine>, style: NoteText): String {
    val isMessage = style == NoteText.Message
    val bullet = if (style == NoteText.Markdown) "- " else "• "
    val out = StringBuilder()
    val name = title.trim()
    if (name.isNotEmpty()) {
        if (style == NoteText.Markdown) out.append("# ")
        out.append(name).append("\n\n")
    }
    val numbers = numberLines(lines, { it.lineType }, { it.text })
    val (ticked, open) = if (style == NoteText.Markdown) "- [x] " to "- [ ] " else "\u2611 " to "\u2610 "
    lines.forEachIndexed { at, line ->
        if (isMessage && line.text.isBlank()) return@forEachIndexed
        if (line.lineType == NoteLineEntity.TYPE_PICTURE) {
            out.append("![Picture](<").append(line.text).append(">)\n")
            return@forEachIndexed
        }
        val mark = when (line.lineType) {
            NoteLineEntity.TYPE_CHECKBOX -> if (line.isChecked) ticked else open
            NoteLineEntity.TYPE_BULLET -> bullet
            NoteLineEntity.TYPE_NUMBER -> "${numbers[at]}. "
            else -> ""
        }
        val rows = line.text.split('\n')
        rows.forEachIndexed { index, row ->
            out.append(
                when {
                    index == 0 && mark == "- " -> mark + BOX_NEEDS_SLASH.replace(row, "\\\\$1")
                    index == 0 && mark.isNotEmpty() -> mark + row
                    isMessage -> row
                    else -> protect(row)
                }
            ).append('\n')
        }
    }
    return if (isMessage) out.toString().trim() else out.toString()
}

internal fun parseNote(fileName: String, content: String): ParsedNote {
    val rows = cleanText(content).split('\n').toMutableList()
    if (rows.size > 1 && rows.last().isEmpty()) rows.removeAt(rows.lastIndex)
    val fileTitle = cleanText(fileName).substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
        .replace(COPY_NUMBER, "")
    val first = rows.first()
    val isHeading = first.trimStart().startsWith("# ")
    val isNamedLikeFile = first.isNotBlank() && rows.getOrNull(1)?.isEmpty() == true && safeFileName(first, "") == fileTitle
    val title = when {
        isHeading -> first.trimStart().removePrefix("# ")
        isNamedLikeFile -> first
        NAMELESS_FILE.matches(fileTitle) -> ""
        else -> fileTitle.replace('_', ' ').replace('-', ' ')
    }
    if (isHeading || isNamedLikeFile) {
        rows.removeAt(0)
        if (rows.firstOrNull()?.isEmpty() == true) rows.removeAt(0)
    }
    val kept = rows.take(TextLimits.FILE_LINES)
    val marks = parseMarkedRows(kept)
    val lines = kept.flatMapIndexed { index, row ->
        val mark = marks[index] ?: MarkedLine(NoteLineEntity.TYPE_TEXT, unprotect(row))
        val text = if (mark.lineType == NoteLineEntity.TYPE_BULLET) BOX_HAS_SLASH.replace(mark.text, "$1") else mark.text
        LongText.split(text).map { mark.copy(text = it) }
    }
    return ParsedNote(title.trim().cutTo(TextLimits.TITLE), lines, rows.size > kept.size)
}

internal fun safeFileName(name: String, fallback: String): String {
    val safe = UNSAFE_IN_NAMES.replace(Normalizer.normalize(name, Normalizer.Form.NFC), "_")
        .trim()
        .cutTo(FILE_NAME_CHARS)
        .trimEnd('.', ' ')
    return when {
        safe.isBlank() -> fallback
        WINDOWS_NAMES.matches(safe) -> "_$safe"
        else -> safe
    }
}

internal fun noteFileName(title: String, noteId: Long): String = safeFileName(title, "$NOTE_FILE-$noteId")
