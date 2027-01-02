// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.local.NoteLineEntity

internal data class SplitResult(val lines: List<EditableLine>, val focusIndex: Int, val focusOffset: Int)

internal data class JoinResult(val lines: List<EditableLine>, val focusKey: Long, val focusOffset: Int)

internal data class MarkedLine(val lineType: String, val text: String, val isChecked: Boolean = false, val isIndented: Boolean = false)

internal data class CleanText(val text: String, val caret: Int)

private val NUMBER_MARK = Regex("""^\d{1,6}\.\s+""")
private val TICKED_MARKS = listOf("- [x] ", "* [x] ", "☑ ", "✓ ")
private val OPEN_MARKS = listOf("- [ ] ", "* [ ] ", "☐ ")
private val BULLET_MARKS = listOf("- ", "* ", "• ")

internal fun cleanBreaks(text: String, caret: Int = text.length): CleanText {
    if ('\r' !in text) return CleanText(text, caret)
    fun norm(s: String) = s.replace("\r\n", "\n").replace('\r', '\n')
    val at = caret.coerceIn(0, text.length)
    return CleanText(norm(text), norm(text.take(at)).length)
}

internal fun parseMarkedLine(raw: String): MarkedLine? {
    val trimmed = raw.trimStart()
    fun after(marks: List<String>) =
        marks.firstOrNull { trimmed.startsWith(it, ignoreCase = true) }?.let { trimmed.drop(it.length) }
    after(TICKED_MARKS)?.let { return MarkedLine(NoteLineEntity.TYPE_CHECKBOX, it, isChecked = true) }
    after(OPEN_MARKS)?.let { return MarkedLine(NoteLineEntity.TYPE_CHECKBOX, it) }
    after(BULLET_MARKS)?.let { return MarkedLine(NoteLineEntity.TYPE_BULLET, it) }
    return parseNumberedLine(trimmed)
}

private fun parseNumberedLine(trimmed: String): MarkedLine? =
    NUMBER_MARK.find(trimmed)?.let { MarkedLine(NoteLineEntity.TYPE_NUMBER, trimmed.drop(it.value.length)) }

internal fun splitListLine(
    line: EditableLine,
    newText: String,
    caret: Int,
    newKey: () -> Long
): SplitResult {
    val clean = cleanBreaks(newText, caret)
    val head = clean.text.take(clean.caret)
    val parts = clean.text.split('\n')
    val caretRow = head.count { it == '\n' }
    val caretCol = head.substringAfterLast('\n').length

    fun row(text: String, first: Boolean, ticked: Boolean) = EditableLine(
        clientKey = if (first) line.clientKey else newKey(),
        dbId = if (first) line.dbId else 0L,
        uuid = if (first) line.uuid else null,
        text = text,
        lineType = if (line.isHeading && !first) NoteLineEntity.TYPE_TEXT else line.lineType,
        isChecked = line.isChecked && ticked,
        isIndented = line.isIndented
    )

    if (parts.size <= 2) {
        val top = parts[0]
        val below = parts.getOrNull(1)
            ?: return SplitResult(listOf(row(top, first = true, ticked = true)), 0, caretCol)
        val bottom = if (caretRow == 1 && caretCol == 0) below.removePrefix(" ") else below
        val topBlank = top.isBlank()
        if (line.isHeading && topBlank) {
            val above = row(top, first = true, ticked = false).copy(lineType = NoteLineEntity.TYPE_TEXT)
            return SplitResult(listOf(above, row(bottom, first = false, ticked = false).copy(lineType = line.lineType)), caretRow, caretCol)
        }
        return SplitResult(
            listOf(
                row(top, first = true, ticked = !topBlank),
                row(bottom, first = false, ticked = topBlank || bottom.isNotBlank())
            ),
            caretRow,
            caretCol
        )
    }

    val kept = parts.indices.filter { parts[it].isNotBlank() }
    if (kept.isEmpty()) {
        return SplitResult(
            listOf(row("", first = true, ticked = false), row("", first = false, ticked = false)),
            1,
            0
        )
    }
    val before = kept.lastOrNull { it <= caretRow }
    val target = before ?: kept.first()
    val offset = when (before) {
        caretRow -> caretCol
        null -> 0
        else -> parts[target].length
    }
    return SplitResult(
        kept.mapIndexed { i, p -> row(parts[p], first = i == 0, ticked = i == 0) },
        kept.indexOf(target),
        offset
    )
}

