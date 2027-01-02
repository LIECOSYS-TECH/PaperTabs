// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.cutTo
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.local.newUuid
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.PictureHolder
import xyz.liecosys.papertabs.data.repository.Retouch
import xyz.liecosys.papertabs.data.repository.announceSplit
import xyz.liecosys.papertabs.data.repository.hold
import xyz.liecosys.papertabs.data.repository.letGo
import xyz.liecosys.papertabs.data.repository.observeAllFolders
import xyz.liecosys.papertabs.data.repository.waitUntilTime
import xyz.liecosys.papertabs.data.voice.VoiceHolder
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.sketch.SketchSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal fun NoteLineEntity.toEditableLine(key: Long) = EditableLine(
    clientKey = key,
    dbId = id,
    text = text,
    lineType = effectiveType(),
    isChecked = isChecked,
    uuid = uuid,
    picture = picture,
    isIndented = isIndented
)

@OptIn(FlowPreview::class)
class NoteEditorViewModel(
    val noteId: Long,
    internal val repository: NoteRepository,
    onBoard: NoteWithLines? = null
) : ViewModel(), LineEditor {
    private val nextKey = AtomicLong(1L)

    internal fun allocateKey(): Long = nextKey.getAndIncrement()

    internal val carry = EnterCarry(::allocateKey)
    internal val shownFirst: Map<Long, Long>
    internal val _uiState = MutableStateFlow(NoteEditorUiState(noteId = noteId))
    val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()
    private val saveTrigger = MutableStateFlow(0L)
    internal val saveMutex = Mutex()

    @Volatile
    internal var isDeleted = false

    @Volatile
    internal var isLeaving = false

    @Volatile
    internal var isCleared = false

    internal var hadText = false
    internal var textAtOpening: EditorSnapshot? = null
    internal var openedAt = 0L
    internal var lastPersistedContent: PersistedContentSnapshot? = null
    internal var savedNote: SavedNote? = null
    internal var savedRow: NoteEntity? = null
    internal val waitingForText = ArrayDeque<(Boolean) -> Unit>()
    private val noteHolder: () -> Boolean = { dropPlaintext() }

    @Volatile
    internal var hideCount = 0

    internal val undoStack = ArrayDeque<EditorSnapshot>()
    internal val redoStack = ArrayDeque<EditorSnapshot>()
    internal val undoSteps = UndoSteps()
    internal var justMarked: TypedMark? = null
    internal val flushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    internal val voiceHolder = object : VoiceHolder {
        override fun take(written: String, replaces: String?) = addVoice(written, replaces)
        override fun has(blob: String) = lineOf(blob) != null
    }

    internal fun lineOf(blob: String) = _uiState.value.lines.firstOrNull { it.picture?.let(Picture::read)?.blob == blob }

    internal val isOver: Boolean
        get() = isDeleted || isLeaving || _uiState.value.closed != null || _uiState.value.notFoundError

    internal val canEdit: Boolean
        get() {
            val s = _uiState.value
            return s.isLoaded && !s.requiresUnlock && !s.decryptionError && !s.notFoundError && !isDeleted && !isLeaving
        }

    internal val holder = PictureHolder().also(repository::hold)
    internal val heldTexts = HashMap<String, String>()
    internal var loads = 0
    internal var cursor: CursorPlace? = null

    internal fun markDirty() {
        if (!canEdit) return
        saveTrigger.value = saveTrigger.value + 1L
    }

    fun updateTitle(newTitle: String) {
        if (!canEdit || newTitle == _uiState.value.title) return
        if ('\n' in newTitle || '\r' in newTitle) {
            val paste = pasteIntoTitle(newTitle, _uiState.value.lines, ::allocateKey)
            if (!fits(paste.lines)) return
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

    internal var wasRefused = false

    internal fun fits(lines: List<EditableLine>): Boolean {
        val fits = lines.size <= TextLimits.LINES || lines.size <= _uiState.value.lines.size
        if (!fits) wasRefused = true
        if (!fits) PaperSonarController.show(repository.text(R.string.lines_limit), tone = SonarTone.WARNING, key = "text-limit")
        return fits
    }

    val folders: Flow<List<FolderEntity>> = repository.observeAllFolders()
    internal var isMakingFolder = false
    internal var isCopying = false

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

    override fun line(clientKey: Long): EditableLine? =
        _uiState.value.lines.firstOrNull { it.clientKey == clientKey }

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

    override fun startList(clientKey: Long, typed: TypedMark): Boolean {
        if (!canEdit) return false
        val added = typed.turn(line(clientKey) ?: return false) { 0L }.drop(1)
        if (added.isNotEmpty() && !fits(_uiState.value.lines + added)) return false
        updateLineText(clientKey, typed.text)
        pushUndoSnapshot()
        putRows(clientKey, typed.turn(line(clientKey) ?: return false, ::allocateKey))
        justMarked = typed
        markDirty()
        return true
    }

    internal var wordsToFind: String? = null

    internal fun takeWordsToFind(): String? = wordsToFind.also { wordsToFind = null }

    override fun backspaceAtLineStart(clientKey: Long, isSettled: Boolean): Boolean = joinUp(clientKey, isSettled, movesOut = true)

    private fun joinUp(clientKey: Long, isSettled: Boolean, movesOut: Boolean): Boolean {
        if (!canEdit) return false
        if (bringMarkBack(clientKey)) return true
        if (isEnterWaiting(clientKey, isSettled)) {
            shown()?.let(carry::back)?.let(::show)
            return true
        }
        val result = backspaceAtStart(_uiState.value.lines, clientKey, movesOut) ?: return false
        carry.clear()
        pushUndoSnapshot()
        show(result)
        return true
    }

    override fun deleteAtLineEnd(clientKey: Long): Boolean {
        val lines = _uiState.value.lines
        val below = lines.getOrNull(lines.indexOfFirst { it.clientKey == clientKey } + 1) ?: return false
        return below.clientKey != lines.first().clientKey && joinUp(below.clientKey, isSettled = true, movesOut = false)
    }

    val pictures: PictureStore get() = repository.pictures
    internal var sketching by mutableStateOf<SketchSession?>(null)
    internal var retouch: Retouch? = null
    internal var hasRetouchFile = false
    internal var arriving = 0
    internal var wasLeftBlank = false
    internal val sorter = CheckedSorter()
    internal val ticked = ArrayList<Long>()
    internal var sorting: Job? = null
    internal var lineDragBase: EditorSnapshot? = null
    internal var lineDragKey: Long? = null

    fun clearPendingFocus() {
        carry.clear()
        _uiState.update { it.copy(pendingFocusKey = null, pendingFocusOffset = 0) }
    }

    internal val isBlank: Boolean
        get() = _uiState.value.isBlank

    override fun onCleared() {
        super.onCleared()
        isCleared = true
        leaveVoice?.invoke()
        AppLockSession.removeNoteHolder(noteHolder)
        runWaiting(false)
        flushSave()
        flushScope.launch { saveMutex.withLock { repository.letGo(holder) } }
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
