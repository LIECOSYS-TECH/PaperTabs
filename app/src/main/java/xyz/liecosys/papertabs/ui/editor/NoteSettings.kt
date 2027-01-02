// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.repository.Duplicate
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.duplicateNote
import xyz.liecosys.papertabs.data.repository.setDestruct
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.repository.setNoteFolder
import xyz.liecosys.papertabs.reminder.ReminderPlan

fun NoteEditorViewModel.selectColor(hex: String) {
    if (!canEdit || hex.equals(_uiState.value.colorHex, ignoreCase = true)) return
    pushUndoSnapshot()
    _uiState.update { it.copy(colorHex = hex) }
    flushSave()
}

internal fun NoteEditorViewModel.change(
    show: (NoteEditorUiState) -> NoteEditorUiState,
    undo: (NoteEditorUiState) -> NoteEditorUiState,
    onResult: (Boolean) -> Unit,
    write: suspend () -> Unit
) {
    if (!canEdit) return
    _uiState.update(show)
    repository.saves.begin()
    flushScope.launch {
        withContext(NonCancellable) {
            val worked = try {
                saveMutex.withLock {
                    persistHoldingLock()
                    runCatching { write() }.onFailure { _uiState.update(undo) }.isSuccess
                }
            } finally {
                repository.saves.end()
            }
            withContext(Dispatchers.Main) { onResult(worked) }
        }
    }
}

fun NoteEditorViewModel.togglePin(onResult: (Boolean, Boolean) -> Unit = { _, _ -> }) {
    val pinned = !_uiState.value.isPinned
    change(
        show = { it.copy(isPinned = pinned) },
        undo = { if (it.isPinned == pinned) it.copy(isPinned = !pinned) else it },
        onResult = { onResult(it, pinned) }
    ) { repository.setPinned(noteId, pinned) }
}

fun NoteEditorViewModel.moveToFolder(folderId: Long?, onResult: (Boolean) -> Unit = {}) {
    val before = _uiState.value.folderId
    change(
        show = { it.copy(folderId = folderId) },
        undo = { if (it.folderId == folderId) it.copy(folderId = before) else it },
        onResult = onResult
    ) { repository.setNoteFolder(noteId, folderId) }
}

fun NoteEditorViewModel.moveToNewFolder(name: String, onResult: (Boolean) -> Unit) {
    if (!canEdit || isMakingFolder) return
    isMakingFolder = true
    viewModelScope.launch {
        val folder = runCatching { repository.createFolder(name) }.also { isMakingFolder = false }.getOrElse {
            if (it is CancellationException) throw it
            null
        }
        if (folder == null) onResult(false) else moveToFolder(folder, onResult)
    }
}

fun NoteEditorViewModel.setLocked(locked: Boolean, onResult: (Boolean) -> Unit = {}) = change(
    show = { it.copy(isLocked = locked) },
    undo = { if (it.isLocked == locked) it.copy(isLocked = !locked) else it },
    onResult = onResult
) { repository.setLocked(noteId, locked) }

internal fun NoteEditorViewModel.lockAndHide(onResult: (Boolean) -> Unit) = setLocked(true) { worked ->
    if (worked) dropPlaintext()
    onResult(worked)
}

fun NoteEditorViewModel.setReminder(plan: ReminderPlan?, onResult: (Boolean) -> Unit = {}) {
    val before = _uiState.value
    change(
        show = {
            it.copy(
                reminderAt = plan?.at,
                reminderRepeat = plan?.repeat,
                reminderFirst = plan?.first,
                snoozeUntil = null
            )
        },
        undo = {
            if (it.reminderAt == plan?.at && it.reminderRepeat == plan?.repeat) {
                it.copy(
                    reminderAt = before.reminderAt,
                    reminderRepeat = before.reminderRepeat,
                    reminderFirst = before.reminderFirst,
                    snoozeUntil = before.snoozeUntil
                )
            } else {
                it
            }
        },
        onResult = onResult
    ) { repository.setReminderByUser(noteId, plan) }
}

fun NoteEditorViewModel.cancelSnooze(onResult: (Boolean) -> Unit = {}) {
    val before = _uiState.value.snoozeUntil
    change(
        show = { it.copy(snoozeUntil = null) },
        undo = { if (it.snoozeUntil == null) it.copy(snoozeUntil = before) else it },
        onResult = onResult
    ) { repository.cancelSnooze(noteId) }
}

fun NoteEditorViewModel.setDestruct(destructAt: Long?, notifyMinutes: Int?, onResult: (Boolean) -> Unit = {}) {
    val before = _uiState.value
    change(
        show = { it.copy(destructAt = destructAt, destructNotifyMinutes = notifyMinutes) },
        undo = {
            if (it.destructAt == destructAt && it.destructNotifyMinutes == notifyMinutes) {
                it.copy(destructAt = before.destructAt, destructNotifyMinutes = before.destructNotifyMinutes)
            } else {
                it
            }
        },
        onResult = onResult
    ) { repository.setDestruct(noteId, destructAt, notifyMinutes) }
}

fun NoteEditorViewModel.duplicateNote(onDuplicated: (Duplicate) -> Unit, onFailed: () -> Unit = {}) {
    if (!canEdit || isCopying) return
    isCopying = true
    viewModelScope.launch {
        val copy = runCatching {
            persistCurrentState()
            repository.duplicateNote(noteId)
        }.also { isCopying = false }.getOrElse {
            if (it is CancellationException) throw it
            null
        }
        if (copy != null) onDuplicated(copy) else onFailed()
    }
}