internal fun placeForNewLine(lines: List<EditableLine>, sortsTicked: Boolean): Int {
    if (!sortsTicked || lines.lastOrNull()?.isChecklist != true) return lines.size
    val from = lines.indexOfLast { !it.isChecklist } + 1
    val lastOpen = (from..lines.lastIndex).lastOrNull { !lines[it].isChecked && !lines[it].isIndented } ?: return from
    return lines.endOfGroup(lastOpen)
}

internal fun List<EditableLine>.endOfGroup(at: Int): Int {
    var end = at + 1
    while (end < size && this[end].isIndented) end++
    return end
}

internal fun List<EditableLine>.startOfGroup(at: Int): Int {
    var start = at
    while (start > 0 && this[start].isIndented) start--
    return start
}

internal fun withItsRows(before: List<EditableLine>, now: List<EditableLine>, key: Long?): List<EditableLine> {
    val from = before.indexOfFirst { it.clientKey == key }
    if (from == -1 || before[from].isIndented || !NoteLineEntity.isList(before[from].lineType)) return now
    val below = before.subList(from + 1, before.endOfGroup(from)).mapTo(HashSet()) { it.clientKey }
    if (below.isEmpty()) return now
    val (rows, rest) = now.partition { it.clientKey in below }
    val at = rest.indexOfFirst { it.clientKey == key } + 1
    return rest.subList(0, at) + rows + rest.subList(at, rest.size)
}

internal fun backspaceAtStart(lines: List<EditableLine>, key: Long, movesOut: Boolean = true): JoinResult? {
    val index = lines.indexOfFirst { it.clientKey == key }
    if (index == -1) return null
    val line = lines[index]
    if (line.isPicture) return null
    if (movesOut && line.isIndented) {
        return JoinResult(lines.map { if (it.clientKey == key) it.copy(isIndented = false) else it }, key, 0)
    }
    if (index > 0 && lines[index - 1].isPicture) {
        if (line.text.isNotEmpty()) return null
        val land = lines.take(index).lastOrNull { !it.isPicture } ?: lines.drop(index + 1).firstOrNull { !it.isPicture } ?: return null
        return JoinResult(lines.filterNot { it.clientKey == key }, land.clientKey, land.text.length)
    }
    if (index > 0) {
        val above = lines[index - 1]
        val base = if (above.text.isBlank() && line.text.isNotBlank()) {
            above.copy(text = "", lineType = line.lineType, isChecked = line.isChecked, isIndented = line.isIndented)
        } else {
            above
        }
        if (base.text.length + line.text.length > LongText.MAX_LINE_CHARS) return null
        val joined = base.copy(text = base.text + line.text)
        val rest = lines.toMutableList()
        rest[index - 1] = joined
        rest.removeAt(index)
        return JoinResult(rest, joined.clientKey, base.text.length)
    }
    if (line.text.isEmpty() && lines.size > 1) {
        val land = lines.drop(1).firstOrNull { !it.isPicture } ?: return null
        return JoinResult(lines.drop(1), land.clientKey, 0)
    }
    if (line.lineType != NoteLineEntity.TYPE_TEXT) {
        val plain = line.copy(lineType = NoteLineEntity.TYPE_TEXT, isChecked = false)
        return JoinResult(listOf(plain) + lines.drop(1), key, 0)
    }
    return null
}

private class Inserted(
    val before: String,
    val rows: List<String>,
    val after: String,
    val startsNewRow: Boolean,
    val endsRow: Boolean
)

