// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.newUuid
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.NoteGoneException
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.gotSomethingNew
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.repository.permanentlyDelete
import xyz.liecosys.papertabs.data.security.LockedKeyException
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.ui.components.plainError

internal fun NoteEditorViewModel.computeContentSnapshot(
    title: String,
    colorHex: String,
    lines: List<EditableLine>
): PersistedContentSnapshot = PersistedContentSnapshot(
    title = title,
    colorHex = colorHex,
    lines = lines.map { PersistedLineSnapshot(it.text, it.lineType, it.isChecked, it.picture, it.isIndented) }
)

fun NoteEditorViewModel.wouldLoseEdits(): Boolean {
    val state = _uiState.value
    if (!state.isLoaded || !state.isLocked || isOver || state.decryptionError) return false
    if (state.saveNeedsUnlock) return true
    return !LockedNoteVault.isUnsealed() &&
        computeContentSnapshot(state.title, state.colorHex, state.lines) != lastPersistedContent
}

fun NoteEditorViewModel.unlockAndSave() {
    if (_uiState.value.requiresUnlock) reveal() else flushSave()
}

fun NoteEditorViewModel.discardEdits() {
    isDeleted = true
}

fun NoteEditorViewModel.flushSave() {
    if (!canEdit) return
    repository.saves.begin()
    flushScope.launch {
        try {
            withContext(NonCancellable) {
                persistCurrentState()
            }
        } finally {
            repository.saves.end()
        }
    }
}

fun NoteEditorViewModel.saveThen(onDone: (Boolean) -> Unit) {
    repository.saves.begin()
    flushScope.launch {
        val worked = try {
            withContext(NonCancellable) { saveMutex.withLock { persistHoldingLock() } }
        } finally {
            repository.saves.end()
        }
        withContext(Dispatchers.Main) { onDone(worked) }
    }
}

fun NoteEditorViewModel.keep() {
    if (isBlank) return
    sortTicked()
    flushSave()
}

fun NoteEditorViewModel.lastEdit(): Long? {
    val state = _uiState.value
    if (!state.isLoaded) return null
    val content = computeContentSnapshot(state.title, "", state.lines)
    val isWaiting = lastPersistedContent?.let { it.copy(colorHex = "") != content } == true
    return if (isWaiting) System.currentTimeMillis() else state.updatedAt.takeIf { it > openedAt }
}

fun NoteEditorViewModel.leave(): NoteLeft {
    sortTicked()
    val state = _uiState.value
    val holdsRecording = VoiceRecorder.live.value?.noteId == noteId
    if (canEdit && isBlank && !holdsRecording && state.reminderAt == null && state.destructAt == null) {
        if (arriving > 0) {
            wasLeftBlank = !hadText
            flushSave()
            return NoteLeft.Kept
        }
        return if (hadText) trash(bringTextBack = true) else remove(keepsNew = true)
    }
    flushSave()
    return NoteLeft.Kept
}

fun NoteEditorViewModel.deleteNote(): NoteLeft? {
    if (isOver) return null
    val state = _uiState.value
    val isUntouched = canEdit && isBlank && !hadText && state.reminderAt == null && state.destructAt == null
    return if (isUntouched || state.isDamaged) remove() else trash(bringTextBack = canEdit && isBlank)
}

private fun NoteEditorViewModel.remove(keepsNew: Boolean = false): NoteLeft {
    isDeleted = true
    val known = savedNote?.lines.orEmpty().mapNotNullTo(HashSet()) { it.picture?.let(Picture::read)?.blob }
    repository.saves.begin()
    flushScope.launch {
        try {
            runCatching { if (!keepsNew || !repository.gotSomethingNew(noteId, known)) repository.permanentlyDelete(noteId) }
        } finally {
            repository.saves.end()
        }
    }
    return NoteLeft.Removed
}

