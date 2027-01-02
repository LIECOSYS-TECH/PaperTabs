// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.os.SystemClock
import kotlinx.coroutines.flow.update
import xyz.liecosys.papertabs.data.pictures.Picture

internal fun NoteEditorViewModel.pushTyping(field: Long?, old: String, new: String) {
    justMarked = null
    if (undoSteps.startsStep(field, old, new, SystemClock.elapsedRealtime())) push()
}

internal fun NoteEditorViewModel.pushUndoSnapshot() {
    justMarked = null
    undoSteps.close()
    push()
}

private fun NoteEditorViewModel.push() {
    val state = _uiState.value
    if (!state.isLoaded || state.decryptionError || state.notFoundError) return
    val snap = EditorSnapshot(
        title = state.title,
        colorHex = state.colorHex,
        lines = state.lines
    )
    if (undoStack.lastOrNull() == snap) return
    holdPictures(state.lines)
    undoStack.addLast(snap)
    if (undoStack.size > UNDO_STEPS) undoStack.removeFirst()
    redoStack.clear()
    _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false) }
}

private fun NoteEditorViewModel.holdPictures(lines: List<EditableLine>) = lines.forEach { line ->
    line.picture?.let { heldTexts.getOrPut(it) { Picture.read(it)?.blob.orEmpty() } }?.let(holder.blobs::add)
}

fun NoteEditorViewModel.undo(withCursor: Boolean = false) = travel(undoStack, redoStack, withCursor)

fun NoteEditorViewModel.redo(withCursor: Boolean = false) = travel(redoStack, undoStack, withCursor)

private fun NoteEditorViewModel.travel(from: ArrayDeque<EditorSnapshot>, to: ArrayDeque<EditorSnapshot>, withCursor: Boolean) {
    if (!canEdit) return
    val next = from.removeLastOrNull() ?: return
    carry.clear()
    forgetTicks()
    justMarked = null
    val cur = _uiState.value
    holdPictures(cur.lines)
    to.addLast(EditorSnapshot(cur.title, cur.colorHex, cur.lines))
    undoSteps.close()
    _uiState.update {
        it.copy(
            title = next.title,
            colorHex = next.colorHex,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty()
        ).showing(next.lines, withCursor, isTitleNew = it.title != next.title)
    }
    markDirty()
}

internal fun NoteEditorUiState.showing(
    next: List<EditableLine>,
    withCursor: Boolean,
    isTitleNew: Boolean = false
): NoteEditorUiState {
    val spot = changedSpot(lines, next)
    return copy(
        lines = next,
        pendingFocusKey = spot?.key?.takeIf { withCursor },
        pendingFocusOffset = spot?.offset ?: 0,
        shownChange = if (spot != null || isTitleNew) ShownChange(spot?.key) else shownChange
    )
}

fun NoteEditorViewModel.keepCursor(key: Long?, offset: Int) {
    cursor = CursorPlace(key, _uiState.value.lines.indexOfFirst { it.clientKey == key }, offset, loads)
}

fun NoteEditorViewModel.forgetCursor() {
    cursor = null
    clearPendingFocus()
}

internal fun NoteEditorViewModel.putCursorBack(): Boolean {
    val place = cursor ?: return false
    if (!canEdit) return false
    cursor = null
    if (place.key == null) return true
    val lines = _uiState.value.lines
    val line = lines.firstOrNull { it.clientKey == place.key }
    val near = line ?: lines.getOrNull(if (place.load != loads) place.index else (place.index - 1).coerceAtLeast(0)) ?: return false
    val offset = if (line == null && place.load == loads) near.text.length else place.offset.coerceAtMost(near.text.length)
    _uiState.update { it.copy(pendingFocusKey = near.clientKey, pendingFocusOffset = offset) }
    return false
}