private fun pastedRows(old: String, new: String, caret: Int): Inserted? {
    if ('\n' !in new) return null
    val end = caret.coerceIn(0, new.length)
    val after = new.substring(end)
    if (!old.endsWith(after)) return null
    val room = minOf(old.length - after.length, end)
    var start = 0
    while (start < room && old[start] == new[start]) start++
    val inserted = new.substring(start, end)
    val lineStart = if (inserted.startsWith('\n')) start else new.lastIndexOf('\n', start - 1) + 1
    val mark = new.substring(lineStart, start)
    val from = if (mark.isNotEmpty() && parseMarkedLine(new.substring(lineStart, end).substringBefore('\n')) != null) lineStart else start
    val pasted = new.substring(from, end)
    val rows = pasted.split('\n').filter { it.isNotBlank() }
    if (rows.size < 2) return null
    return Inserted(new.substring(0, from), rows, after, pasted.startsWith('\n'), pasted.endsWith('\n'))
}

internal fun pasteIntoList(
    line: EditableLine,
    newText: String,
    caret: Int,
    newKey: () -> Long
): SplitResult? {
    val clean = cleanBreaks(newText, caret)
    val paste = pastedRows(line.text, clean.text, clean.caret) ?: return null
    val marked = parseMarkedRows(paste.rows)
    if (marked.all { it == null }) return null
    val rows = ArrayList<EditableLine>(paste.rows.size + 2)
    fun add(text: String, type: String, ticked: Boolean, isIndented: Boolean = line.isIndented) {
        val first = rows.isEmpty()
        val kept = if (type == NoteLineEntity.TYPE_HEADING && !first) NoteLineEntity.TYPE_TEXT else type
        rows += EditableLine(
            clientKey = if (first) line.clientKey else newKey(),
            dbId = if (first) line.dbId else 0L,
            uuid = if (first) line.uuid else null,
            text = text,
            lineType = kept,
            isChecked = ticked,
            isIndented = isIndented && NoteLineEntity.isList(kept)
        )
    }
    val hasBefore = paste.before.isNotBlank()
    val joinsFirst = hasBefore && !paste.startsNewRow
    if (hasBefore && paste.startsNewRow) add(paste.before, line.lineType, line.isChecked)
    paste.rows.forEachIndexed { i, raw ->
        val mark = marked[i]
        val text = mark?.text ?: raw
        val isBox = mark?.lineType == NoteLineEntity.TYPE_CHECKBOX
        if (i == 0 && joinsFirst) {
            add(paste.before + text, line.lineType, line.isChecked)
        } else {
            add(
                text,
                if (isBox) NoteLineEntity.TYPE_CHECKBOX else line.lineType,
                isBox && mark?.isChecked == true,
                line.isIndented || mark?.isIndented == true
            )
        }
    }
    val focus = rows.lastIndex
    val offset = rows[focus].text.length
    if (paste.endsRow && paste.after.isNotBlank()) {
        add(paste.after, line.lineType, false)
    } else {
        rows[focus] = rows[focus].let { it.copy(text = it.text + paste.after) }
    }
    return SplitResult(rows, focus, offset)
}

internal fun pasteIntoPlain(
    line: EditableLine,
    newText: String,
    caret: Int,
    newKey: () -> Long
): SplitResult? {
    val clean = cleanBreaks(newText, caret)
    val paste = pastedRows(line.text, clean.text, clean.caret) ?: return null
    val marked = parseMarkedRows(paste.rows).map { it ?: return null }
    val rows = ArrayList<EditableLine>(marked.size + 2)
    fun add(text: String, type: String, ticked: Boolean, isIndented: Boolean = false) {
        val first = rows.isEmpty()
        rows += EditableLine(
            clientKey = if (first) line.clientKey else newKey(),
            dbId = if (first) line.dbId else 0L,
            uuid = if (first) line.uuid else null,
            text = text,
            lineType = type,
            isChecked = ticked,
            isIndented = isIndented
        )
    }
    val before = paste.before.removeSuffix("\n")
    val after = paste.after.removePrefix("\n")
    if (before.isNotBlank()) add(before, NoteLineEntity.TYPE_TEXT, false)
    marked.forEach { add(it.text, it.lineType, it.isChecked, it.isIndented) }
    val focus = rows.lastIndex
    if (after.isNotBlank()) add(after, NoteLineEntity.TYPE_TEXT, false)
    return SplitResult(rows, focus, rows[focus].text.length)
}

