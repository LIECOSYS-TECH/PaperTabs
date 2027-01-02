// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.cleanText
import xyz.liecosys.papertabs.data.cutTo
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.QuickDraft
import xyz.liecosys.papertabs.data.repository.StoredDraft
import xyz.liecosys.papertabs.data.repository.addLines
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNoteFromQuickCaptureLines
import xyz.liecosys.papertabs.data.repository.observeAllFolders
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.board.TextFile
import xyz.liecosys.papertabs.ui.components.plainError
import xyz.liecosys.papertabs.ui.editor.EditableLine
import xyz.liecosys.papertabs.ui.editor.EnterCarry
import xyz.liecosys.papertabs.ui.editor.JoinResult
import xyz.liecosys.papertabs.ui.editor.LineEditor
import xyz.liecosys.papertabs.ui.editor.ParsedNote
import xyz.liecosys.papertabs.ui.editor.TypedMark
import xyz.liecosys.papertabs.ui.editor.backspaceAtStart
import xyz.liecosys.papertabs.ui.editor.cleanBreaks
import xyz.liecosys.papertabs.ui.editor.parseMarkedRows
import xyz.liecosys.papertabs.ui.editor.parseNote
import xyz.liecosys.papertabs.ui.editor.pasteIntoTitle
import xyz.liecosys.papertabs.ui.editor.pasteMarkedRows
import xyz.liecosys.papertabs.ui.editor.rowsOf
import xyz.liecosys.papertabs.widget.BoardRow
import xyz.liecosys.papertabs.widget.loadWidgetChoices

internal data class Incoming(
    val subject: String = "",
    val text: String = "",
    val file: Uri? = null,
    val isCut: Boolean = false
) {
    companion object {
        fun of(subject: CharSequence?, text: CharSequence?, file: Uri?): Incoming {
            val body = cleanText(text?.take(TextLimits.SHARED_CHARS + 1)?.toString().orEmpty())
            val rows = body.cutTo(TextLimits.SHARED_CHARS).lineSequence().take(TextLimits.SHARED_LINES).joinToString("\n")
            return Incoming(
                subject = cleanText(subject?.take(TextLimits.SUBJECT)?.toString().orEmpty()),
                text = rows,
                file = file,
                isCut = rows.length < body.length || (text?.length ?: 0) > TextLimits.SHARED_CHARS
            )
        }
    }
}

internal data class QuickCaptureState(
    val title: String = "",
    val colorHex: String,
    val listMode: String = NoteLineEntity.TYPE_TEXT,
    val lines: List<EditableLine>,
    val pendingFocusKey: Long? = null,
    val pendingFocusOffset: Int = 0,
    val error: String? = null,
    val arrived: QuickDraft? = null,
    val hasOtherDraft: Boolean = false,
    val isSaving: Boolean = false,
    val isClosed: Boolean = false
) {
    val isBlank: Boolean
        get() = title.isBlank() && lines.all { it.text.isBlank() }

    fun toDraft() = QuickDraft(
        title = title,
        colorHex = colorHex,
        listMode = listMode,
        lines = lines.map { QuickCaptureLineInput(it.text, it.lineType, it.isChecked, isIndented = it.isIndented) }
    )
}

private val BARE_BOX = Regex("""^\s*\[([ xX]?)] """)

internal fun sharedLines(body: String): List<QuickCaptureLineInput> {
    val text = cleanBreaks(body).text
    val block = LongText.split(text).map { QuickCaptureLineInput(it, NoteLineEntity.TYPE_TEXT) }
    val rows = text.split('\n')
    val marks = parseMarkedRows(rows.map { row -> BARE_BOX.replace(row) { "- [${it.groupValues[1].ifEmpty { " " }}] " } })
    if (marks.all { it == null }) return block
    val lines = ArrayList<QuickCaptureLineInput>()
    val plain = ArrayList<String>()
    fun add(text: String, type: String, isChecked: Boolean = false) {
        if (text.isNotBlank()) LongText.split(text).forEach { lines += QuickCaptureLineInput(it, type, isChecked) }
    }
    fun closePlain() {
        add(plain.joinToString("\n").trim('\n'), NoteLineEntity.TYPE_TEXT)
        plain.clear()
    }
    rows.forEachIndexed { at, row ->
        val mark = marks[at]
        if (mark == null) {
            plain += row
        } else {
            closePlain()
            add(mark.text, mark.lineType, mark.isChecked)
        }
    }
    closePlain()
    return if (lines.isEmpty() || lines.size > TextLimits.LINES) block else lines
}

