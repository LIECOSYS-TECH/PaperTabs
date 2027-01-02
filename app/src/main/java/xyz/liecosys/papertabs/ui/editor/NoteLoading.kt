// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.selfDestruct
import xyz.liecosys.papertabs.data.repository.wasBurned

internal suspend fun NoteEditorViewModel.follow(row: NoteEntity?) {
    val state = _uiState.value
    if (isOver || (!state.isLoaded && !state.requiresUnlock)) return
    when {
        row == null && !repository.wasBurned(noteId) &&
            (state.destructAt ?: Long.MAX_VALUE) > System.currentTimeMillis() -> forget { it.copy(notFoundError = true) }
        row == null || row.hasExpired() -> close(NoteClosed.SelfDestructed)
        row.deletedAt != null -> close(NoteClosed.InTrash)
        else -> takeOutsideChanges()
    }
}

fun NoteEditorViewModel.closeIfExpired() {
    val at = _uiState.value.destructAt ?: return
    if (isOver || at > System.currentTimeMillis()) return
    close(NoteClosed.SelfDestructed)
    flushScope.launch { runCatching { repository.selfDestruct(noteId) } }
}

internal fun NoteEditorViewModel.close(reason: NoteClosed) = forget { it.copy(closed = reason) }

private fun NoteEditorViewModel.forget(mark: (NoteEditorUiState) -> NoteEditorUiState) {
    isDeleted = true
    _uiState.update {
        mark(NoteEditorUiState(noteId = noteId, colorHex = it.colorHex, isLocked = it.isLocked, isLoaded = true))
    }
    viewModelScope.launch(Dispatchers.Main.immediate) {
        undoStack.clear()
        redoStack.clear()
        lineDragBase = null
        lastPersistedContent = null
        savedNote = null
        textAtOpening = null
        runWaiting(false)
    }
}

internal suspend fun NoteEditorViewModel.takeOutsideChanges() {
    val before = savedRow ?: return
    val row = repository.getNoteRow(noteId) ?: return
    if (row == before) return
    savedRow = row
    _uiState.update {
        it.copy(
            folderId = if (row.folderId == before.folderId) it.folderId else row.folderId,
            isPinned = if (row.isPinned == before.isPinned) it.isPinned else row.isPinned,
            isLocked = if (row.isLocked == before.isLocked) it.isLocked else row.isLocked,
            reminderAt = if (row.reminderAt == before.reminderAt) it.reminderAt else row.reminderAt,
            reminderRepeat = if (row.reminderRepeat == before.reminderRepeat) it.reminderRepeat else row.reminderRepeat,
            reminderFirst = if (row.reminderLocalTime == before.reminderLocalTime) it.reminderFirst else row.firstReminder,
            snoozeUntil = if (row.snoozeUntil == before.snoozeUntil) it.snoozeUntil else row.snoozeUntil,
            destructAt = if (row.destructAt == before.destructAt) it.destructAt else row.destructAt,
            destructNotifyMinutes = if (row.destructNotifyMinutes == before.destructNotifyMinutes) {
                it.destructNotifyMinutes
            } else {
                row.destructNotifyMinutes
            }
        )
    }
    val old = savedNote ?: return
    if (row.updatedAt == before.updatedAt && row.colorHex == before.colorHex) return
    val stored = repository.getNoteWithLines(noteId) ?: return
    if (stored.hasDecryptError || stored.isSealed) return
    val now = stored.toSavedNote()
    savedNote = now
    if (now == old) return
    val keys = HashMap<Long, Long>()
    val keyFor = { id: Long -> keys.getOrPut(id) { allocateKey() } }
    withContext(Dispatchers.Main.immediate) {
        val rows = _uiState.value.lines.associateBy { it.clientKey }
        fun update(snapshot: EditorSnapshot) = snapshot.copy(
            title = merged(snapshot.title, old.title, now.title),
            colorHex = merged(snapshot.colorHex, old.colorHex, now.colorHex),
            lines = mergeLines(
                snapshot.lines.map { it.inRowOf(rows[it.clientKey]) },
                old,
                now,
                keyFor
            )
        )
        listOf(undoStack, redoStack).forEach { stack ->
            val updated = stack.map(::update)
            stack.clear()
            stack.addAll(updated)
        }
        lineDragBase = lineDragBase?.let(::update)
        _uiState.update {
            it.copy(
                title = merged(it.title, old.title, now.title),
                colorHex = merged(it.colorHex, old.colorHex, now.colorHex),
                lines = mergeLines(it.lines, old, now, keyFor),
                updatedAt = row.updatedAt
            )
        }
    }
    lastPersistedContent = PersistedContentSnapshot(
        now.title,
        now.colorHex,
        now.lines.map { PersistedLineSnapshot(it.text, it.lineType, it.isChecked, it.picture, it.isIndented) }
    )
}

