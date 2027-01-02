// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.settings.AppSettings

private const val SORT_PAUSE_MS = 600L

internal fun NoteEditorViewModel.forgetTicks() {
    sorting?.cancel()
    ticked.clear()
}

private fun NoteEditorViewModel.sortSoon(clientKey: Long) {
    ticked += clientKey
    sorting?.cancel()
    sorting = viewModelScope.launch {
        do delay(SORT_PAUSE_MS) while (lineDragBase != null)
        sortTicked()
    }
}

fun NoteEditorViewModel.sortTicked() {
    if (ticked.isEmpty() || !canEdit) return
    val keys = ticked.toList()
    forgetTicks()
    var sorted = _uiState.value.lines
    val flipped = keys.groupingBy { it }.eachCount().filterValues { it % 2 == 1 }.keys
    fun List<EditableLine>.flip(isMeant: (Long) -> Boolean) =
        map { if (it.isChecklist && isMeant(it.clientKey)) it.copy(isChecked = !it.isChecked) else it }
    sorted = sorted.flip { it in flipped }
    keys.forEach { key -> sorted = sorter.afterToggle(sorted, sorted.flip { it == key }, key) }
    if (sorted.map { it.clientKey } == _uiState.value.lines.map { it.clientKey }) return
    _uiState.update { it.copy(lines = sorted) }
    flushSave()
}

fun NoteEditorViewModel.toggleLineChecked(clientKey: Long) {
    if (!canEdit) return
    pushUndoSnapshot()
    rewrite(clientKey) { if (it.isChecklist) it.copy(isChecked = !it.isChecked) else it }
    if (AppSettings.autoSortChecked.value) sortSoon(clientKey)
    flushSave()
}

fun NoteEditorViewModel.uncheckAllChecklistLines() {
    if (!canEdit) return
    pushUndoSnapshot()
    _uiState.update { state ->
        state.copy(
            lines = state.lines.map { line ->
                if (line.isChecklist && line.isChecked) line.copy(isChecked = false) else line
            }
        )
    }
    flushSave()
}

fun NoteEditorViewModel.clearCompletedChecklistLines(): List<IndexedValue<EditableLine>> {
    if (!canEdit) return emptyList()
    val removed = _uiState.value.lines.withIndex().filter { it.value.isChecklist && it.value.isChecked }
    if (removed.isEmpty()) return removed
    pushUndoSnapshot()
    val remaining = _uiState.value.lines.filterNot { it.isChecklist && it.isChecked }.ifEmpty {
        listOf(EditableLine(clientKey = allocateKey(), lineType = NoteLineEntity.TYPE_CHECKBOX))
    }
    _uiState.update { it.showing(remaining, withCursor = false) }
    flushSave()
    return removed
}
