// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import xyz.liecosys.papertabs.data.voice.VoicePlayer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import xyz.liecosys.papertabs.data.pictures.Picture
import android.content.Context
import android.net.Uri
import java.io.File
import xyz.liecosys.papertabs.data.pictures.PictureImport
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchImage
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.ui.sketch.SketchSession
import xyz.liecosys.papertabs.data.local.newUuid
import xyz.liecosys.papertabs.ui.components.plainError
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.cutTo
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteGoneException
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.waitUntilTime
import xyz.liecosys.papertabs.data.security.LockedKeyException
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.voice.VoiceHolder
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.data.voice.VoiceImport
import xyz.liecosys.papertabs.data.voice.CLEAR_BIT_RATE
import xyz.liecosys.papertabs.data.voice.HIGH_BIT_RATE
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private fun NoteLineEntity.toEditableLine(key: Long) = EditableLine(
    clientKey = key,
    dbId = id,
    text = text,
    lineType = effectiveType(),
    isChecked = isChecked,
    uuid = uuid,
    picture = picture
)

data class EditableLine(
    val clientKey: Long,
    val dbId: Long = 0L,
    val text: String = "",
    val lineType: String = NoteLineEntity.TYPE_TEXT,
    val isChecked: Boolean = false,
    val uuid: String? = null,
    val picture: String? = null
) {
    val isPicture: Boolean
        get() = picture != null

    val isSketch: Boolean
        get() = picture?.let(Picture::read)?.isSketch == true

    val isEmpty: Boolean
        get() = picture == null && text.isBlank()

    val isChecklist: Boolean
        get() = lineType == NoteLineEntity.TYPE_CHECKBOX

    val hasMark: Boolean
        get() = lineType == NoteLineEntity.TYPE_BULLET || lineType == NoteLineEntity.TYPE_NUMBER
}

internal fun EditableLine.inRowOf(shown: EditableLine?): EditableLine =
    if (shown == null) this else copy(dbId = shown.dbId, uuid = shown.uuid ?: uuid)

private data class EditorSnapshot(
    val title: String,
    val colorHex: String,
    val lines: List<EditableLine>
)

private data class PersistedLineSnapshot(
    val text: String,
    val lineType: String,
    val isChecked: Boolean,
    val picture: String? = null
)

private data class PersistedContentSnapshot(
    val title: String,
    val colorHex: String,
    val lines: List<PersistedLineSnapshot>
)

enum class NoteClosed { SelfDestructed, InTrash }

sealed interface NoteLeft {
    data object Kept : NoteLeft
    data object Removed : NoteLeft
    class Trashed(val noteId: Long, val written: Deferred<Boolean>, val title: String) : NoteLeft
}

class ShownChange(val key: Long?)

internal class CursorPlace(val key: Long?, val index: Int, val offset: Int, val load: Int)

private const val SORT_PAUSE_MS = 600L

data class NoteEditorUiState(
    val noteId: Long = 0L,
    val title: String = "",
    val colorHex: String = PaperPalette.DefaultColorHex,
    val folderId: Long? = null,
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val reminderAt: Long? = null,
    val reminderRepeat: String? = null,
    val reminderFirst: LocalDateTime? = null,
    val snoozeUntil: Long? = null,
    val destructAt: Long? = null,
    val destructNotifyMinutes: Int? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val lines: List<EditableLine> = emptyList(),
    val isLoaded: Boolean = false,
    val requiresUnlock: Boolean = false,
    val decryptionError: Boolean = false,
    val isDamaged: Boolean = false,
    val notFoundError: Boolean = false,
    val closed: NoteClosed? = null,
    val saveError: String? = null,
    val saveNeedsUnlock: Boolean = false,
    val pendingFocusKey: Long? = null,
    val pendingFocusOffset: Int = 0,
    val shownChange: ShownChange? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
) {
    val isBlank: Boolean get() = title.isBlank() && lines.all { it.isEmpty }
}