internal fun shortened(result: SplitResult, newKey: () -> Long): SplitResult {
    if (result.lines.none { it.text.length > LongText.MAX_LINE_CHARS }) return result
    val out = ArrayList<EditableLine>(result.lines.size + 4)
    var focusIndex = -1
    var focusOffset = 0
    result.lines.forEachIndexed { index, line ->
        var left = result.focusOffset
        val parts = LongText.split(line.text)
        parts.forEachIndexed { i, part ->
            if (focusIndex == -1 && index == result.focusIndex) {
                if (left <= part.length || i == parts.lastIndex) {
                    focusIndex = out.size
                    focusOffset = left.coerceIn(0, part.length)
                }
                left -= part.length
            }
            out += if (i == 0) line.copy(text = part) else line.copy(clientKey = newKey(), dbId = 0L, uuid = null, text = part)
        }
    }
    return SplitResult(out, focusIndex, focusOffset)
}

private fun List<EditableLine>.with(index: Int, result: SplitResult) = JoinResult(
    lines = subList(0, index) + result.lines + subList(index + 1, size),
    focusKey = result.lines[result.focusIndex].clientKey,
    focusOffset = result.focusOffset
)

internal fun typeBreakInList(
    lines: List<EditableLine>,
    key: Long,
    newText: String,
    caret: Int,
    newKey: () -> Long
): JoinResult? {
    val index = lines.indexOfFirst { it.clientKey == key }
    if (index == -1) return null
    val line = lines[index]
    if (line.text.isBlank() && newText.isBlank()) {
        if (line.isIndented) return lines.with(index, SplitResult(listOf(line.copy(text = "", isIndented = false)), 0, 0))
        val plain = line.copy(text = "", lineType = NoteLineEntity.TYPE_TEXT, isChecked = false)
        return lines.with(index, SplitResult(listOf(plain), 0, 0))
    }
    val split = pasteIntoList(line, newText, caret, newKey) ?: splitListLine(line, newText, caret, newKey)
    val joinsRowsBelow = !line.isIndented && lines.getOrNull(index + 1)?.isIndented == true && split.lines.first().text.isNotBlank()
    val rows = if (!joinsRowsBelow) split.lines else split.lines.mapIndexed { at, row ->
        if (at > 0 && NoteLineEntity.isList(row.lineType)) row.copy(isIndented = true) else row
    }
    return lines.with(index, shortened(SplitResult(rows, split.focusIndex, split.focusOffset), newKey))
}

internal fun pasteMarkedRows(
    lines: List<EditableLine>,
    key: Long,
    newText: String,
    caret: Int,
    newKey: () -> Long
): JoinResult? {
    val index = lines.indexOfFirst { it.clientKey == key }
    if (index == -1) return null
    val result = pasteIntoPlain(lines[index], newText, caret, newKey) ?: return null
    return lines.with(index, shortened(result, newKey))
}

internal fun rowsOf(line: EditableLine, lineType: String, newKey: () -> Long): List<EditableLine> {
    val rows = cleanBreaks(line.text).text.split('\n').filter { it.isNotBlank() }.ifEmpty { listOf("") }
    return rows.mapIndexed { i, text ->
        line.copy(
            clientKey = if (i == 0) line.clientKey else newKey(),
            dbId = if (i == 0) line.dbId else 0L,
            uuid = if (i == 0) line.uuid else null,
            text = text,
            lineType = lineType,
            isChecked = line.isChecked && lineType == NoteLineEntity.TYPE_CHECKBOX,
            isIndented = line.isIndented && NoteLineEntity.isList(lineType)
        )
    }
}

