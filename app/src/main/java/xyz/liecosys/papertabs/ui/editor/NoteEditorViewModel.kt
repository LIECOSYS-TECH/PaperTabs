// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class EditableLine(
    val clientKey: Long,
    val dbId: Long = 0L,
    val text: String = "",
    val lineType: String = NoteLineEntity.TYPE_TEXT,
    val isChecked: Boolean = false
) {
    val isChecklist: Boolean
        get() = lineType == NoteLineEntity.TYPE_CHECKBOX
}

private data class EditorSnapshot(
    val title: String,
    val colorHex: String,
    val lines: List<EditableLine>
)

private data class PersistedLineSnapshot(
    val text: String,
    val lineType: String,
    val isChecked: Boolean
)

private data class PersistedContentSnapshot(
    val title: String,
    val colorHex: String,
    val lines: List<PersistedLineSnapshot>
)

data class NoteEditorUiState(
    val noteId: Long = 0L,
    val title: String = "",
    val colorHex: String = PaperPalette.DefaultColorHex,
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val reminderAt: Long? = null,
    val reminderRepeat: String? = null,
    val destructAt: Long? = null,
    val destructNotifyMinutes: Int? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val lines: List<EditableLine> = emptyList(),
    val isLoaded: Boolean = false,
    val decryptionError: Boolean = false,
    val notFoundError: Boolean = false,
    val saveError: String? = null,
    val pendingFocusKey: Long? = null,
    val pendingFocusAtEnd: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
)

