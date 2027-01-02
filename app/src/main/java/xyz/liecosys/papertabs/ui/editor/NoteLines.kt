// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.ui.text.TextRange
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.announceSplit
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.voice.VoicePlayer

internal fun NoteEditorViewModel.splitLongLine(clientKey: Long, newText: String) {
    val parts = LongText.split(newText)
    if (!fits(_uiState.value.lines + List(parts.size - 1) { EditableLine(clientKey = 0L) })) return
    val keys = parts.drop(1).map { allocateKey() }
    pushUndoSnapshot()
    _uiState.update { state ->
        val index = state.lines.indexOfFirst { it.clientKey == clientKey }
        if (index == -1) return@update state
        val line = state.lines[index]
        val added = keys.mapIndexed { i, key ->
            EditableLine(clientKey = key, text = parts[i + 1], lineType = line.lineType, isIndented = line.isIndented)
        }
        state.copy(
            lines = state.lines.subList(0, index) + line.copy(text = parts.first()) + added +
                state.lines.subList(index + 1, state.lines.size),
            pendingFocusKey = keys.last(),
            pendingFocusOffset = parts.last().length
        )
    }
    repository.announceSplit(parts)
    markDirty()
}

fun NoteEditorViewModel.focusLine(clientKey: Long, offset: Int) = _uiState.update {
    it.copy(pendingFocusKey = clientKey, pendingFocusOffset = offset)
}

fun NoteEditorViewModel.focusFirstLine() {
    _uiState.update { state ->
        val first = state.lines.firstOrNull { !it.isPicture } ?: return@update state
        state.copy(pendingFocusKey = first.clientKey, pendingFocusOffset = first.text.length)
    }
}

fun NoteEditorViewModel.lineText(clientKey: Long): String? = line(clientKey)?.text

internal fun NoteEditorViewModel.shown(): JoinResult? =
    _uiState.value.let { state -> state.pendingFocusKey?.let { JoinResult(state.lines, it, state.pendingFocusOffset) } }

internal fun NoteEditorViewModel.show(result: JoinResult) {
    if (!fits(result.lines)) return
    _uiState.update { state ->
        val rows = state.lines.associateBy { it.clientKey }
        state.copy(
            lines = result.lines.map { it.inRowOf(rows[it.clientKey]) },
            pendingFocusKey = result.focusKey,
            pendingFocusOffset = result.focusOffset
        )
    }
    markDirty()
}

internal fun NoteEditorViewModel.rewrite(clientKey: Long, change: (EditableLine) -> EditableLine) = _uiState.update { state ->
    state.copy(lines = state.lines.map { if (it.clientKey == clientKey) change(it) else it })
}

internal fun NoteEditorViewModel.putRows(clientKey: Long, rows: List<EditableLine>) = _uiState.update { state ->
    state.copy(
        lines = state.lines.flatMap { line ->
            if (line.clientKey == clientKey) rows.map { if (it.clientKey == clientKey) it.inRowOf(line) else it } else listOf(line)
        }
    )
}

internal fun NoteEditorViewModel.bringMarkBack(clientKey: Long): Boolean {
    val back = justMarked?.takeIf { it.key == clientKey }?.bringBack(_uiState.value.lines) ?: return false
    pushUndoSnapshot()
    show(back)
    return true
}

fun NoteEditorViewModel.appendLineAtEnd() {
    if (!canEdit) return
    if (_uiState.value.lines.size >= TextLimits.LINES) {
        fits(_uiState.value.lines + EditableLine(clientKey = 0L))
        return
    }
    val at = placeForNewLine(_uiState.value.lines, AppSettings.autoSortChecked.value)
    val waiting = _uiState.value.lines.getOrNull(at - 1)
        ?.takeIf { it.isEmpty && it.lineType == _uiState.value.lines.last().lineType }
    if (waiting != null) {
        _uiState.update { it.copy(pendingFocusKey = waiting.clientKey, pendingFocusOffset = waiting.text.length) }
        return
    }
    pushUndoSnapshot()
    _uiState.update { state ->
        val newKey = allocateKey()
        val newLine = EditableLine(
            clientKey = newKey,
            text = "",
            lineType = state.lines.lastOrNull()?.takeIf { !it.isPicture && !it.isHeading }?.lineType ?: NoteLineEntity.TYPE_TEXT,
            isChecked = false,
            isIndented = state.lines.getOrNull(at - 1)?.isIndented == true
        )
        state.copy(
            lines = state.lines.toMutableList().apply { add(at.coerceAtMost(size), newLine) },
            pendingFocusKey = newKey,
            pendingFocusOffset = 0
        )
    }
    markDirty()
}

fun NoteEditorViewModel.writeAtTheEnd() {
    val last = _uiState.value.lines.lastOrNull() ?: return
    if (!last.isPicture && (last.lineType == NoteLineEntity.TYPE_TEXT || last.text.isBlank())) {
        if (canEdit) _uiState.update { it.copy(pendingFocusKey = last.clientKey, pendingFocusOffset = last.text.length) }
    } else {
        appendLineAtEnd()
    }
}