internal fun changeRows(line: EditableLine, from: Int, to: Int, lineType: String, newKey: () -> Long): SplitResult {
    val text = line.text
    val start = text.lastIndexOf('\n', from.coerceIn(0, text.length) - 1) + 1
    val end = text.indexOf('\n', to.coerceIn(0, text.length)).let { if (it == -1) text.length else it }
    fun rest(part: String) = if (part.isBlank()) emptyList() else {
        listOf(line.copy(clientKey = newKey(), dbId = 0L, uuid = null, text = part))
    }
    val above = rest(text.substring(0, start).trimEnd('\n'))
    val changed = rowsOf(line.copy(text = text.substring(start, end)), lineType, newKey)
    val below = rest(text.substring(end).trimStart('\n'))
    val last = changed.last().text.length
    return SplitResult(
        above + changed + below,
        above.size + changed.lastIndex,
        if (changed.size == 1) (to - start).coerceIn(0, last) else last
    )
}

internal fun splitOldListLines(lines: List<EditableLine>, newKey: () -> Long): List<EditableLine> {
    if (lines.none { it.lineType != NoteLineEntity.TYPE_TEXT && '\n' in it.text }) return lines
    return lines.flatMap {
        if (it.lineType != NoteLineEntity.TYPE_TEXT && '\n' in it.text) rowsOf(it, it.lineType, newKey) else listOf(it)
    }
}

internal fun plainNeighbours(lines: List<EditableLine>, key: Long): IntRange? {
    val at = lines.indexOfFirst { it.clientKey == key }
    if (at == -1) return null
    fun isPlain(i: Int) = lines[i].lineType == NoteLineEntity.TYPE_TEXT && lines[i].text.isNotBlank()
    if (!isPlain(at)) return null
    var from = at
    var to = at
    while (from > 0 && isPlain(from - 1)) from--
    while (to < lines.lastIndex && isPlain(to + 1)) to++
    val length = (from..to).sumOf { lines[it].text.length + 1 }
    return if (from == to || length > LongText.MAX_LINE_CHARS) null else from..to
}

internal fun joinPlain(lines: List<EditableLine>, range: IntRange): List<EditableLine> {
    val joined = lines[range.first].copy(text = range.joinToString("\n") { lines[it].text })
    return lines.subList(0, range.first) + joined + lines.subList(range.last + 1, lines.size)
}

internal class TitlePaste(val title: String, val lines: List<EditableLine>)

internal fun pasteIntoTitle(newTitle: String, lines: List<EditableLine>, newKey: () -> Long): TitlePaste {
    val rows = cleanBreaks(newTitle).text.split('\n').filter { it.isNotBlank() }
    if (rows.size < 2) return TitlePaste(rows.firstOrNull().orEmpty(), lines)
    val marks = parseMarkedRows(rows.drop(1))
    val added = rows.drop(1).flatMapIndexed { index, raw ->
        val mark = marks[index]
        val line = EditableLine(
            clientKey = newKey(),
            text = mark?.text ?: raw,
            lineType = mark?.lineType ?: NoteLineEntity.TYPE_TEXT,
            isChecked = mark?.isChecked == true,
            isIndented = mark?.isIndented == true
        )
        shortened(SplitResult(listOf(line), 0, 0), newKey).lines
    }
    val rest = if (lines.size == 1 && lines[0].isEmpty) emptyList() else lines
    return TitlePaste(rows.first(), added + rest)
}

internal class EnterCarry(private val allocate: () -> Long) {
    private var source: Long? = null
    private var target = 0L
    private var base: List<EditableLine> = emptyList()
    private var insertAt: Int? = null
    private var endedList = false
    private val issued = ArrayList<Long>()
    private var used = 0

    private fun newKey(): Long {
        if (used == issued.size) issued += allocate()
        return issued[used++]
    }

    fun clear() {
        source = null
        base = emptyList()
        issued.clear()
        used = 0
    }

    fun carriesFrom(key: Long, isSettled: Boolean) = source == key && !(endedList && isSettled)