@OptIn(FlowPreview::class)
internal class QuickCaptureViewModel(
    private val repository: NoteRepository,
    private val appScope: CoroutineScope,
    private val text: (Int) -> String,
    private val isVaultReady: suspend () -> Boolean,
    private val isAppLocked: () -> Boolean,
    private val readFile: (Uri) -> Result<TextFile>,
    private val onSaveFailed: () -> Unit,
    private val onSaved: (isAdded: Boolean) -> Unit = {},
    private val rememberFolder: (Long?) -> Unit = {}
) : ViewModel(), LineEditor {

    private val nextKey = AtomicLong(1L)
    private fun newKey(): Long = nextKey.getAndIncrement()
    private val carry = EnterCarry(::newKey)

    private val _state = MutableStateFlow(blank())
    val state: StateFlow<QuickCaptureState> = _state.asStateFlow()

    private val changes = MutableStateFlow(0L)
    private val opening = Mutex()
    private val storing = Mutex()

    @Volatile
    private var draftId: Int? = null
    private var stored: QuickDraft? = null

    @Volatile
    private var isOver = false

    init {
        viewModelScope.launch {
            changes.drop(1).debounce(STORE_AFTER_MS).collect { store() }
        }
    }

    private fun blank(): QuickCaptureState {
        val line = EditableLine(clientKey = newKey())
        return QuickCaptureState(
            colorHex = AppSettings.defaultNoteColor.value,
            lines = listOf(line),
            pendingFocusKey = line.clientKey
        )
    }

    private fun edit(change: (QuickCaptureState) -> QuickCaptureState) {
        if (_state.value.isSaving) return
        val before = _state.value.lines.size
        if (change(_state.value).lines.size.let { it > TextLimits.LINES && it > before }) return showError(text(R.string.lines_limit))
        _state.update { change(it).copy(error = null) }
        changes.value++
    }

    fun open(incoming: Incoming?) {
        viewModelScope.launch {
            opening.withLock {
                if (!isVaultReady()) return@withLock
                if (isOver && incoming != null) {
                    leaving?.join()
                    startAgain()
                }
                if (_state.value.isBlank && !isAppLocked()) {
                    repository.drafts.latest(draftId)?.let { if (_state.value.isBlank) show(it.draft, it.id) }
                }
                incoming?.let { receive(it) }
                lookForOtherDraft()
            }
        }
    }

    private var leaving: Job? = null

    private suspend fun startAgain() = storing.withLock {
        draftId = null
        stored = null
        carry.clear()
        _state.value = blank()
        isOver = false
    }

    private suspend fun lookForOtherDraft() {
        val exists = repository.drafts.exists(draftId)
        _state.update { it.copy(hasOtherDraft = exists) }
    }

    private suspend fun receive(incoming: Incoming) {
        var title = incoming.subject
        var body = incoming.text
        val file = incoming.file
        var fromFile: ParsedNote? = null
        if (file != null && body.isBlank()) {
            withContext(Dispatchers.IO) { readFile(file) }
                .onSuccess {
                    val parsed = if (it.name.endsWith(".md", ignoreCase = true)) parseNote(it.name, it.text) else null
                    if (parsed != null && parsed.lines.size <= TextLimits.SHARED_LINES) {
                        fromFile = parsed
                        title = parsed.title.ifBlank { title }
                    } else {
                        body = it.text
                        if (title.isBlank()) title = it.name.substringBeforeLast('.')
                    }
                }
                .onFailure { failure ->
                    _state.update { it.copy(error = plainError(repository::text, failure, R.string.file_unreadable)) }
                    return
                }
        }
        val draft = QuickDraft(
            title = title.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty(),
            colorHex = AppSettings.defaultNoteColor.value,
            listMode = NoteLineEntity.TYPE_TEXT,
            lines = fromFile?.lines?.map { QuickCaptureLineInput(it.text, it.lineType, it.isChecked, isIndented = it.isIndented) } ?: sharedLines(body)
        ).let { made -> made.copy(listMode = made.lines.map { it.lineType }.distinct().singleOrNull() ?: NoteLineEntity.TYPE_TEXT) }
        when {
            draft.isBlank -> Unit
            _state.value.isBlank -> storing.withLock {
                draftId?.let { id -> runCatching { repository.drafts.delete(id) } }
                showNew(draft)
            }
            else -> _state.update { it.copy(arrived = draft) }
        }
        if (incoming.isCut) showError(text(R.string.shared_text_cut))
    }

    private fun showNew(draft: QuickDraft) {
        show(draft, null)
        changes.value++
    }

    private fun show(draft: QuickDraft, id: Int?) {
        carry.clear()
        val lines = draft.lines.map {
            EditableLine(clientKey = newKey(), text = it.text, lineType = it.lineType, isChecked = it.isChecked, isIndented = it.isIndented)
        }.ifEmpty { listOf(EditableLine(clientKey = newKey())) }
        draftId = id
        stored = draft.takeIf { id != null }
        _state.update {
            QuickCaptureState(
                title = draft.title,
                colorHex = draft.colorHex,
                listMode = draft.listMode,
                lines = lines,
                pendingFocusKey = lines.last().clientKey,
                pendingFocusOffset = lines.last().text.length,
                hasOtherDraft = it.hasOtherDraft
            )
        }
    }

    private suspend fun write(draft: QuickDraft): Boolean = storing.withLock {
        if (draft == stored) return@withLock true
        runCatching {
            if (draft.isBlank) {
                draftId?.let { repository.drafts.delete(it) }
                draftId = null
            } else {
                draftId = repository.drafts.save(draftId, draft)
            }
            stored = draft
        }.isSuccess
    }

    fun store() {
        if (isOver) return
        val current = _state.value
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (!isVaultReady()) return@launch
            write(current.toDraft())
        }
    }

    fun storeForLater() {
        val arrived = _state.value.arrived
        store()
        if (arrived != null && !isOver) {
            _state.update { it.copy(arrived = null) }
            appScope.launch {
                runCatching { repository.drafts.save(null, arrived) }.onFailure {
                    _state.update { it.copy(arrived = it.arrived ?: arrived, error = text(R.string.quick_save_failed)) }
                }
            }
        }
    }

    fun openOtherDraft() {
        viewModelScope.launch {
            opening.withLock {
                if (!isVaultReady() || !write(_state.value.toDraft())) return@withLock
                val other: StoredDraft = repository.drafts.latest(draftId) ?: return@withLock
                storing.withLock { show(other.draft, other.id) }
                lookForOtherDraft()
            }
        }
    }

    fun showError(message: String) = _state.update { it.copy(error = message) }

    fun keepDraft() = _state.update { it.copy(arrived = null) }

    fun replaceDraft() {
        val arrived = _state.value.arrived ?: return
        viewModelScope.launch {
            storing.withLock {
                draftId?.let { id -> runCatching { repository.drafts.delete(id) } }
                showNew(arrived)
            }
        }
    }

    fun keepBoth() {
        val arrived = _state.value.arrived ?: return
        saveNote(onFailure = { it.copy(arrived = arrived) }) { showNew(arrived) }
    }

    fun save() {
        if (_state.value.isBlank) {
            showError(text(R.string.write_something_first))
            focusFirstLine()
            return
        }
        val arrived = _state.value.arrived
        saveNote(onFailure = { it.copy(arrived = arrived) }) { finish() }
    }

    suspend fun openNotes(): List<BoardRow> = loadWidgetChoices(repository.appContext)

    fun addToNote(noteId: Long) {
        val arrived = _state.value.arrived
        saveNote(onFailure = { it.copy(arrived = arrived) }, into = noteId) { finish() }
    }

    private fun saveNote(onFailure: (QuickCaptureState) -> QuickCaptureState, into: Long? = null, onKept: () -> Unit) {
        val current = _state.value
        if (current.isSaving || isOver) return
        _state.update { it.copy(isSaving = true, error = null, arrived = null) }
        repository.saves.begin()
        leaving = appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val draft = current.toDraft()
                val folderId = AppSettings.quickFolder.value
                val kept = isVaultReady() && write(draft)
                val id = draftId
                withContext(Dispatchers.Main) {
                    if (kept) {
                        onKept()
                    } else {
                        _state.update {
                            onFailure(it.copy(isSaving = false, error = text(R.string.quick_save_failed)))
                        }
                    }
                }
                if (!kept) return@launch
                runCatching {
                    val isAdded = into != null && repository.addLines(into, draft.title, draft.lines)
                    if (!isAdded) repository.createNoteFromQuickCaptureLines(draft.title, draft.lines, draft.colorHex, folderId)
                    isAdded
                }.onSuccess { isAdded ->
                    withContext(Dispatchers.Main) { onSaved(isAdded) }
                    runCatching { id?.let { repository.drafts.delete(it) } }
                }.onFailure { onSaveFailed() }
            } finally {
                repository.saves.end()
            }
        }
    }

    fun discard() {
        finish()
        leaving = appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            storing.withLock {
                draftId?.let { id -> runCatching { repository.drafts.delete(id) } }
            }
        }
    }

    private fun finish() {
        isOver = true
        _state.update { it.copy(isClosed = true) }
    }

    fun selectColor(hex: String) = edit { it.copy(colorHex = hex) }

    fun updateTitle(newTitle: String) {
        if (newTitle == _state.value.title) return
        if ('\n' !in newTitle && '\r' !in newTitle) {
            edit { it.copy(title = newTitle.cutTo(TextLimits.TITLE)) }
            if (newTitle.length > TextLimits.TITLE) showError(text(R.string.title_limit))
            return
        }
        val paste = pasteIntoTitle(newTitle, _state.value.lines, ::newKey)
        edit { it.copy(title = paste.title.cutTo(TextLimits.TITLE), lines = paste.lines) }
    }

    fun focusFirstLine() = _state.update { state ->
        val first = state.lines.first()
        state.copy(pendingFocusKey = first.clientKey, pendingFocusOffset = first.text.length)
    }

    val folders: Flow<List<FolderEntity>> = repository.observeAllFolders()

    fun chooseFolder(folderId: Long?) = rememberFolder(folderId)

    private var isMakingFolder = false

    fun chooseNewFolder(name: String) {
        if (isMakingFolder) return
        isMakingFolder = true
        viewModelScope.launch {
            runCatching { repository.createFolder(name) }
                .also { isMakingFolder = false }
                .onSuccess(rememberFolder)
                .onFailure { showError(text(R.string.folder_failed)) }
        }
    }

    fun setListMode(next: String) {
        val before = _state.value
        if (before.isSaving || before.listMode == next) return
        carry.clear()
        val rows = if (next == NoteLineEntity.TYPE_TEXT) joined(before.lines) else before.lines.flatMap { rowsOf(it, next, ::newKey) }
        edit {
            val moved = if (rows.size == it.lines.size) it else it.copy(
                pendingFocusKey = rows.last().clientKey,
                pendingFocusOffset = rows.last().text.length
            )
            moved.copy(listMode = next, lines = rows)
        }
    }

    private fun joined(lines: List<EditableLine>): List<EditableLine> {
        val written = lines.filter { it.text.isNotBlank() }
        return LongText.split(written.joinToString("\n") { it.text }).mapIndexed { index, part ->
            EditableLine(clientKey = if (index == 0) lines.first().clientKey else newKey(), text = part)
        }
    }

    fun toggleChecked(clientKey: Long) = edit { state ->
        state.copy(lines = state.lines.map { if (it.clientKey == clientKey) it.copy(isChecked = !it.isChecked) else it })
    }

    fun clearPendingFocus() {
        carry.clear()
        _state.update { it.copy(pendingFocusKey = null, pendingFocusOffset = 0) }
    }

    override fun line(clientKey: Long): EditableLine? =
        _state.value.lines.firstOrNull { it.clientKey == clientKey }

    override fun updateLineText(clientKey: Long, newText: String) {
        val line = line(clientKey) ?: return
        if (line.text == newText) return
        justMarked = null
        val parts = LongText.split(newText)
        val rows = parts.mapIndexed { index, part ->
            if (index == 0) line.copy(text = part) else line.copy(clientKey = newKey(), text = part, isChecked = false)
        }
        edit { state ->
            val lines = state.lines.flatMap { if (it.clientKey == clientKey) rows else listOf(it) }
            if (rows.size == 1) return@edit state.copy(lines = lines)
            state.copy(
                lines = lines,
                pendingFocusKey = rows.last().clientKey,
                pendingFocusOffset = rows.last().text.length
            )
        }
    }

    private fun shown(): JoinResult? =
        _state.value.let { state -> state.pendingFocusKey?.let { JoinResult(state.lines, it, state.pendingFocusOffset) } }

    private fun show(result: JoinResult) = edit {
        it.copy(lines = result.lines, pendingFocusKey = result.focusKey, pendingFocusOffset = result.focusOffset)
    }

    override fun breakListLine(clientKey: Long, newText: String, caret: Int) {
        carry.start(_state.value.lines, clientKey, newText, caret)?.let(::show)
    }

    override fun pasteMarkedList(clientKey: Long, newText: String, caret: Int): Boolean {
        val result = pasteMarkedRows(_state.value.lines, clientKey, newText, caret, ::newKey) ?: return false
        carry.clear()
        show(result)
        return true
    }

    override fun isEnterWaiting(clientKey: Long, isSettled: Boolean): Boolean =
        _state.value.pendingFocusKey != null && carry.carriesFrom(clientKey, isSettled)

    override fun typeWhileEnterWaits(newText: String, caret: Int, isSettled: Boolean) {
        shown()?.let { carry.more(it, newText, caret, isSettled) }?.let(::show)
    }

    private var justMarked: TypedMark? = null

    override fun startList(clientKey: Long, typed: TypedMark): Boolean {
        val rows = typed.turn(line(clientKey) ?: return false, ::newKey)
        edit { state -> state.copy(lines = state.lines.flatMap { if (it.clientKey == clientKey) rows else listOf(it) }) }
        if (line(clientKey)?.lineType != typed.lineType) return false
        justMarked = typed
        return true
    }

    private fun bringMarkBack(clientKey: Long): Boolean {
        val back = justMarked?.takeIf { it.key == clientKey }?.bringBack(_state.value.lines) ?: return false
        justMarked = null
        show(back)
        return true
    }

    fun writeAtTheEnd() {
        val last = _state.value.lines.last()
        if (last.lineType == NoteLineEntity.TYPE_TEXT || last.text.isBlank()) {
            _state.update { it.copy(pendingFocusKey = last.clientKey, pendingFocusOffset = last.text.length) }
        } else {
            val line = EditableLine(
                clientKey = newKey(),
                lineType = if (last.isHeading) NoteLineEntity.TYPE_TEXT else last.lineType,
                isIndented = last.isIndented
            )
            show(JoinResult(_state.value.lines + line, line.clientKey, 0))
        }
    }

    override fun backspaceAtLineStart(clientKey: Long, isSettled: Boolean): Boolean {
        if (bringMarkBack(clientKey)) return true
        if (isEnterWaiting(clientKey, isSettled)) {
            shown()?.let(carry::back)?.let(::show)
            return true
        }
        val result = backspaceAtStart(_state.value.lines, clientKey) ?: return false
        carry.clear()
        show(result)
        return true
    }

    override fun deleteAtLineEnd(clientKey: Long): Boolean {
        val lines = _state.value.lines
        val below = lines.getOrNull(lines.indexOfFirst { it.clientKey == clientKey } + 1) ?: return false
        return below.clientKey != lines.first().clientKey && backspaceAtLineStart(below.clientKey, isSettled = true)
    }

    private companion object {
        const val STORE_AFTER_MS = 1_000L
    }
}