fun NoteEditorViewModel.deleteLine(clientKey: Long): List<IndexedValue<EditableLine>> {
    if (!canEdit) return emptyList()
    val lines = _uiState.value.lines
    val at = lines.indexOfFirst { it.clientKey == clientKey }
    if (at == -1) return emptyList()
    if (!hadText && !lines[at].isEmpty) {
        hadText = true
        textAtOpening = EditorSnapshot(_uiState.value.title, _uiState.value.colorHex, lines)
    }
    pushUndoSnapshot()
    lines[at].picture?.let(Picture::read)?.takeIf { it.isVoice && it.blob == VoicePlayer.now.value?.blob }?.let { VoicePlayer.stop() }
    val rest = lines.toMutableList().apply { removeAt(at) }.ifEmpty { listOf(EditableLine(clientKey = allocateKey())) }
    val next = rest[(at - 1).coerceIn(rest.indices)].takeIf { !lines[at].isPicture && !it.isPicture }
    _uiState.update { it.copy(lines = rest, pendingFocusKey = next?.clientKey, pendingFocusOffset = next?.text?.length ?: 0) }
    markDirty()
    return listOf(IndexedValue(at, lines[at]))
}

fun NoteEditorViewModel.moveLine(clientKey: Long, by: Int) {
    val from = _uiState.value.lines.indexOfFirst { it.clientKey == clientKey }
    val lines = _uiState.value.lines
    if (from == -1 || from + by !in lines.indices) return
    val to = when {
        lines[from].isIndented -> from + by
        by < 0 -> lines.startOfGroup(from - 1)
        else -> lines.endOfGroup(from).let { next -> if (next > lines.lastIndex) return else lines.endOfGroup(next) - 1 }
    }
    beginLineDrag(clientKey)
    moveLineDuringDrag(from, to)
    endLineDrag(cancelled = false)
}

fun NoteEditorViewModel.canMoveIn(clientKey: Long): Boolean {
    val lines = _uiState.value.lines
    val at = lines.indexOfFirst { it.clientKey == clientKey }
    return at > 0 && !lines[at].isIndented && NoteLineEntity.isList(lines[at].lineType) && NoteLineEntity.isList(lines[at - 1].lineType)
}

fun NoteEditorViewModel.setIndented(clientKey: Long, isIndented: Boolean) {
    val line = _uiState.value.lines.firstOrNull { it.clientKey == clientKey } ?: return
    if (!canEdit || line.isIndented == isIndented || (isIndented && !canMoveIn(clientKey))) return
    pushUndoSnapshot()
    rewrite(clientKey) { it.copy(isIndented = isIndented) }
    flushSave()
}

fun NoteEditorViewModel.setLineType(clientKey: Long, nextType: String, chosen: TextRange? = null): Boolean {
    if (!canEdit) return false
    val line = _uiState.value.lines.firstOrNull { it.clientKey == clientKey } ?: return false
    if (line.lineType == nextType) return false
    val change = chosen?.let { changeRows(line, it.min, it.max, nextType, ::allocateKey) }
    val rows = change?.lines ?: rowsOf(line, nextType, ::allocateKey)
    if (!fits(_uiState.value.lines + rows.drop(1))) return false
    pushUndoSnapshot()
    putRows(clientKey, rows)
    if (change != null) focusLine(rows[change.focusIndex].clientKey, change.focusOffset)
    flushSave()
    return nextType == NoteLineEntity.TYPE_TEXT && plainNeighbours(_uiState.value.lines, clientKey) != null
}

fun NoteEditorViewModel.joinPlainLines(clientKey: Long) {
    if (!canEdit) return
    val range = plainNeighbours(_uiState.value.lines, clientKey) ?: return
    pushUndoSnapshot()
    _uiState.update { it.copy(lines = joinPlain(it.lines, range)) }
    flushSave()
}

fun NoteEditorViewModel.putLinesBack(removed: List<IndexedValue<EditableLine>>): Boolean {
    if (!canEdit) return false
    val there = _uiState.value.lines.mapTo(HashSet()) { it.clientKey }
    val missing = removed.filterNot { it.value.clientKey in there }
    if (missing.isEmpty()) return true
    pushUndoSnapshot()
    _uiState.update { state ->
        val lines = if (state.lines.all { it.isEmpty }) ArrayList() else state.lines.toMutableList()
        missing.forEach { (index, line) -> lines.add(index.coerceAtMost(lines.size), line) }
        if (lines.last().isPicture) lines += EditableLine(clientKey = allocateKey())
        state.copy(lines = lines)
    }
    flushSave()
    return true
}

fun NoteEditorViewModel.beginLineDrag(clientKey: Long? = null) {
    if (!canEdit || lineDragBase != null) return
    val state = _uiState.value
    if (!state.isLoaded || state.decryptionError || state.notFoundError) return
    lineDragBase = EditorSnapshot(state.title, state.colorHex, state.lines)
    lineDragKey = clientKey
}

fun NoteEditorViewModel.moveLineDuringDrag(fromIndex: Int, toIndex: Int) {
    if (!canEdit || fromIndex == toIndex) return
    _uiState.update { state ->
        val mutable = state.lines.toMutableList()
        if (fromIndex !in mutable.indices || toIndex !in mutable.indices) return@update state
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        state.copy(lines = mutable)
    }
}

fun NoteEditorViewModel.endLineDrag(cancelled: Boolean) {
    val base = lineDragBase ?: return
    lineDragBase = null
    val current = _uiState.value
    if (current.lines == base.lines) return
    if (cancelled) {
        _uiState.update { it.copy(lines = base.lines) }
        return
    }
    val moved = withItsRows(base.lines, current.lines, lineDragKey)
    if (moved != current.lines) _uiState.update { it.copy(lines = moved) }
    if (moved == base.lines) return
    undoStack.addLast(base)
    if (undoStack.size > UNDO_STEPS) undoStack.removeFirst()
    redoStack.clear()
    undoSteps.close()
    _uiState.update { it.copy(canUndo = true, canRedo = false) }
    markDirty()
}