private fun NoteEditorViewModel.trash(bringTextBack: Boolean): NoteLeft {
    isLeaving = true
    repository.saves.begin()
    val written = flushScope.async {
        try {
            saveMutex.withLock {
                val before = textAtOpening
                if (bringTextBack && before != null) {
                    _uiState.update { it.copy(title = before.title, colorHex = before.colorHex, lines = before.lines) }
                }
                persistHoldingLock()
                isDeleted = true
                runCatching { repository.moveToTrash(noteId) }.isSuccess
            }
        } finally {
            repository.saves.end()
        }
    }
    return NoteLeft.Trashed(noteId, written, textAtOpening?.title.takeIf { bringTextBack } ?: _uiState.value.title)
}

private suspend fun <T> NoteEditorViewModel.tracked(block: suspend () -> T): T {
    repository.saves.begin()
    try {
        return block()
    } finally {
        repository.saves.end()
    }
}

internal suspend fun NoteEditorViewModel.persistCurrentState() {
    withContext(Dispatchers.Default) {
        tracked { saveMutex.withLock { persistHoldingLock() } }
    }
}

internal suspend fun NoteEditorViewModel.persistHoldingLock(): Boolean {
    if (_uiState.value.isLoaded && !isOver) runCatching { takeOutsideChanges() }
    val state = _uiState.value
    if (!state.isLoaded || state.decryptionError || state.notFoundError || isDeleted) return false
    val snapshot = computeContentSnapshot(state.title, state.colorHex, state.lines)
    if (snapshot == lastPersistedContent) {
        if (state.saveNeedsUnlock) _uiState.update { it.copy(saveNeedsUnlock = false) }
        return true
    }

    val uuids = state.lines.associate { it.clientKey to (it.uuid ?: newUuid()) }
    val entities = state.lines.mapIndexed { index, line ->
        NoteLineEntity(
            id = line.dbId,
            noteId = state.noteId,
            text = line.text,
            isChecklist = line.isChecklist,
            isChecked = line.isChecked,
            lineOrder = index,
            lineType = line.lineType,
            uuid = uuids[line.clientKey],
            picture = line.picture,
            isIndented = line.isIndented
        )
    }
    val savedAt = System.currentTimeMillis()
    var hasUnseen = false
    return runCatching {
        repository.saveNote(
            noteId = state.noteId,
            title = state.title,
            colorHex = state.colorHex,
            lines = entities,
            updatedAt = savedAt,
            seen = savedNote?.lines?.map { NoteRepository.SeenLine(it.id, it.text, it.isChecked, it.picture) },
            onUnseen = { hasUnseen = true }
        )
    }.onSuccess { persistedIds ->
        val editedAt = repository.lastEditOf(noteId) ?: savedAt
        lastPersistedContent = snapshot
        if (!hasUnseen) savedRow = savedRow?.copy(updatedAt = editedAt, colorHex = state.colorHex)
        savedNote = if (persistedIds.size == state.lines.size) {
            SavedNote(
                state.title,
                state.colorHex,
                state.lines.mapIndexed { index, line ->
                    SavedLine(
                        persistedIds[index], line.text, line.lineType, line.isChecked, uuids[line.clientKey], line.picture, line.isIndented
                    )
                }
            )
        } else {
            repository.getNoteWithLines(noteId)?.toSavedNote()
        }
        val newIds = HashMap<Long, Long>()
        if (persistedIds.size == state.lines.size) {
            state.lines.forEachIndexed { index, line ->
                val id = persistedIds[index]
                if (id > 0L && id != line.dbId) newIds[line.clientKey] = id
            }
        }
        _uiState.update { cur ->
            val updatedLines = if (newIds.isEmpty() && cur.lines.all { it.uuid != null }) {
                cur.lines
            } else {
                cur.lines.map { line -> line.copy(dbId = newIds[line.clientKey] ?: line.dbId, uuid = line.uuid ?: uuids[line.clientKey]) }
            }
            cur.copy(
                lines = updatedLines,
                updatedAt = editedAt,
                saveError = null,
                saveNeedsUnlock = false
            )
        }
    }.onFailure { err ->
        if (err is CancellationException) throw err
        if (err is NoteGoneException) return@onFailure
        _uiState.update { cur ->
            if (err is LockedKeyException) {
                cur.copy(saveNeedsUnlock = true, saveError = null)
            } else {
                cur.copy(saveError = plainError(repository::text, err, R.string.save_failed))
            }
        }
    }.isSuccess
}