@OptIn(FlowPreview::class)
class NoteEditorViewModel(
    val noteId: Long,
    private val repository: NoteRepository,
    onBoard: NoteWithLines? = null
) : ViewModel(), LineEditor {

    private val nextKey = AtomicLong(1L)
    private fun allocateKey(): Long = nextKey.getAndIncrement()
    private val carry = EnterCarry(::allocateKey)

    private val shownFirst: Map<Long, Long>

    private val _uiState = MutableStateFlow(NoteEditorUiState(noteId = noteId))
    val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()

    private val saveTrigger = MutableStateFlow(0L)
    private val saveMutex = Mutex()
    @Volatile
    private var isDeleted = false

    @Volatile
    private var isLeaving = false

    @Volatile
    private var isCleared = false
    private var hadText = false
    private var textAtOpening: EditorSnapshot? = null
    private var openedAt = 0L
    private var lastPersistedContent: PersistedContentSnapshot? = null
    private var savedNote: SavedNote? = null
    private var savedRow: NoteEntity? = null
    private val waitingForText = ArrayDeque<(Boolean) -> Unit>()
    private val noteHolder: () -> Boolean = { dropPlaintext() }

    @Volatile
    private var hideCount = 0

    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()
    private val undoSteps = UndoSteps()
    private var justMarked: TypedMark? = null

    private fun computeContentSnapshot(
        title: String,
        colorHex: String,
        lines: List<EditableLine>
    ): PersistedContentSnapshot = PersistedContentSnapshot(
        title = title,
        colorHex = colorHex,
        lines = lines.map { PersistedLineSnapshot(it.text, it.lineType, it.isChecked, it.picture) }
    )

    private val flushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        val preview = onBoard?.takeIf { !it.note.isLocked && !it.hasDecryptError && !it.isSealed }
        val lines = preview?.sortedLines().orEmpty().map { it.toEditableLine(allocateKey()) }
        shownFirst = lines.associate { it.dbId to it.clientKey }
        _uiState.value = NoteEditorUiState(
            noteId = noteId,
            title = preview?.note?.title.orEmpty(),
            colorHex = onBoard?.note?.colorHex ?: PaperPalette.DefaultColorHex,
            folderId = onBoard?.note?.folderId,
            isPinned = onBoard?.note?.isPinned == true,
            updatedAt = preview?.note?.updatedAt ?: 0L,
            lines = lines
        )
        AppLockSession.addNoteHolder(noteHolder)
        viewModelScope.launch {
            saveMutex.withLock { load(verified = false) }
        }

        viewModelScope.launch {
            saveTrigger
                .drop(1)
                .debounce(150L)
                .collect { persistCurrentState() }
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

    private var leaveVoice: (() -> Unit)? = null

    internal fun takeVoice(app: PaperTabsApp) {
        if (leaveVoice == null) leaveVoice = VoiceInbox.hold(noteId, voiceHolder)
        VoiceInbox.deliver(app)
    }

    private val voiceHolder = object : VoiceHolder {
        override fun take(written: String, replaces: String?) = addVoice(written, replaces)
        override fun has(blob: String) = lineOf(blob) != null
    }

    private fun lineOf(blob: String) = _uiState.value.lines.firstOrNull { it.picture?.let(Picture::read)?.blob == blob }

    private fun addVoice(written: String, replaces: String?): Boolean {
        if (!canEdit) return false
        val voice = Picture.read(written) ?: return true
        if (lineOf(voice.blob) != null) return true
        val old = replaces?.let(::lineOf)
        if (old == null) return addPictures(listOf(written), null) != null
        replacePicture(old.clientKey, written)
        return true
    }

    private val isOver: Boolean
        get() = isDeleted || isLeaving || _uiState.value.closed != null || _uiState.value.notFoundError

    private suspend fun follow(row: NoteEntity?) {
        val state = _uiState.value
        if (isOver || (!state.isLoaded && !state.requiresUnlock)) return
        when {
            row == null && !repository.wasBurned(noteId) && (state.destructAt ?: Long.MAX_VALUE) > System.currentTimeMillis() -> forget { it.copy(notFoundError = true) }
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
            textAtOpening = null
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
            now.lines.map { PersistedLineSnapshot(it.text, it.lineType, it.isChecked, it.picture) }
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
            val sorted = if (loaded.isDamaged) emptyList() else loaded.sortedLines()
            val editableLines = if (sorted.isEmpty()) {
                listOf(EditableLine(clientKey = allocateKey()))
            } else {
                sorted.map { it.toEditableLine(shownFirst[it.id].takeIf { loads == 0 } ?: allocateKey()) }.let { lines -> if (loaded.hasDecryptError) lines else splitOldListLines(lines, ::allocateKey) }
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

    private fun dropPlaintext(): Boolean {
        hideCount++
        val state = _uiState.value
        if (state.requiresUnlock) return true
        if (!state.isLocked || !canEdit) return false
        draftSketch(isHiding = true)
        sketching = null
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
            return s.isLoaded && !s.requiresUnlock && !s.decryptionError && !s.notFoundError && !isDeleted && !isLeaving
        }

    private fun pushTyping(field: Long?, old: String, new: String) {
        justMarked = null
        if (undoSteps.startsStep(field, old, new, SystemClock.elapsedRealtime())) push()
    }

    private fun pushUndoSnapshot() {
        justMarked = null
        undoSteps.close()
        push()
    }

    private fun push() {
        val state = _uiState.value
        if (!state.isLoaded || state.decryptionError || state.notFoundError) return
        val snap = EditorSnapshot(
            title = state.title,
            colorHex = state.colorHex,
            lines = state.lines
        )
        if (undoStack.lastOrNull() == snap) return
        undoStack.addLast(snap)
        if (undoStack.size > UNDO_STEPS) undoStack.removeFirst()
        redoStack.clear()
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false) }
    }

    fun undo(withCursor: Boolean = false) = travel(undoStack, redoStack, withCursor)

    fun redo(withCursor: Boolean = false) = travel(redoStack, undoStack, withCursor)

    private fun travel(from: ArrayDeque<EditorSnapshot>, to: ArrayDeque<EditorSnapshot>, withCursor: Boolean) {
        if (!canEdit) return
        val next = from.removeLastOrNull() ?: return
        carry.clear()
        forgetTicks()
        justMarked = null
        val cur = _uiState.value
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

    private fun NoteEditorUiState.showing(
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

    private var loads = 0
    private var cursor: CursorPlace? = null

    fun keepCursor(key: Long?, offset: Int) {
        cursor = CursorPlace(key, _uiState.value.lines.indexOfFirst { it.clientKey == key }, offset, loads)
    }

    fun forgetCursor() {
        cursor = null
        clearPendingFocus()
    }

    internal fun putCursorBack(): Boolean {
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

    private fun markDirty() {
        if (!canEdit) return
        saveTrigger.value = saveTrigger.value + 1L
    }

    fun updateTitle(newTitle: String) {
        if (!canEdit || newTitle == _uiState.value.title) return
        if ('\n' in newTitle || '\r' in newTitle) {
            val paste = pasteIntoTitle(newTitle, _uiState.value.lines, ::allocateKey)
            pushUndoSnapshot()
            _uiState.update { it.copy(title = limitTitle(paste.title), lines = paste.lines) }
            markDirty()
            return
        }
        val title = limitTitle(newTitle)
        if (title == _uiState.value.title) return
        pushTyping(null, _uiState.value.title, title)
        _uiState.update { it.copy(title = title) }
        markDirty()
    }

    private fun limitTitle(title: String): String {
        if (title.length <= TextLimits.TITLE || title.length < _uiState.value.title.length) return title
        PaperSonarController.show(repository.text(R.string.title_limit), tone = SonarTone.WARNING, key = "text-limit")
        return title.cutTo(TextLimits.TITLE)
    }

    private fun fits(lines: List<EditableLine>): Boolean {
        val fits = lines.size <= TextLimits.LINES || lines.size <= _uiState.value.lines.size
        if (!fits) PaperSonarController.show(repository.text(R.string.lines_limit), tone = SonarTone.WARNING, key = "text-limit")
        return fits
    }

    fun selectColor(hex: String) {
        if (!canEdit || hex.equals(_uiState.value.colorHex, ignoreCase = true)) return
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

    val folders: Flow<List<FolderEntity>> = repository.observeAllFolders()

    fun moveToFolder(folderId: Long?, onResult: (Boolean) -> Unit = {}) {
        val before = _uiState.value.folderId
        change(
            show = { it.copy(folderId = folderId) },
            undo = { if (it.folderId == folderId) it.copy(folderId = before) else it },
            onResult = onResult
        ) { repository.setNoteFolder(noteId, folderId) }
    }

    private var isMakingFolder = false
    private var isCopying = false

    fun moveToNewFolder(name: String, onResult: (Boolean) -> Unit) {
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

    fun setLocked(locked: Boolean, onResult: (Boolean) -> Unit = {}) = change(
        show = { it.copy(isLocked = locked) },
        undo = { if (it.isLocked == locked) it.copy(isLocked = !locked) else it },
        onResult = onResult
    ) { repository.setLocked(noteId, locked) }

    fun setReminder(plan: ReminderPlan?, onResult: (Boolean) -> Unit = {}) {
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

    fun cancelSnooze(onResult: (Boolean) -> Unit = {}) {
        val before = _uiState.value.snoozeUntil
        change(
            show = { it.copy(snoozeUntil = null) },
            undo = { if (it.snoozeUntil == null) it.copy(snoozeUntil = before) else it },
            onResult = onResult
        ) { repository.cancelSnooze(noteId) }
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

    fun duplicateNote(onDuplicated: (NoteRepository.Duplicate) -> Unit, onFailed: () -> Unit = {}) {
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

    internal fun written(style: NoteText): String = _uiState.value.let { state ->
        writeNote(state.title, state.lines.filterNot { it.isPicture }.map { MarkedLine(it.lineType, it.text, it.isChecked) }, style)
    }

    internal fun exportLines(): List<NoteLineEntity> = _uiState.value.lines.mapIndexed { index, line ->
        NoteLineEntity(
            id = line.dbId,
            noteId = noteId,
            text = line.text,
            isChecklist = line.isChecklist,
            isChecked = line.isChecked,
            lineOrder = index,
            lineType = line.lineType,
            picture = line.picture
        )
    }

    internal fun shownPictures(): List<Picture> = _uiState.value.lines.mapNotNull { line -> line.picture?.let(Picture::read) }

    fun suggestedExportBaseName(): String = noteFileName(_uiState.value.title, noteId)

    override fun updateLineText(clientKey: Long, newText: String) {
        if (!canEdit || lineText(clientKey) == newText) return
        if (newText.length > LongText.MAX_LINE_CHARS) {
            splitLongLine(clientKey, newText)
            return
        }
        pushTyping(clientKey, lineText(clientKey).orEmpty(), newText)
        if (VoiceRecorder.live.value?.noteId == noteId) {
            val uuid = line(clientKey)?.uuid ?: newUuid().also { made -> rewrite(clientKey) { it.copy(uuid = made) } }
            VoiceRecorder.momentFor(uuid)
        }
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
                pendingFocusOffset = parts.last().length
            )
        }
        repository.announceSplit(parts)
        markDirty()
    }

    fun focusLine(clientKey: Long, offset: Int) = _uiState.update { it.copy(pendingFocusKey = clientKey, pendingFocusOffset = offset) }

    fun focusFirstLine() {
        _uiState.update { state ->
            val first = state.lines.firstOrNull { !it.isPicture } ?: return@update state
            state.copy(pendingFocusKey = first.clientKey, pendingFocusOffset = first.text.length)
        }
    }

    override fun line(clientKey: Long): EditableLine? =
        _uiState.value.lines.firstOrNull { it.clientKey == clientKey }

    fun lineText(clientKey: Long): String? = line(clientKey)?.text

    private fun shown(): JoinResult? =
        _uiState.value.let { state -> state.pendingFocusKey?.let { JoinResult(state.lines, it, state.pendingFocusOffset) } }

    private fun show(result: JoinResult) {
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

    override fun breakListLine(clientKey: Long, newText: String, caret: Int) {
        if (!canEdit) return
        val result = carry.start(_uiState.value.lines, clientKey, newText, caret) ?: return
        pushUndoSnapshot()
        show(result)
        newText.split('\n').forEach { repository.announceSplit(LongText.split(it)) }
    }

    override fun pasteMarkedList(clientKey: Long, newText: String, caret: Int): Boolean {
        if (!canEdit) return false
        val result = pasteMarkedRows(_uiState.value.lines, clientKey, newText, caret, ::allocateKey) ?: return false
        carry.clear()
        pushUndoSnapshot()
        show(result)
        return true
    }

    override fun isEnterWaiting(clientKey: Long, isSettled: Boolean): Boolean =
        _uiState.value.pendingFocusKey != null && carry.carriesFrom(clientKey, isSettled)

    override fun typeWhileEnterWaits(newText: String, caret: Int, isSettled: Boolean) {
        if (!canEdit) return
        shown()?.let { carry.more(it, newText, caret, isSettled) }?.let(::show)
    }

    override fun startList(clientKey: Long, typed: TypedMark) {
        if (!canEdit) return
        updateLineText(clientKey, typed.mark + typed.rest)
        pushUndoSnapshot()
        rewrite(clientKey) { it.copy(text = typed.rest, lineType = typed.lineType) }
        justMarked = typed
        markDirty()
    }

    private fun rewrite(clientKey: Long, change: (EditableLine) -> EditableLine) = _uiState.update { state ->
        state.copy(lines = state.lines.map { if (it.clientKey == clientKey) change(it) else it })
    }

    private fun bringMarkBack(clientKey: Long): Boolean {
        val typed = justMarked?.takeIf { mark -> line(clientKey)?.let(mark::isStillFresh) == true } ?: return false
        pushUndoSnapshot()
        rewrite(clientKey) { it.copy(text = typed.mark + typed.rest, lineType = NoteLineEntity.TYPE_TEXT) }
        _uiState.update { it.copy(pendingFocusKey = clientKey, pendingFocusOffset = typed.mark.length) }
        markDirty()
        return true
    }

    override fun backspaceAtLineStart(clientKey: Long, isSettled: Boolean): Boolean {
        if (!canEdit) return false
        if (bringMarkBack(clientKey)) return true
        if (isEnterWaiting(clientKey, isSettled)) {
            shown()?.let(carry::back)?.let(::show)
            return true
        }
        val result = backspaceAtStart(_uiState.value.lines, clientKey) ?: return false
        carry.clear()
        pushUndoSnapshot()
        show(result)
        return true
    }

    override fun deleteAtLineEnd(clientKey: Long): Boolean {
        val lines = _uiState.value.lines
        val below = lines.getOrNull(lines.indexOfFirst { it.clientKey == clientKey } + 1) ?: return false
        return below.clientKey != lines.first().clientKey && backspaceAtLineStart(below.clientKey, isSettled = true)
    }

    fun appendLineAtEnd() {
        if (!canEdit) return
        if (_uiState.value.lines.size >= TextLimits.LINES) {
            fits(_uiState.value.lines + EditableLine(clientKey = 0L))
            return
        }
        val at = placeForNewLine(_uiState.value.lines, FontStyleStore.autoSortChecked.value)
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
                lineType = state.lines.lastOrNull()?.takeIf { !it.isPicture }?.lineType ?: NoteLineEntity.TYPE_TEXT,
                isChecked = false
            )
            state.copy(
                lines = state.lines.toMutableList().apply { add(at.coerceAtMost(size), newLine) },
                pendingFocusKey = newKey,
                pendingFocusOffset = 0
            )
        }
        markDirty()
    }

    fun writeAtTheEnd() {
        val last = _uiState.value.lines.lastOrNull() ?: return
        if (!last.isPicture && (last.lineType == NoteLineEntity.TYPE_TEXT || last.text.isBlank())) {
            if (canEdit) _uiState.update { it.copy(pendingFocusKey = last.clientKey, pendingFocusOffset = last.text.length) }
        } else {
            appendLineAtEnd()
        }
    }

    fun deleteLine(clientKey: Long): List<IndexedValue<EditableLine>> {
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

    fun addPictures(added: List<String>, atKey: Long?): Long? {
        if (!canEdit || added.isEmpty()) return null
        val lines = _uiState.value.lines
        val at = lines.indexOfFirst { it.clientKey == atKey }
        val from = when {
            at == -1 -> lines.size - if (lines.lastOrNull()?.isEmpty == true) 1 else 0
            lines[at].isEmpty -> at
            else -> at + 1
        }
        val rows = lines.toMutableList()
        rows.addAll(from, added.map { EditableLine(clientKey = allocateKey(), lineType = NoteLineEntity.TYPE_PICTURE, picture = it) })
        if (rows.getOrNull(from + added.size)?.isPicture != false) rows.add(from + added.size, EditableLine(clientKey = allocateKey()))
        if (!fits(rows)) return null
        pushUndoSnapshot()
        _uiState.update { it.copy(lines = rows) }
        flushSave()
        return rows[from].clientKey
    }

    val pictures: PictureStore get() = repository.pictures

    internal var sketching by mutableStateOf<SketchSession?>(null)
        private set

    internal fun openSketch(clientKey: Long?, at: Long? = null, onProblem: (Throwable) -> Unit = {}) {
        if (!canEdit || sketching != null) return
        if (clientKey == null) {
            sketching = SketchSession(null, StoredSketch(Sketch(), false, null), null, at)
            return
        }
        val written = line(clientKey)?.picture ?: return
        viewModelScope.launch {
            withContext(Dispatchers.Default) { runCatching { repository.pictures.sketch(checkNotNull(Picture.read(written))) } }
                .onSuccess { if (canEdit && sketching == null) sketching = SketchSession(clientKey, it, written) }
                .onFailure(onProblem)
        }
    }

    internal fun closeSketch() {
        sketching = null
    }

    private fun putSketch(session: SketchSession, picture: Picture): Boolean {
        val key = session.key?.takeIf { line(it) != null }
        if (key == null) {
            session.key = addPictures(listOf(picture.write()), session.at) ?: return false
            session.hasSnapshot = true
            return true
        }
        if (!session.hasSnapshot) pushUndoSnapshot()
        session.hasSnapshot = true
        replacePicture(key, picture.write())
        return true
    }

    private fun replacePicture(key: Long, next: String) {
        rewrite(key) { it.copy(picture = next) }
        flushSave()
    }

    internal fun saveSketch(session: SketchSession, onDone: (Boolean) -> Unit) {
        if (session.isSaving) return
        session.isSaving = true
        repository.saves.begin()
        viewModelScope.launch {
            try {
                val picture = runCatching { withContext(Dispatchers.IO) { repository.pictures.add(session.sketch) } }.getOrNull()
                val worked = picture != null && canEdit && putSketch(session, picture)
                session.isSaving = false
                onDone(worked)
            } finally {
                repository.saves.end()
            }
        }
    }

    internal fun draftSketch(isHiding: Boolean = false) {
        val session = sketching ?: return
        if (!canEdit || session.isSaving && !isHiding) return
        session.finishTyping()
        if (!session.isSaving && (!session.isChanged || session.sketch === session.drafted)) return
        if (session.isNew && session.drafted == null && session.sketch.isEmpty) return
        val before = session.saved.takeUnless { session.isNew || session.isSaving }
        val picture = runCatching { repository.pictures.add(session.sketch, isDraft = !session.isSaving, saved = before) }.getOrNull() ?: return
        if (putSketch(session, picture)) session.drafted = session.sketch
    }

    internal fun discardSketch(session: SketchSession) {
        if (session.isViewOnly || session.drafted == null || !canEdit) return
        val key = session.key?.takeIf { line(it) != null } ?: return
        if (session.isNew) {
            deleteLine(key)
            return
        }
        val before = session.origin?.takeIf { written ->
            runCatching { repository.pictures.sketch(checkNotNull(Picture.read(written))).isDraft }.getOrDefault(true).not()
        } ?: runCatching { repository.pictures.add(checkNotNull(session.saved)).write() }.getOrNull() ?: return
        replacePicture(key, before)
    }

    private fun bringIn(context: Context, work: suspend () -> Unit) {
        repository.saves.begin()
        (context.applicationContext as PaperTabsApp).appScope.launch(Dispatchers.Main) {
            try {
                work()
            } finally {
                repository.saves.end()
            }
        }
    }

    private suspend fun arrived(context: Context, added: List<String>, atKey: Long?) {
        if (added.isEmpty()) return
        val app = context.applicationContext as PaperTabsApp
        fun leave() {
            if (isDeleted) return
            repository.saves.begin()
            app.appScope.launch {
                try {
                    added.forEach { VoiceInbox.keep(app, noteId, it) }
                    VoiceInbox.deliver(app, saysWaiting = true)
                } finally {
                    repository.saves.end()
                }
            }
        }
        if (isCleared) return leave()
        val waits = _uiState.value.requiresUnlock
        if (waits) withContext(Dispatchers.IO) { added.forEach { VoiceInbox.keep(app, noteId, it) } }
        whenReadable { readable ->
            if (!readable || isCleared) return@whenReadable leave()
            val missing = added.filter { written -> Picture.read(written)?.let { lineOf(it.blob) } == null }
            if (missing.isNotEmpty()) addPictures(missing, atKey)
            if (waits) VoiceInbox.deliver(app)
        }
    }

    internal fun importSketchPhoto(context: Context, uri: Uri) {
        val resolver = context.applicationContext.contentResolver
        bringIn(context) {
            val ready = withContext(Dispatchers.Default) { runCatching { PictureImport.read(resolver, uri, false) }.getOrNull() }
            val session = sketching.takeUnless { isCleared }
            if (ready == null) {
                PaperSonarController.show(repository.text(R.string.picture_add_failed), tone = SonarTone.DESTRUCTIVE)
            } else if (session != null) {
                if (!session.addPhoto(SketchImage(ready.bytes, ready.width, ready.height))) PaperSonarController.show(repository.text(R.string.board_photos_full))
            } else {
                arrived(context, listOf(withContext(Dispatchers.IO) { repository.pictures.add(ready.bytes, ready.width, ready.height).write() }), null)
            }
        }
    }

    fun importPictures(context: Context, uris: List<Uri>, isFull: Boolean, leftover: File?, atKey: Long?) {
        val resolver = context.applicationContext.contentResolver
        bringIn(context) {
            var isTooBig = false
            val added = withContext(Dispatchers.Default) {
                uris.mapNotNull { uri ->
                    runCatching {
                        val ready = PictureImport.read(resolver, uri, isFull)
                        repository.pictures.add(ready.bytes, ready.width, ready.height).write()
                    }.onFailure { if (it is OutOfMemoryError) isTooBig = true }.getOrNull()
                }
            }
            leftover?.delete()
            arrived(context, added, atKey)
            if (added.size < uris.size) {
                PaperSonarController.show(repository.text(if (isTooBig) R.string.picture_too_big else R.string.picture_add_failed), tone = SonarTone.DESTRUCTIVE)
            }
        }
    }

    fun importAudio(context: Context, uris: List<Uri>, atKey: Long?) {
        val app = context.applicationContext
        PaperSonarController.show(repository.text(R.string.voice_adding), key = "voice-adding")
        bringIn(context) {
            val rate = if (FontStyleStore.highQualityVoice.value) HIGH_BIT_RATE else CLEAR_BIT_RATE
            val added = withContext(Dispatchers.Default) {
                uris.mapNotNull { uri -> runCatching { VoiceImport.read(app, repository.pictures, uri, rate) }.getOrNull() }
            }
            arrived(context, added, atKey)
            if (added.size < uris.size) {
                PaperSonarController.show(repository.text(R.string.voice_add_failed), tone = SonarTone.DESTRUCTIVE)
            }
        }
    }

    fun changePicture(clientKey: Long, picture: String) {
        if (!canEdit || line(clientKey)?.picture.let { it == null || it == picture }) return
        pushUndoSnapshot()
        rewrite(clientKey) { it.copy(picture = picture) }
        flushSave()
    }

    fun moveLine(clientKey: Long, by: Int) {
        val from = _uiState.value.lines.indexOfFirst { it.clientKey == clientKey }
        if (from == -1 || from + by !in _uiState.value.lines.indices) return
        beginLineDrag()
        moveLineDuringDrag(from, from + by)
        endLineDrag(cancelled = false)
    }

    fun setLineType(clientKey: Long, nextType: String): Boolean {
        if (!canEdit) return false
        val line = _uiState.value.lines.firstOrNull { it.clientKey == clientKey } ?: return false
        if (line.lineType == nextType) return false
        val rows = rowsOf(line, nextType, ::allocateKey)
        pushUndoSnapshot()
        _uiState.update { state ->
            state.copy(lines = state.lines.flatMap { if (it.clientKey == clientKey) rows else listOf(it) })
        }
        flushSave()
        return nextType == NoteLineEntity.TYPE_TEXT && plainNeighbours(_uiState.value.lines, clientKey) != null
    }

    fun joinPlainLines(clientKey: Long) {
        if (!canEdit) return
        val range = plainNeighbours(_uiState.value.lines, clientKey) ?: return
        pushUndoSnapshot()
        _uiState.update { it.copy(lines = joinPlain(it.lines, range)) }
        flushSave()
    }

    private val sorter = CheckedSorter()
    private val ticked = ArrayList<Long>()
    private var sorting: Job? = null

    private fun forgetTicks() {
        sorting?.cancel()
        ticked.clear()
    }

    private fun sortSoon(clientKey: Long) {
        ticked += clientKey
        sorting?.cancel()
        sorting = viewModelScope.launch {
            do delay(SORT_PAUSE_MS) while (lineDragBase != null)
            sortTicked()
        }
    }

    fun sortTicked() {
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

    fun toggleLineChecked(clientKey: Long) {
        if (!canEdit) return
        pushUndoSnapshot()
        rewrite(clientKey) { if (it.isChecklist) it.copy(isChecked = !it.isChecked) else it }
        if (FontStyleStore.autoSortChecked.value) sortSoon(clientKey)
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

    fun clearCompletedChecklistLines(): List<IndexedValue<EditableLine>> {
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

    fun putLinesBack(removed: List<IndexedValue<EditableLine>>): Boolean {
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
        if (undoStack.size > UNDO_STEPS) undoStack.removeFirst()
        redoStack.clear()
        undoSteps.close()
        _uiState.update { it.copy(canUndo = true, canRedo = false) }
        markDirty()
    }

    fun clearPendingFocus() {
        carry.clear()
        _uiState.update { it.copy(pendingFocusKey = null, pendingFocusOffset = 0) }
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

    private val isBlank: Boolean
        get() = _uiState.value.isBlank

    fun keep() {
        if (isBlank) return
        sortTicked()
        flushSave()
    }

    fun lastEdit(): Long? {
        val state = _uiState.value
        if (!state.isLoaded) return null
        val content = computeContentSnapshot(state.title, "", state.lines)
        val isWaiting = lastPersistedContent?.let { it.copy(colorHex = "") != content } == true
        return if (isWaiting) System.currentTimeMillis() else state.updatedAt.takeIf { it > openedAt }
    }

    fun leave(): NoteLeft {
        sortTicked()
        val state = _uiState.value
        val holdsRecording = VoiceRecorder.live.value?.noteId == noteId
        if (canEdit && isBlank && !holdsRecording && state.reminderAt == null && state.destructAt == null) {
            return if (hadText) trash(bringTextBack = true) else remove()
        }
        flushSave()
        return NoteLeft.Kept
    }

    fun deleteNote(): NoteLeft? {
        if (isOver) return null
        val state = _uiState.value
        val isUntouched = canEdit && isBlank && !hadText && state.reminderAt == null && state.destructAt == null
        return if (isUntouched || state.isDamaged) remove() else trash(bringTextBack = canEdit && isBlank)
    }

    private fun remove(): NoteLeft {
        isDeleted = true
        repository.saves.begin()
        flushScope.launch {
            try {
                runCatching { repository.permanentlyDelete(noteId) }
            } finally {
                repository.saves.end()
            }
        }
        return NoteLeft.Removed
    }

    private fun trash(bringTextBack: Boolean): NoteLeft {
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
                picture = line.picture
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
            val editedAt = repository.lastEditOf(noteId) ?: savedAt
            lastPersistedContent = snapshot
            savedRow = savedRow?.copy(updatedAt = editedAt, colorHex = state.colorHex)
            savedNote = if (persistedIds.size == state.lines.size) {
                SavedNote(
                    state.title,
                    state.colorHex,
                    state.lines.mapIndexed { index, line ->
                        SavedLine(persistedIds[index], line.text, line.lineType, line.isChecked, uuids[line.clientKey], line.picture)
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

    override fun onCleared() {
        super.onCleared()
        isCleared = true
        leaveVoice?.invoke()
        AppLockSession.removeNoteHolder(noteHolder)
        runWaiting(false)
        flushSave()
    }

    class Factory(
        private val noteId: Long,
        private val repository: NoteRepository,
        private val onBoard: () -> NoteWithLines? = { null }
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NoteEditorViewModel(noteId, repository, onBoard()) as T
        }
    }
}