@OptIn(FlowPreview::class)
class NoteEditorViewModel(
    private val noteId: Long,
    private val repository: NoteRepository
) : ViewModel() {

    private var nextKey = 1L
    private fun allocateKey(): Long = nextKey++

    private val _uiState = MutableStateFlow(NoteEditorUiState(noteId = noteId))
    val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()

    private val saveTrigger = MutableStateFlow(0L)
    private val saveMutex = Mutex()
    private var isDeleted = false
    private var lastPersistedContent: PersistedContentSnapshot? = null

    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()
    private var lastTextPushMs = 0L
    private var lastEditWasText = false
    private var consecutiveRewindCount = 0

    private fun computeContentSnapshot(
        title: String,
        colorHex: String,
        lines: List<EditableLine>
    ): PersistedContentSnapshot = PersistedContentSnapshot(
        title = title,
        colorHex = colorHex,
        lines = lines.map { PersistedLineSnapshot(it.text, it.lineType, it.isChecked) }
    )

    private val flushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        viewModelScope.launch {
            val loaded = runCatching { repository.getNoteWithLines(noteId) }.getOrNull()
            if (loaded != null) {
                val sorted = loaded.sortedLines()
                val editableLines = if (sorted.isEmpty()) {
                    listOf(EditableLine(clientKey = allocateKey()))
                } else {
                    sorted.map {
                        val effectiveType = if (it.isChecklist && it.lineType == NoteLineEntity.TYPE_TEXT) {
                            NoteLineEntity.TYPE_CHECKBOX
                        } else {
                            it.lineType
                        }
                        EditableLine(
                            clientKey = allocateKey(),
                            dbId = it.id,
                            text = it.text,
                            lineType = effectiveType,
                            isChecked = it.isChecked
                        )
                    }
                }
                _uiState.value = NoteEditorUiState(
                    noteId = loaded.note.id,
                    title = loaded.note.title,
                    colorHex = loaded.note.colorHex,
                    isPinned = loaded.note.isPinned,
                    isLocked = loaded.note.isLocked,
                    reminderAt = loaded.note.reminderAt,
                    reminderRepeat = loaded.note.reminderRepeat,
                    destructAt = loaded.note.destructAt,
                    destructNotifyMinutes = loaded.note.destructNotifyMinutes,
                    createdAt = loaded.note.createdAt,
                    updatedAt = loaded.note.updatedAt,
                    lines = editableLines,
                    isLoaded = true,
                    decryptionError = loaded.hasDecryptError
                )
                if (!loaded.hasDecryptError) {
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

        viewModelScope.launch {
            saveTrigger
                .drop(1)
                .debounce(150L)
                .collectLatest {
                    persistCurrentState()
                }
        }
    }

    private val canEdit: Boolean
        get() {
            val s = _uiState.value
            return s.isLoaded && !s.decryptionError && !s.notFoundError && !isDeleted
        }

    private fun pushUndoSnapshot(isTextEdit: Boolean = false) {
        val state = _uiState.value
        if (!state.isLoaded || state.decryptionError || state.notFoundError) return
        consecutiveRewindCount = 0
        val now = System.currentTimeMillis()
        if (isTextEdit && lastEditWasText && (now - lastTextPushMs) < 900L) {
            return
        }
        lastEditWasText = isTextEdit
        lastTextPushMs = now
        val snap = EditorSnapshot(
            title = state.title,
            colorHex = state.colorHex,
            lines = state.lines
        )
        if (undoStack.lastOrNull() == snap) return
        undoStack.addLast(snap)
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false) }
    }

    fun undo(): Int {
        if (!canEdit) return 0
        val prev = undoStack.removeLastOrNull() ?: return 0
        val cur = _uiState.value
        redoStack.addLast(EditorSnapshot(cur.title, cur.colorHex, cur.lines))
        lastEditWasText = false
        consecutiveRewindCount += 1
        _uiState.update {
            it.copy(
                title = prev.title,
                colorHex = prev.colorHex,
                lines = prev.lines,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        markDirty()
        return consecutiveRewindCount
    }

    fun redo() {
        if (!canEdit) return
        val next = redoStack.removeLastOrNull() ?: return
        val cur = _uiState.value
        undoStack.addLast(EditorSnapshot(cur.title, cur.colorHex, cur.lines))
        lastEditWasText = false
        consecutiveRewindCount = 0
        _uiState.update {
            it.copy(
                title = next.title,
                colorHex = next.colorHex,
                lines = next.lines,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        markDirty()
    }

    private fun markDirty() {
        if (!canEdit) return
        saveTrigger.value = saveTrigger.value + 1L
    }

    fun updateTitle(newTitle: String) {
        if (!canEdit) return
        pushUndoSnapshot(isTextEdit = true)
        _uiState.update { it.copy(title = newTitle) }
        markDirty()
    }

    fun selectColor(hex: String) {
        if (!canEdit) return
        pushUndoSnapshot()
        _uiState.update { it.copy(colorHex = hex) }
        flushSave()
    }

    fun togglePin(): Boolean {
        if (!canEdit) return _uiState.value.isPinned
        val nextPinned = !_uiState.value.isPinned
        _uiState.update { it.copy(isPinned = nextPinned) }
        viewModelScope.launch {
            persistCurrentState()
            repository.setPinned(noteId, nextPinned)
        }
        return nextPinned
    }

    fun setLocked(locked: Boolean) {
        if (!canEdit) return
        _uiState.update { it.copy(isLocked = locked) }
        viewModelScope.launch {
            persistCurrentState()
            runCatching { repository.setLocked(noteId, locked) }
                .onFailure { _uiState.update { it.copy(isLocked = !locked) } }
        }
    }

    fun setReminder(reminderAt: Long?, repeat: String? = null) {
        if (!canEdit) return
        _uiState.update { it.copy(reminderAt = reminderAt, reminderRepeat = repeat) }
        viewModelScope.launch {
            persistCurrentState()
            repository.setReminder(noteId, reminderAt, repeat)
        }
    }

    fun setDestruct(destructAt: Long?, notifyMinutes: Int?) {
        if (!canEdit) return
        _uiState.update { it.copy(destructAt = destructAt, destructNotifyMinutes = notifyMinutes) }
        viewModelScope.launch {
            persistCurrentState()
            repository.setDestruct(noteId, destructAt, notifyMinutes)
        }
    }

    fun duplicateNote(onDuplicated: (Long) -> Unit) {
        if (!canEdit) return
        viewModelScope.launch {
            persistCurrentState()
            val newId = repository.duplicateNote(noteId)
            if (newId != null) {
                onDuplicated(newId)
            }
        }
    }

    fun formatAsShareText(): String = formatAsPlainText()

    fun formatAsPlainText(): String {
        val state = _uiState.value
        val sb = StringBuilder()
        val cleanTitle = state.title.trim()
        if (cleanTitle.isNotEmpty()) {
            sb.append(cleanTitle).append("\n\n")
        }
        var numberCounter = 0
        state.lines
            .filter { it.text.isNotBlank() }
            .forEach { line ->
                if (line.lineType == NoteLineEntity.TYPE_NUMBER) {
                    numberCounter += 1
                } else {
                    numberCounter = 0
                }
                when (line.lineType) {
                    NoteLineEntity.TYPE_CHECKBOX -> {
                        val mark = if (line.isChecked) "x" else " "
                        sb.append("- [$mark] ").append(line.text).append('\n')
                    }
                    NoteLineEntity.TYPE_BULLET -> {
                        sb.append("• ").append(line.text).append('\n')
                    }
                    NoteLineEntity.TYPE_NUMBER -> {
                        sb.append("$numberCounter. ").append(line.text).append('\n')
                    }
                    else -> {
                        sb.append(line.text).append('\n')
                    }
                }
            }
        return sb.toString().trim()
    }

    fun formatAsMarkdown(): String {
        val state = _uiState.value
        val sb = StringBuilder()
        val cleanTitle = state.title.trim()
        if (cleanTitle.isNotEmpty()) {
            sb.append("# ").append(cleanTitle).append("\n\n")
        }
        var numberCounter = 0
        state.lines
            .filter { it.text.isNotBlank() }
            .forEach { line ->
                if (line.lineType == NoteLineEntity.TYPE_NUMBER) {
                    numberCounter += 1
                } else {
                    numberCounter = 0
                }
                when (line.lineType) {
                    NoteLineEntity.TYPE_CHECKBOX -> {
                        val mark = if (line.isChecked) "x" else " "
                        sb.append("- [$mark] ").append(line.text).append('\n')
                    }
                    NoteLineEntity.TYPE_BULLET -> {
                        sb.append("- ").append(line.text).append('\n')
                    }
                    NoteLineEntity.TYPE_NUMBER -> {
                        sb.append("$numberCounter. ").append(line.text).append('\n')
                    }
                    else -> {
                        sb.append(line.text).append("\n\n")
                    }
                }
            }
        return sb.toString().trim()
    }

    fun suggestedExportBaseName(): String {
        val raw = _uiState.value.title.trim().ifEmpty { "papertabs-note-$noteId" }
        return raw.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(48).ifBlank { "papertabs-note" }
    }

    fun updateLineText(clientKey: Long, newText: String) {
        if (!canEdit) return
        pushUndoSnapshot(isTextEdit = true)
        _uiState.update { state ->
            state.copy(
                lines = state.lines.map {
                    if (it.clientKey == clientKey) it.copy(text = newText) else it
                }
            )
        }
        markDirty()
    }

    fun focusFirstLine() {
        _uiState.update { state ->
            state.copy(
                pendingFocusKey = state.lines.firstOrNull()?.clientKey,
                pendingFocusAtEnd = true
            )
        }
    }

    fun handleListLineInput(clientKey: Long, newText: String) {
        if (!canEdit) return
        if (!newText.contains('\n')) {
            updateLineText(clientKey, newText)
            return
        }
        val currentLine = _uiState.value.lines.firstOrNull { it.clientKey == clientKey } ?: return
        if (currentLine.lineType == NoteLineEntity.TYPE_TEXT) {
            updateLineText(clientKey, newText)
            return
        }

        pushUndoSnapshot()

        val normalized = newText.replace("\r\n", "\n")
        if (currentLine.text.isEmpty() && normalized.all { it == '\n' }) {
            _uiState.update { state ->
                state.copy(
                    lines = state.lines.map {
                        if (it.clientKey == clientKey) {
                            it.copy(lineType = NoteLineEntity.TYPE_TEXT, text = "", isChecked = false)
                        } else {
                            it
                        }
                    },
                    pendingFocusKey = clientKey,
                    pendingFocusAtEnd = false
                )
            }
            markDirty()
            return
        }

        val parts = normalized.split('\n')
        val firstPart = parts.firstOrNull().orEmpty()
        val rawExtra = parts.drop(1)
        val extraParts = if (rawExtra.size > 1 && rawExtra.all { it.isEmpty() }) {
            listOf("")
        } else {
            rawExtra
        }
        val preAllocatedKeys = List(extraParts.size) { allocateKey() }
        _uiState.update { state ->
            val idx = state.lines.indexOfFirst { it.clientKey == clientKey }
            if (idx == -1) return@update state
            val mutable = state.lines.toMutableList()
            mutable[idx] = mutable[idx].copy(text = firstPart)
            var lastNewKey = clientKey
            extraParts.forEachIndexed { offset, partText ->
                val key = preAllocatedKeys[offset]
                lastNewKey = key
                mutable.add(
                    idx + 1 + offset,
                    EditableLine(
                        clientKey = key,
                        text = partText,
                        lineType = currentLine.lineType,
                        isChecked = false
                    )
                )
            }
            state.copy(
                lines = mutable,
                pendingFocusKey = lastNewKey,
                pendingFocusAtEnd = !extraParts.lastOrNull().isNullOrEmpty()
            )
        }
        markDirty()
    }

    fun appendLineAtEnd() {
        if (!canEdit) return
        pushUndoSnapshot()
        _uiState.update { state ->
            val lastType = state.lines.lastOrNull()?.lineType ?: NoteLineEntity.TYPE_TEXT
            val newKey = allocateKey()
            val newLine = EditableLine(
                clientKey = newKey,
                text = "",
                lineType = lastType,
                isChecked = false
            )
            state.copy(
                lines = state.lines + newLine,
                pendingFocusKey = newKey,
                pendingFocusAtEnd = false
            )
        }
        markDirty()
    }

    fun removeEmptyLineOnBackspace(clientKey: Long) {
        if (!canEdit) return
        pushUndoSnapshot()
        _uiState.update { state ->
            if (state.lines.size <= 1) return@update state
            val idx = state.lines.indexOfFirst { it.clientKey == clientKey }
            if (idx == -1 || state.lines[idx].text.isNotEmpty()) return@update state
            val mutable = state.lines.toMutableList()
            mutable.removeAt(idx)
            val focusTarget = mutable.getOrNull((idx - 1).coerceAtLeast(0))?.clientKey
            state.copy(lines = mutable, pendingFocusKey = focusTarget, pendingFocusAtEnd = true)
        }
        markDirty()
    }

    fun cycleLineType(clientKey: Long) {
        if (!canEdit) return
        pushUndoSnapshot()
        _uiState.update { state ->
            state.copy(
                lines = state.lines.map { line ->
                    if (line.clientKey == clientKey) {
                        val nextType = when (line.lineType) {
                            NoteLineEntity.TYPE_TEXT -> NoteLineEntity.TYPE_CHECKBOX
                            NoteLineEntity.TYPE_CHECKBOX -> NoteLineEntity.TYPE_BULLET
                            NoteLineEntity.TYPE_BULLET -> NoteLineEntity.TYPE_NUMBER
                            else -> NoteLineEntity.TYPE_TEXT
                        }
                        line.copy(
                            lineType = nextType,
                            isChecked = if (nextType == NoteLineEntity.TYPE_CHECKBOX) line.isChecked else false
                        )
                    } else {
                        line
                    }
                }
            )
        }
        flushSave()
    }

    fun toggleLineChecked(clientKey: Long) {
        if (!canEdit) return
        pushUndoSnapshot()
        val autoSort = FontStyleStore.autoSortChecked.value
        _uiState.update { state ->
            val toggled = state.lines.map { line ->
                if (line.clientKey == clientKey && line.isChecklist) {
                    line.copy(isChecked = !line.isChecked)
                } else {
                    line
                }
            }
            val finalLines = if (autoSort) {
                val (checked, unchecked) = toggled.partition { it.isChecklist && it.isChecked }
                unchecked + checked
            } else {
                toggled
            }
            state.copy(lines = finalLines)
        }
        flushSave()
    }

    fun uncheckAllChecklistLines() {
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

    fun clearCompletedChecklistLines() {
        if (!canEdit) return
        pushUndoSnapshot()
        _uiState.update { state ->
            val remaining = state.lines.filterNot { it.isChecklist && it.isChecked }
            val normalized = if (remaining.isEmpty()) {
                listOf(EditableLine(clientKey = allocateKey(), lineType = NoteLineEntity.TYPE_CHECKBOX))
            } else {
                remaining
            }
            state.copy(lines = normalized)
        }
        flushSave()
    }

    private var lineDragBase: EditorSnapshot? = null

    fun beginLineDrag() {
        if (!canEdit || lineDragBase != null) return
        val state = _uiState.value
        if (!state.isLoaded || state.decryptionError || state.notFoundError) return
        lineDragBase = EditorSnapshot(state.title, state.colorHex, state.lines)
    }

    fun moveLineDuringDrag(fromIndex: Int, toIndex: Int) {
        if (!canEdit || fromIndex == toIndex) return
        _uiState.update { state ->
            val mutable = state.lines.toMutableList()
            if (fromIndex !in mutable.indices || toIndex !in mutable.indices) return@update state
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            state.copy(lines = mutable)
        }
    }

    fun endLineDrag(cancelled: Boolean) {
        val base = lineDragBase ?: return
        lineDragBase = null
        val current = _uiState.value
        if (current.lines == base.lines) return
        if (cancelled) {
            _uiState.update { it.copy(lines = base.lines) }
            return
        }
        undoStack.addLast(base)
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        lastEditWasText = false
        _uiState.update { it.copy(canUndo = true, canRedo = false) }
        markDirty()
    }

    fun clearPendingFocus() {
        _uiState.update { it.copy(pendingFocusKey = null, pendingFocusAtEnd = false) }
    }

    fun flushSave() {
        if (!canEdit) return
        flushScope.launch {
            withContext(NonCancellable) {
                persistCurrentState()
            }
        }
    }

    fun flushOrDiscardEmpty() {
        val state = _uiState.value
        if (state.isLoaded &&
            !state.decryptionError &&
            !state.notFoundError &&
            !isDeleted &&
            state.title.isBlank() &&
            state.lines.all { it.text.isBlank() } &&
            state.reminderAt == null &&
            state.destructAt == null
        ) {
            isDeleted = true
            flushScope.launch {
                withContext(NonCancellable) {
                    runCatching { repository.permanentlyDelete(noteId) }
                }
            }
            return
        }
        flushSave()
    }

    fun deleteNote(onDeleted: (NoteWithLines?) -> Unit) {
        isDeleted = true
        viewModelScope.launch {
            val snapshot = repository.moveToTrash(noteId)
            onDeleted(snapshot)
        }
    }

    private suspend fun persistCurrentState() {
        saveMutex.withLock {
            val state = _uiState.value
            if (!state.isLoaded || state.decryptionError || state.notFoundError || isDeleted) return
            val snapshot = computeContentSnapshot(state.title, state.colorHex, state.lines)
            if (snapshot == lastPersistedContent) return

            val entities = state.lines.mapIndexed { index, line ->
                NoteLineEntity(
                    id = line.dbId,
                    noteId = state.noteId,
                    text = line.text,
                    isChecklist = line.isChecklist,
                    isChecked = line.isChecked,
                    lineOrder = index,
                    lineType = line.lineType
                )
            }
            runCatching {
                repository.saveNote(
                    noteId = state.noteId,
                    title = state.title,
                    colorHex = state.colorHex,
                    lines = entities
                )
            }.onSuccess { persistedIds ->
                lastPersistedContent = snapshot
                _uiState.update { cur ->
                    val updatedLines = if (persistedIds.size == cur.lines.size) {
                        cur.lines.mapIndexed { idx, line ->
                            val newDbId = persistedIds[idx]
                            if (line.dbId == 0L && newDbId > 0L) line.copy(dbId = newDbId) else line
                        }
                    } else {
                        cur.lines
                    }
                    cur.copy(
                        lines = updatedLines,
                        updatedAt = System.currentTimeMillis(),
                        saveError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update { cur ->
                    cur.copy(saveError = err.message ?: "Could not save note")
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        flushSave()
    }

    class Factory(
        private val noteId: Long,
        private val repository: NoteRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NoteEditorViewModel(noteId, repository) as T
        }
    }
}