internal suspend fun NoteEditorViewModel.load(verified: Boolean) = withContext(Dispatchers.Default) {
    val hidesBefore = hideCount
    val row = runCatching { repository.getNoteRow(noteId) }.getOrNull()
    val loaded = runCatching { repository.getNoteWithLines(noteId) }.getOrNull()
    if (loaded != null && loaded.note.isLocked && (hideCount != hidesBefore || (loaded.isSealed && !verified))) {
        _uiState.value = NoteEditorUiState(
            noteId = loaded.note.id,
            colorHex = loaded.note.colorHex,
            isLocked = true,
            destructAt = loaded.note.destructAt,
            requiresUnlock = true
        )
    } else if (loaded != null) {
        val sorted = if (loaded.isDamaged) emptyList() else loaded.sortedLines()
        val editableLines = if (sorted.isEmpty()) {
            listOf(EditableLine(clientKey = allocateKey()))
        } else {
            sorted.map { it.toEditableLine(shownFirst[it.id].takeIf { loads == 0 } ?: allocateKey()) }.let { lines ->
                if (loaded.hasDecryptError) lines else splitOldListLines(lines, ::allocateKey)
            }
        }
        if (openedAt == 0L) openedAt = loaded.note.updatedAt
        _uiState.value = NoteEditorUiState(
            noteId = loaded.note.id,
            title = if (loaded.isDamaged) "" else loaded.note.title,
            colorHex = loaded.note.colorHex,
            folderId = loaded.note.folderId,
            isPinned = loaded.note.isPinned,
            isLocked = loaded.note.isLocked,
            reminderAt = loaded.note.reminderAt,
            reminderRepeat = loaded.note.reminderRepeat,
            reminderFirst = loaded.note.firstReminder,
            snoozeUntil = loaded.note.snoozeUntil,
            destructAt = loaded.note.destructAt,
            destructNotifyMinutes = loaded.note.destructNotifyMinutes,
            createdAt = loaded.note.createdAt,
            updatedAt = loaded.note.updatedAt,
            lines = editableLines,
            isLoaded = true,
            decryptionError = loaded.hasDecryptError,
            isDamaged = loaded.isDamaged
        )
        loads++
        savedRow = row
        if (!loaded.hasDecryptError) {
            if (loaded.note.title.isNotBlank() || editableLines.any { !it.isEmpty }) {
                hadText = true
                textAtOpening = EditorSnapshot(loaded.note.title, loaded.note.colorHex, editableLines)
            }
            savedNote = loaded.toSavedNote()
            lastPersistedContent = computeContentSnapshot(
                loaded.note.title,
                loaded.note.colorHex,
                editableLines
            )
        }
    } else {
        _uiState.value = NoteEditorUiState(
            noteId = noteId,
            isLoaded = true,
            notFoundError = true
        )
    }
}

internal fun NoteEditorViewModel.dropPlaintext(): Boolean {
    hideCount++
    val state = _uiState.value
    if (state.requiresUnlock) return true
    if (!state.isLocked || !canEdit) return false
    draftSketch(isHiding = true)
    sketching = null
    retouch = null
    _uiState.update { it.copy(requiresUnlock = true) }
    repository.saves.begin()
    flushScope.launch {
        try {
            withContext(NonCancellable) {
                saveMutex.withLock {
                    if (!persistHoldingLock()) return@withLock
                    withContext(Dispatchers.Main) {
                        undoStack.clear()
                        redoStack.clear()
                        lineDragBase = null
                        lastPersistedContent = null
                        savedNote = null
                        textAtOpening = null
                        _uiState.update {
                            it.copy(
                                title = "",
                                lines = emptyList(),
                                isLoaded = false,
                                pendingFocusKey = null,
                                canUndo = false,
                                canRedo = false
                            )
                        }
                    }
                }
            }
        } finally {
            repository.saves.end()
        }
    }
    return true
}

fun NoteEditorViewModel.reveal() {
    viewModelScope.launch {
        saveMutex.withLock {
            val state = _uiState.value
            if (!state.requiresUnlock) return@withLock
            if (state.isLoaded) {
                _uiState.update { it.copy(requiresUnlock = false) }
            } else {
                load(verified = true)
            }
        }
        markDirty()
        if (!_uiState.value.requiresUnlock) runWaiting(canEdit)
    }
}

fun NoteEditorViewModel.whenReadable(action: (Boolean) -> Unit) {
    if (_uiState.value.requiresUnlock || !_uiState.value.isLoaded) waitingForText.addLast(action) else action(canEdit)
}

internal fun NoteEditorViewModel.runWaiting(readable: Boolean) {
    while (true) {
        val action = waitingForText.removeFirstOrNull() ?: return
        action(readable)
    }
}

fun NoteEditorViewModel.tryAgain() {
    viewModelScope.launch {
        saveMutex.withLock {
            val state = _uiState.value
            if (state.decryptionError && !isOver) load(verified = true)
        }
    }
}
