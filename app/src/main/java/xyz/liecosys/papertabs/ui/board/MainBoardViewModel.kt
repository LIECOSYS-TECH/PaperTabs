// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.DamagedNoteException
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.cleanupExpiredDestructNotes
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.observeAllFolders
import xyz.liecosys.papertabs.data.repository.observeAllNotes
import xyz.liecosys.papertabs.data.repository.observeTrashedNotes
import xyz.liecosys.papertabs.data.repository.purgeExpiredTrash
import xyz.liecosys.papertabs.data.repository.wasBurned
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SAVE_FAILED
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.security.AppLockSession

data class MainBoardUiState(
    val notes: List<NoteWithLines> = emptyList(),
    val trashedNotes: List<NoteWithLines> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val counts: NoteCounts = NoteCounts(),
    val isLoaded: Boolean = false,
    val isTrashLoaded: Boolean = false
)

class MainBoardViewModel(
    internal val repository: NoteRepository
) : ViewModel() {
    internal val changes = BoardChanges()
    internal val writing = Mutex()
    internal val localDragOrder = MutableStateFlow<List<Long>?>(null)
    private val _newNoteId = MutableStateFlow<Long?>(null)
    val newNoteId: StateFlow<Long?> = _newNoteId.asStateFlow()
    private var isMakingNote = false
    val searchText = MutableStateFlow("")
    internal val _justEdited = MutableStateFlow<JustEdited?>(null)
    internal val justEdited: StateFlow<JustEdited?> = _justEdited.asStateFlow()

    fun noteWasLeft(noteId: Long, editedAt: Long?) {
        if (lastLeft == noteId to editedAt) return
        lastLeft = noteId to editedAt
        if (editedAt != null) _justEdited.value = JustEdited(noteId, editedAt)
        returnsTo = noteId
    }

    private var lastLeft: Pair<Long, Long?>? = null

    var returnsTo by mutableStateOf<Long?>(null)
        private set

    var cardsInView = 0

    internal var found: Pair<Long, String>? = null

    fun takeFound(noteId: Long): String? = found?.takeIf { it.first == noteId }?.second.also { found = null }

    fun noteIsOpen() {
        lastLeft = null
    }

    fun takeReturn(): Long? = returnsTo.also { returnsTo = null }

    internal fun nameOf(ids: Collection<Long>): String {
        val note = ids.singleOrNull()?.let { id -> uiState.value.notes.firstOrNull { it.note.id == id }?.note }
        val hidden = note != null && note.isLocked && AppSettings.hideLockedTitles.value
        return when {
            ids.size > 1 -> text(R.string.change_failed_many, ids.size)
            note == null || hidden || note.title.isBlank() -> text(R.string.change_failed)
            else -> text(R.string.change_failed_named, note.title.trim())
        }
    }

    internal fun text(id: Int, vararg args: Any): String = repository.text(id, *args)

    internal fun change(
        made: BoardChange,
        failed: () -> String = { nameOf(made.notes.keys) },
        work: suspend () -> Unit
    ): BoardChange {
        val failure = failed()
        changes.add(made)
        viewModelScope.launch {
            try {
                writing.withLock { work() }
                changes.awaitStored(made::isShownIn)
            } catch (e: CancellationException) {
                throw e
            } catch (_: DamagedNoteException) {
                sayKept()
            } catch (_: Exception) {
                PaperSonarController.show(
                    message = failure,
                    tone = SonarTone.DESTRUCTIVE,
                    actionLabel = text(R.string.retry),
                    onAction = { change(BoardChange(made.notes, made.folders), { failure }, work) },
                    key = SAVE_FAILED
                )
            } finally {
                changes.remove(made)
            }
        }
        return made
    }

    internal fun notesOf(ids: Collection<Long>): List<NoteEntity> =
        uiState.value.notes.mapNotNull { item -> item.note.takeIf { it.id in ids } }

    internal fun <T> changeNotes(
        ids: Collection<Long>,
        value: T,
        valueOf: (NoteEntity) -> T,
        patch: (T) -> NotePatch,
        write: suspend (List<Long>, T) -> Unit
    ): () -> Unit {
        val before = notesOf(ids).associate { it.id to valueOf(it) }
        val made = change(BoardChange(ids.associateWith { patch(value) })) { write(ids.toList(), value) }
        return {
            changes.remove(made)
            change(BoardChange(before.mapValues { patch(it.value) })) {
                before.entries.groupBy({ it.value }, { it.key }).forEach { (old, group) -> write(group, old) }
            }
        }
    }

    internal val deleted = UndoPile { text(R.string.undo) }

    private val forgetDeleted = {
        val hidNote = _reading.value?.note?.isLocked == true
        if (hidNote || AppSettings.appLockEnabled.value) stopReading()
        deleted.forget()
        hidNote
    }

    init {
        AppLockSession.addNoteHolder(forgetDeleted)
        viewModelScope.launch {
            repository.purgeExpiredTrash(AppSettings.trashRetentionDays.value.toLong())
            repository.cleanupExpiredDestructNotes()
        }
    }

    private val areNotesRead = MutableStateFlow(false)

    private val trashAfterNotes: Flow<List<NoteWithLines>?> = flow {
        emit(null)
        areNotesRead.first { it }
        emitAll(repository.observeTrashedNotes())
    }

    private val boardContent: Flow<MainBoardUiState> = combine(
        repository.observeAllNotes(),
        trashAfterNotes,
        repository.observeAllFolders(),
        localDragOrder,
        changes.pending
    ) { dbNotes, readTrash, folders, dragOrder, pending ->
        val trashed = readTrash ?: changes.stored.value.trashed
        changes.stored.value = StoredBoard(dbNotes, trashed, folders)
        val base = if (dragOrder == null) dbNotes else dbNotes.inOrder(dragOrder)
        val shown = changes.shownNotes(base, pending)
        val shownFolders = changes.shownFolders(folders, pending)
        MainBoardUiState(
            notes = shown,
            trashedNotes = changes.shownTrash(trashed, pending),
            folders = shownFolders,
            counts = NoteCounts.of(shown, shownFolders),
            isLoaded = true,
            isTrashLoaded = readTrash != null || uiState.value.isTrashLoaded
        ).also { if (dbNotes.none { note -> note.isPreview }) areNotesRead.value = true }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MainBoardUiState> = AppLockSession.isUnlocked.flatMapLatest { unlocked ->
        if (unlocked) boardContent else emptyFlow()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainBoardUiState()
    )

    val searchHits: StateFlow<SearchHits> = searchHits(
        searchText,
        uiState.map { it.notes },
        AppSettings.hideLockedTitles,
        text(R.string.voice_note)
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchHits.None
    )

    fun createNewNote(folderId: Long? = null, colorHex: String? = null, asChecklist: Boolean = false, onCreated: (Long) -> Unit) {
        if (isMakingNote) return
        isMakingNote = true
        viewModelScope.launch {
            try {
                val newId = repository.createNewNote(folderId, colorHex, asChecklist)
                showWhenReady(newId)
                onCreated(newId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PaperSonarController.show(text(R.string.new_note_failed), tone = SonarTone.DESTRUCTIVE)
            } finally {
                isMakingNote = false
            }
        }
    }

    fun burned(noteId: Long): Boolean = repository.wasBurned(noteId)

    fun showWhenReady(noteId: Long?) {
        _newNoteId.value = noteId
    }

    internal var isMakingFolder = false
    internal val _placing = MutableStateFlow<List<Long>?>(null)
    val placing: StateFlow<List<Long>?> = _placing.asStateFlow()

    fun bulkSetPinned(noteIds: Set<Long>, isPinned: Boolean): () -> Unit =
        changeNotes(noteIds, isPinned, { it.isPinned }, { NotePatch(pinned = it) }, repository::bulkSetPinned)

    fun tick(noteId: Long, lineId: Long, isChecked: Boolean, canUndo: Boolean = true) {
        change(BoardChange(mapOf(noteId to NotePatch(ticks = mapOf(lineId to isChecked))))) {
            check(repository.setLineChecked(noteId, lineId, isChecked, keepsPlace = true)) { "not ticked" }
            if (canUndo) PaperSonarController.show(
                message = text(if (isChecked) R.string.ticked else R.string.unticked),
                tone = SonarTone.SUCCESS,
                actionLabel = text(R.string.undo),
                onAction = { tick(noteId, lineId, !isChecked, canUndo = false) },
                key = "board-tick"
            )
        }
    }

    fun bulkUpdateColor(noteIds: Set<Long>, colorHex: String): () -> Unit =
        changeNotes(noteIds, colorHex, { it.colorHex }, { NotePatch(color = it) }, repository::bulkUpdateColor)

    internal val _broughtBack = MutableStateFlow(emptySet<Long>())
    val broughtBack: StateFlow<Set<Long>> = _broughtBack.asStateFlow()
    internal val _reading = MutableStateFlow<NoteWithLines?>(null)
    val reading: StateFlow<NoteWithLines?> = _reading.asStateFlow()
    internal val backup = BackupTransfer(repository, viewModelScope)
    val folderToOpen = MutableStateFlow<Long?>(null)
    internal val fileProblems = MutableStateFlow(emptyList<FileProblem>())

    override fun onCleared() {
        AppLockSession.removeNoteHolder(forgetDeleted)
        backup.close()
    }

    class Factory(private val repository: NoteRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainBoardViewModel(repository) as T
        }
    }
}
