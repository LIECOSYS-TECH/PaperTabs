// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.LockedKeyException
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteGoneException
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.waitUntilTime
import xyz.liecosys.papertabs.ui.security.AppLockSession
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.LongText
import java.util.concurrent.atomic.AtomicLong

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

enum class NoteClosed { SelfDestructed, InTrash }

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
    val requiresUnlock: Boolean = false,
    val decryptionError: Boolean = false,
    val notFoundError: Boolean = false,
    val closed: NoteClosed? = null,
    val saveError: String? = null,
    val saveNeedsUnlock: Boolean = false,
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

    private val nextKey = AtomicLong(1L)
    private fun allocateKey(): Long = nextKey.getAndIncrement()

    private val _uiState = MutableStateFlow(NoteEditorUiState(noteId = noteId))
    val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()

    private val saveTrigger = MutableStateFlow(0L)
    private val saveMutex = Mutex()
    @Volatile
    private var isDeleted = false
    private var lastPersistedContent: PersistedContentSnapshot? = null
    private var savedNote: SavedNote? = null
    private var savedRow: NoteEntity? = null
    private val waitingForText = ArrayDeque<(Boolean) -> Unit>()
    private val noteHolder: () -> Boolean = { dropPlaintext() }

    @Volatile
    private var hideCount = 0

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
        AppLockSession.addNoteHolder(noteHolder)
        viewModelScope.launch {
            saveMutex.withLock { load(verified = false) }
        }

        viewModelScope.launch {
            saveTrigger
                .drop(1)
                .debounce(150L)
                .collectLatest {
                    persistCurrentState()
                }
        }

        viewModelScope.launch {
            repository.observeNote(noteId).collect { row ->
                withContext(Dispatchers.Default) { saveMutex.withLock { follow(row) } }
            }
        }

        viewModelScope.launch {
            _uiState.map { it.destructAt }.distinctUntilChanged().collectLatest { at ->
                if (at == null) return@collectLatest
                waitUntilTime(at)
                closeIfExpired()
            }
        }
    }

    private val isOver: Boolean
        get() = isDeleted || _uiState.value.closed != null || _uiState.value.notFoundError

    private suspend fun follow(row: NoteEntity?) {
        val state = _uiState.value
        if (isOver || (!state.isLoaded && !state.requiresUnlock)) return
        when {
            row == null && (state.destructAt ?: Long.MAX_VALUE) > System.currentTimeMillis() -> forget { it.copy(notFoundError = true) }
            row == null || row.hasExpired() -> close(NoteClosed.SelfDestructed)
            row.deletedAt != null -> close(NoteClosed.InTrash)
            else -> takeOutsideChanges()
        }
    }

    fun closeIfExpired() {
        val at = _uiState.value.destructAt ?: return
        if (isOver || at > System.currentTimeMillis()) return
        close(NoteClosed.SelfDestructed)
        flushScope.launch { runCatching { repository.selfDestruct(noteId) } }
    }

    private fun close(reason: NoteClosed) = forget { it.copy(closed = reason) }

    private fun forget(mark: (NoteEditorUiState) -> NoteEditorUiState) {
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
            runWaiting(false)
        }
    }

    private suspend fun takeOutsideChanges() {
        val before = savedRow ?: return
        val row = repository.getNoteRow(noteId) ?: return
        if (row == before) return
        savedRow = row
        _uiState.update {
            it.copy(
                isPinned = if (row.isPinned == before.isPinned) it.isPinned else row.isPinned,
                isLocked = if (row.isLocked == before.isLocked) it.isLocked else row.isLocked,
                reminderAt = if (row.reminderAt == before.reminderAt) it.reminderAt else row.reminderAt,
                reminderRepeat = if (row.reminderRepeat == before.reminderRepeat) it.reminderRepeat else row.reminderRepeat,
                destructAt = if (row.destructAt == before.destructAt) it.destructAt else row.destructAt,
                destructNotifyMinutes = if (row.destructNotifyMinutes == before.destructNotifyMinutes) {
                    it.destructNotifyMinutes
                } else {
                    row.destructNotifyMinutes
                }
            )
        }
        val old = savedNote ?: return
        if (row.updatedAt == before.updatedAt) return
        val stored = repository.getNoteWithLines(noteId) ?: return
        if (stored.hasDecryptError || stored.isSealed) return
        val now = stored.toSavedNote()
        savedNote = now
        if (now == old) return
        val keys = HashMap<Long, Long>()
        val keyFor = { id: Long -> keys.getOrPut(id) { allocateKey() } }
        withContext(Dispatchers.Main.immediate) {
            val ids = _uiState.value.lines.associate { it.clientKey to it.dbId }
            fun update(snapshot: EditorSnapshot) = snapshot.copy(
                title = merged(snapshot.title, old.title, now.title),
                colorHex = merged(snapshot.colorHex, old.colorHex, now.colorHex),
                lines = mergeLines(
                    snapshot.lines.map { line -> ids[line.clientKey]?.let { line.copy(dbId = it) } ?: line },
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
            now.lines.map { PersistedLineSnapshot(it.text, it.lineType, it.isChecked) }
        )
    }

    private suspend fun load(verified: Boolean) = withContext(Dispatchers.Default) {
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
            val sorted = loaded.sortedLines()
            val editableLines = if (sorted.isEmpty()) {
                listOf(EditableLine(clientKey = allocateKey()))
            } else {
                sorted.map {
                    EditableLine(
                        clientKey = allocateKey(),
                        dbId = it.id,
                        text = it.text,
                        lineType = it.effectiveType(),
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
            savedRow = row
            if (!loaded.hasDecryptError) {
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

    private fun dropPlaintext(): Boolean {
        hideCount++
        val state = _uiState.value
        if (state.requiresUnlock) return true
        if (!state.isLocked || !canEdit) return false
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

    fun reveal() {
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

    fun whenReadable(action: (Boolean) -> Unit) {
        if (_uiState.value.requiresUnlock || !_uiState.value.isLoaded) waitingForText.addLast(action) else action(canEdit)
    }

    private fun runWaiting(readable: Boolean) {
        while (true) {
            val action = waitingForText.removeFirstOrNull() ?: return
            action(readable)
        }
    }

    private val canEdit: Boolean
        get() {
            val s = _uiState.value
            return s.isLoaded && !s.requiresUnlock && !s.decryptionError && !s.notFoundError && !isDeleted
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

    private fun change(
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

    fun togglePin(onResult: (Boolean, Boolean) -> Unit = { _, _ -> }) {
        val pinned = !_uiState.value.isPinned
        change(
            show = { it.copy(isPinned = pinned) },
            undo = { if (it.isPinned == pinned) it.copy(isPinned = !pinned) else it },
            onResult = { onResult(it, pinned) }
        ) { repository.setPinned(noteId, pinned) }
    }

    fun setLocked(locked: Boolean, onResult: (Boolean) -> Unit = {}) = change(
        show = { it.copy(isLocked = locked) },
        undo = { if (it.isLocked == locked) it.copy(isLocked = !locked) else it },
        onResult = onResult
    ) { repository.setLocked(noteId, locked) }

    fun setReminder(reminderAt: Long?, repeat: String? = null, onResult: (Boolean) -> Unit = {}) {
        val before = _uiState.value
        change(
            show = { it.copy(reminderAt = reminderAt, reminderRepeat = repeat) },
            undo = {
                if (it.reminderAt == reminderAt && it.reminderRepeat == repeat) {
                    it.copy(reminderAt = before.reminderAt, reminderRepeat = before.reminderRepeat)
                } else {
                    it
                }
            },
            onResult = onResult
        ) { repository.setReminder(noteId, reminderAt, repeat) }
    }

    fun setDestruct(destructAt: Long?, notifyMinutes: Int?, onResult: (Boolean) -> Unit = {}) {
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

    fun duplicateNote(onDuplicated: (Long) -> Unit, onFailed: () -> Unit = {}) {
        if (!canEdit) return
        viewModelScope.launch {
            persistCurrentState()
            val newId = runCatching { repository.duplicateNote(noteId) }.getOrElse {
                if (it is CancellationException) throw it
                null
            }
            if (newId != null) onDuplicated(newId) else onFailed()
        }
    }

    fun tryAgain() {
        viewModelScope.launch {
            saveMutex.withLock {
                val state = _uiState.value
                if (state.decryptionError && !isOver) load(verified = true)
            }
        }
    }

    fun wouldLoseEdits(): Boolean {
        val state = _uiState.value
        if (!state.isLoaded || !state.isLocked || isOver || state.decryptionError) return false
        if (state.saveNeedsUnlock) return true
        return !LockedNoteVault.isUnsealed() &&
            computeContentSnapshot(state.title, state.colorHex, state.lines) != lastPersistedContent
    }

    fun unlockAndSave() {
        if (_uiState.value.requiresUnlock) reveal() else flushSave()
    }

    fun discardEdits() {
        isDeleted = true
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
        if (newText.length > LongText.MAX_LINE_CHARS) {
            splitLongLine(clientKey, newText)
            return
        }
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

    private fun splitLongLine(clientKey: Long, newText: String) {
        val parts = LongText.split(newText)
        val keys = parts.drop(1).map { allocateKey() }
        pushUndoSnapshot()
        _uiState.update { state ->
            val index = state.lines.indexOfFirst { it.clientKey == clientKey }
            if (index == -1) return@update state
            val line = state.lines[index]
            val added = keys.mapIndexed { i, key ->
                EditableLine(clientKey = key, text = parts[i + 1], lineType = line.lineType)
            }
            state.copy(
                lines = state.lines.subList(0, index) + line.copy(text = parts.first()) + added +
                    state.lines.subList(index + 1, state.lines.size),
                pendingFocusKey = keys.last(),
                pendingFocusAtEnd = true
            )
        }
        repository.announceSplit(parts)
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

        val typedParts = normalized.split('\n')
        val parts = typedParts.flatMap { part -> LongText.split(part).also(repository::announceSplit) }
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

    fun deleteNote(onDeleted: (NoteWithLines?) -> Unit, onFailed: () -> Unit = {}) {
        if (isDeleted) return
        isDeleted = true
        viewModelScope.launch {
            runCatching { repository.moveToTrash(noteId) }
                .onSuccess(onDeleted)
                .onFailure {
                    if (it is CancellationException) throw it
                    isDeleted = false
                    onFailed()
                }
        }
    }

    private suspend fun <T> tracked(block: suspend () -> T): T {
        repository.saves.begin()
        try {
            return block()
        } finally {
            repository.saves.end()
        }
    }

    private suspend fun persistCurrentState() {
        withContext(Dispatchers.Default) {
            tracked { saveMutex.withLock { persistHoldingLock() } }
        }
    }

    private suspend fun persistHoldingLock(): Boolean {
        if (_uiState.value.isLoaded && !isOver) runCatching { takeOutsideChanges() }
        val state = _uiState.value
        if (!state.isLoaded || state.decryptionError || state.notFoundError || isDeleted) return false
        val snapshot = computeContentSnapshot(state.title, state.colorHex, state.lines)
        if (snapshot == lastPersistedContent) {
            if (state.saveNeedsUnlock) _uiState.update { it.copy(saveNeedsUnlock = false) }
            return true
        }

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
        val savedAt = System.currentTimeMillis()
        return runCatching {
            repository.saveNote(
                noteId = state.noteId,
                title = state.title,
                colorHex = state.colorHex,
                lines = entities,
                updatedAt = savedAt
            )
        }.onSuccess { persistedIds ->
            lastPersistedContent = snapshot
            savedRow = savedRow?.copy(updatedAt = savedAt)
            savedNote = if (persistedIds.size == state.lines.size) {
                SavedNote(
                    state.title,
                    state.colorHex,
                    state.lines.mapIndexed { index, line ->
                        SavedLine(persistedIds[index], line.text, line.lineType, line.isChecked)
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
                val updatedLines = if (newIds.isEmpty()) {
                    cur.lines
                } else {
                    cur.lines.map { line -> newIds[line.clientKey]?.let { line.copy(dbId = it) } ?: line }
                }
                cur.copy(
                    lines = updatedLines,
                    updatedAt = savedAt,
                    saveError = null,
                    saveNeedsUnlock = false
                )
            }
        }.onFailure { err ->
            if (err is NoteGoneException) return@onFailure
            _uiState.update { cur ->
                if (err is LockedKeyException) {
                    cur.copy(saveNeedsUnlock = true, saveError = null)
                } else {
                    cur.copy(saveError = err.message ?: "Could not save note")
                }
            }
        }.isSuccess
    }

    override fun onCleared() {
        super.onCleared()
        AppLockSession.removeNoteHolder(noteHolder)
        runWaiting(false)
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