    fun start(lines: List<EditableLine>, key: Long, text: String, caret: Int): JoinResult? {
        clear()
        val result = typeBreakInList(lines, key, text, caret, ::newKey) ?: return null
        source = key
        target = key
        base = lines
        insertAt = null
        endedList = result.focusKey == key && result.lines.size == lines.size
        return result
    }

    fun more(shown: JoinResult, text: String, caret: Int, isSettled: Boolean): JoinResult? {
        val from = source ?: return null
        val sourceText = shown.lines.firstOrNull { it.clientKey == from }?.text ?: return null
        if (isSettled) {
            if (text.length < sourceText.length) return back(shown)
            base = shown.lines
            target = shown.focusKey
            insertAt = shown.focusOffset
            issued.clear()
        }
        used = 0
        val at = insertAt ?: return typed(text, caret)
        val settledText = base.firstOrNull { it.clientKey == from }?.text ?: return null
        if (!text.startsWith(settledText)) return shown
        val line = base.firstOrNull { it.clientKey == target } ?: return null
        val added = text.substring(settledText.length)
        val offset = at.coerceIn(0, line.text.length)
        return typed(line.text.substring(0, offset) + added + line.text.substring(offset), offset + added.length)
    }

    private fun typed(text: String, caret: Int): JoinResult? {
        val line = base.firstOrNull { it.clientKey == target } ?: return null
        if ('\n' in text && line.lineType != NoteLineEntity.TYPE_TEXT) {
            if (line.text.isBlank() && text.isNotBlank() && text.substringBefore('\n').isBlank()) {
                val rest = text.substringAfter('\n')
                val plain = if (line.isIndented) line.copy(text = rest, isIndented = false) else {
                    line.copy(text = rest, lineType = NoteLineEntity.TYPE_TEXT, isChecked = false)
                }
                return JoinResult(base.map { if (it.clientKey == target) plain else it }, target, rest.length)
            }
            return typeBreakInList(base, target, text, caret, ::newKey)
        }
        return JoinResult(base.map { if (it.clientKey == target) it.copy(text = text) else it }, target, caret)
    }

    fun back(shown: JoinResult): JoinResult? {
        val line = shown.lines.firstOrNull { it.clientKey == shown.focusKey } ?: return null
        val at = shown.focusOffset.coerceIn(0, line.text.length)
        if (at == 0) {
            clear()
            return backspaceAtStart(shown.lines, line.clientKey) ?: shown
        }
        val start = line.text.offsetByCodePoints(at, -1)
        val shorter = line.copy(text = line.text.removeRange(start, at))
        base = shown.lines.map { if (it.clientKey == line.clientKey) shorter else it }
        target = line.clientKey
        insertAt = start
        issued.clear()
        return JoinResult(base, target, start)
    }
}

internal class ChangedSpot(val key: Long, val offset: Int)

internal fun changedSpot(before: List<EditableLine>, after: List<EditableLine>): ChangedSpot? {
    fun isSame(a: EditableLine, b: EditableLine) =
        a.clientKey == b.clientKey && a.text == b.text && a.lineType == b.lineType && a.isChecked == b.isChecked && a.picture == b.picture &&
            a.isIndented == b.isIndented
    val shorter = minOf(before.size, after.size)
    var start = 0
    while (start < shorter && isSame(before[start], after[start])) start++
    if (start == before.size && start == after.size) return null
    var end = 0
    while (end < shorter - start && isSame(before[before.size - 1 - end], after[after.size - 1 - end])) end++
    if (start >= after.size - end) {
        val above = after.getOrNull((start - 1).coerceAtLeast(0)) ?: return null
        return ChangedSpot(above.clientKey, above.text.length)
    }
    val line = after[start]
    val old = before.firstOrNull { it.clientKey == line.clientKey }?.text ?: return ChangedSpot(line.clientKey, line.text.length)
    val head = old.commonPrefixWith(line.text).length
    val tail = old.drop(head).commonSuffixWith(line.text.drop(head)).length
    return ChangedSpot(line.clientKey, line.text.length - tail)
}
