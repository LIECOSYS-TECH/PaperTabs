// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.data.isEmptyDocument
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.ui.components.SAVE_FAILED
import xyz.liecosys.papertabs.ui.components.PaperFolds
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import xyz.liecosys.papertabs.ui.editor.NoteLeft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.ui.components.ProgressMessage
import android.provider.DocumentsContract
import android.net.Uri
import android.content.Context
import xyz.liecosys.papertabs.data.repository.ReminderCheck
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.data.local.DamagedNoteException
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.R
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.asStateFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MainBoardUiState(
    val notes: List<NoteWithLines> = emptyList(),
    val trashedNotes: List<NoteWithLines> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val counts: NoteCounts = NoteCounts(),
    val isLoaded: Boolean = false,
    val isTrashLoaded: Boolean = false
)

class MainBoardViewModel(
    private val repository: NoteRepository
) : ViewModel() {

    private val changes = BoardChanges()
    private val writing = Mutex()
    private val localDragOrder = MutableStateFlow<List<Long>?>(null)

    private val _newNoteId = MutableStateFlow<Long?>(null)
    val newNoteId: StateFlow<Long?> = _newNoteId.asStateFlow()
    private var isMakingNote = false

    val searchText = MutableStateFlow("")

    private val _justEdited = MutableStateFlow<JustEdited?>(null)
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

    fun noteIsOpen() {
        lastLeft = null
    }

    fun takeReturn(): Long? = returnsTo.also { returnsTo = null }

    private fun nameOf(ids: Collection<Long>): String {
        val note = ids.singleOrNull()?.let { id -> uiState.value.notes.firstOrNull { it.note.id == id }?.note }
        val hidden = note != null && note.isLocked && FontStyleStore.hideLockedTitles.value
        return when {
            ids.size > 1 -> text(R.string.change_failed_many, ids.size)
            note == null || hidden || note.title.isBlank() -> text(R.string.change_failed)
            else -> text(R.string.change_failed_named, note.title.trim())
        }
    }

    private fun text(id: Int, vararg args: Any): String = repository.text(id, *args)

    private fun change(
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

    private fun notesOf(ids: Collection<Long>): List<NoteEntity> =
        uiState.value.notes.mapNotNull { item -> item.note.takeIf { it.id in ids } }

    private fun <T> changeNotes(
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

    private val deleted = UndoPile { text(R.string.undo) }
    private val forgetDeleted = {
        val hidNote = _reading.value?.note?.isLocked == true
        if (hidNote || FontStyleStore.appLockEnabled.value) stopReading()
        deleted.forget()
        hidNote
    }

    init {
        AppLockSession.addNoteHolder(forgetDeleted)
        viewModelScope.launch {
            repository.purgeExpiredTrash(FontStyleStore.trashRetentionDays.value.toLong())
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

    private fun List<NoteWithLines>.inOrder(ids: List<Long>): List<NoteWithLines> {
        val place = ids.withIndex().associate { it.value to it.index }
        return sortedBy { place[it.note.id] ?: -1 }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MainBoardUiState> = AppLockSession.isUnlocked.flatMapLatest { unlocked ->
        if (unlocked) boardContent else emptyFlow()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainBoardUiState()
    )

    val searchHits: StateFlow<SearchHits> = searchHits(searchText, uiState.map { it.notes }, FontStyleStore.hideLockedTitles).stateIn(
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

    fun createFolder(name: String, parentId: Long? = null, onFailed: () -> Unit = {}, onCreated: (Long) -> Unit = {}) =
        if (isMakingFolder) Unit else {
            isMakingFolder = true
            saveFolder(onFailed) {
                try {
                    onCreated(repository.createFolder(name, parentId))
                } finally {
                    isMakingFolder = false
                }
            }
        }

    private var isMakingFolder = false

    fun renameFolder(folderId: Long, newName: String, onFailed: () -> Unit = {}, onRenamed: () -> Unit = {}) = saveFolder(onFailed) {
        repository.renameFolder(folderId, newName)
        onRenamed()
    }

    private fun saveFolder(onFailed: () -> Unit, work: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                writing.withLock { work() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PaperSonarController.show(text(R.string.folder_failed), tone = SonarTone.DESTRUCTIVE, key = SAVE_FAILED)
                onFailed()
            }
        }
    }

    fun arrangeFolders(folderIds: List<Long>) {
        val places = folderIds.withIndex().associate { (index, id) -> id to FolderPatch(place = index) }
        change(BoardChange(folders = places), { text(R.string.folder_order_failed) }) { repository.setFolderOrder(folderIds) }
    }

    fun deleteFolder(folderId: Long, notesGo: NotesGo): () -> Unit {
        val folders = uiState.value.folders
        val ids = folders.filter { it.id == folderId || it.parentId == folderId }.map { it.id }
        val target = if (notesGo == NotesGo.ToParent) folders.firstOrNull { it.id == folderId }?.parentId else null
        val patch = NotePatch(hidden = notesGo == NotesGo.ToTrash, folder = FolderChoice(target))
        val inside = uiState.value.notes.filter { it.note.folderId in ids }.map { it.note.id }
        var deleted: NoteRepository.DeletedFolder? = null
        val made = change(
            BoardChange(inside.associateWith { patch }, ids.associateWith { FolderPatch(hidden = true) }),
            { text(R.string.folder_delete_failed) }
        ) { deleted = repository.deleteFolder(folderId, notesGo) }
        return {
            changes.remove(made)
            change(BoardChange(), { text(R.string.folder_failed) }) { deleted?.let { repository.restoreFolder(it) } }
        }
    }

    fun bulkSetNoteFolder(noteIds: Set<Long>, folderId: Long?): () -> Unit = changeNotes(
        noteIds, folderId, { it.folderId }, { NotePatch(folder = FolderChoice(it)) }, repository::bulkSetNoteFolder
    )

    private val _placing = MutableStateFlow<List<Long>?>(null)
    val placing: StateFlow<List<Long>?> = _placing.asStateFlow()

    fun placeNoteInDrag(fromId: Long, toId: Long, shown: List<Long>) {
        val notes = uiState.value.notes.associate { it.note.id to it.note.section }
        val order = (_placing.value ?: shown).toMutableList()
        val fromIndex = order.indexOf(fromId)
        val toIndex = order.indexOf(toId)
        if (fromIndex == toIndex || fromIndex == -1 || toIndex == -1 || notes[fromId] != notes[toId]) return
        order.add(toIndex, order.removeAt(fromIndex))
        _justEdited.value = null
        _placing.value = order
    }

    fun commitPlace(noteId: Long) {
        val order = _placing.value ?: return
        val pinned = uiState.value.notes.filter { it.note.isPinned }.mapTo(HashSet()) { it.note.id }
        val sections = uiState.value.notes.associate { it.note.id to it.note.section }
        val group = order.filter { sections[it] == sections[noteId] }
        viewModelScope.launch {
            try {
                writing.withLock {
                    if (noteId in pinned) {
                        val moving = group.toSet()
                        val next = group.iterator()
                        repository.updateBoardOrder(uiState.value.notes.map { if (it.note.id in moving) next.next() else it.note.id }, group)
                    } else {
                        repository.placeAmongEdited(noteId, group)
                    }
                }
                val placed = group.toSet()
                withTimeoutOrNull(2_000L) {
                    uiState.first { state ->
                        state.notes.filter { it.note.id in placed }.inOrderOf(BoardSortMode.NEWEST, true).map { it.note.id } == group
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PaperSonarController.show(text(R.string.order_failed), tone = SonarTone.DESTRUCTIVE, key = SAVE_FAILED)
            } finally {
                _placing.update { if (it === order) null else it }
            }
        }
    }

    fun moveNoteInDrag(fromId: Long, toId: Long) {
        if (fromId == toId) return
        val sections = uiState.value.notes.associate { it.note.id to it.note.section }
        if (sections[fromId] != sections[toId]) return
        val order = (localDragOrder.value ?: uiState.value.notes.map { it.note.id }).toMutableList()
        val fromIndex = order.indexOf(fromId)
        val toIndex = order.indexOf(toId)
        if (fromIndex == -1 || toIndex == -1) return
        order.add(toIndex, order.removeAt(fromIndex))
        localDragOrder.value = order
    }

    fun commitDragOrder(among: List<Long>? = null) {
        val order = localDragOrder.value ?: return
        viewModelScope.launch {
            try {
                val shown = among?.toSet() ?: order.toSet()
                val moved = order.filter { it in shown }
                writing.withLock { repository.updateBoardOrder(order, moved) }
                changes.awaitStored { stored -> stored.notes.map { it.note.id }.filter { it in shown } == moved }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PaperSonarController.show(text(R.string.order_failed), tone = SonarTone.DESTRUCTIVE, key = SAVE_FAILED)
            } finally {
                localDragOrder.update { if (it === order) null else it }
            }
        }
    }

    fun cancelDragOrder() {
        _placing.value = null
        localDragOrder.value = null
    }

    fun bulkSetPinned(noteIds: Set<Long>, isPinned: Boolean): () -> Unit =
        changeNotes(noteIds, isPinned, { it.isPinned }, { NotePatch(pinned = it) }, repository::bulkSetPinned)

    fun bulkUpdateColor(noteIds: Set<Long>, colorHex: String): () -> Unit =
        changeNotes(noteIds, colorHex, { it.colorHex }, { NotePatch(color = it) }, repository::bulkUpdateColor)

    fun bulkMoveToTrash(noteIds: Set<Long>): () -> Unit {
        val made = change(BoardChange(noteIds.associateWith { NotePatch(hidden = true) })) {
            repository.bulkMoveToTrash(noteIds.toList())
        }
        return { bringBack(made, noteIds) }
    }

    internal fun trashFromEditor(left: NoteLeft.Trashed) {
        val isLocked = notesOf(listOf(left.noteId)).any { it.isLocked }
        val made = change(BoardChange(mapOf(left.noteId to NotePatch(hidden = true))), { text(R.string.delete_failed) }) {
            check(left.written.await())
        }
        deleted.add(movedToTrash(left.title, isLocked)) { bringBack(made, listOf(left.noteId)) }
    }

    private fun sayKept() = PaperSonarController.show(text(R.string.note_damaged_kept), tone = SonarTone.WARNING, key = SAVE_FAILED)

    fun canChange(noteIds: Set<Long>): Boolean {
        if (uiState.value.notes.none { it.isDamaged && it.note.id in noteIds }) return true
        sayKept()
        return false
    }

    fun trash(noteIds: Set<Long>) {
        if (!canChange(noteIds)) return
        val note = notesOf(noteIds).singleOrNull()
        val message = if (note == null) {
            repository.quantityText(R.plurals.moved_to_trash_count, noteIds.size)
        } else {
            movedToTrash(note.title, note.isLocked)
        }
        deleted.add(message, bulkMoveToTrash(noteIds))
    }

    fun trashFolder(folderId: Long, notesGo: NotesGo) {
        val name = uiState.value.folders.firstOrNull { it.id == folderId }?.name.orEmpty()
        deleted.add(text(R.string.folder_deleted, shortName(name)), deleteFolder(folderId, notesGo))
    }

    private fun movedToTrash(title: String, isLocked: Boolean): String = when {
        isLocked && FontStyleStore.hideLockedTitles.value -> text(R.string.private_moved_to_trash)
        title.isBlank() -> text(R.string.untitled_moved_to_trash)
        else -> text(R.string.moved_to_trash, shortName(title))
    }

    private fun shortName(name: String): String {
        val clean = name.trim()
        if (clean.length <= NAME_LENGTH) return clean
        val end = NAME_LENGTH - 1
        return clean.take(if (clean[end - 1].isHighSurrogate()) end - 1 else end).trimEnd() + "\u2026"
    }

    private val _broughtBack = MutableStateFlow(emptySet<Long>())
    val broughtBack: StateFlow<Set<Long>> = _broughtBack.asStateFlow()

    fun areBack() {
        _broughtBack.value = emptySet()
    }

    private fun bringBack(trashing: BoardChange, noteIds: Collection<Long>) {
        val failure = nameOf(noteIds)
        change(BoardChange(), { failure }) {
            noteIds.forEach { repository.restoreFromTrash(it) }
            _broughtBack.value = noteIds.toSet()
            changes.remove(trashing)
        }
    }

    private fun leaveTrash(noteIds: Collection<Long>, work: suspend () -> Unit) {
        change(BoardChange(noteIds.associateWith { NotePatch(hiddenInTrash = true) }), work = work)
    }

    fun restoreFromTrash(noteIds: Set<Long>, onOpen: (Long) -> Unit) {
        val gone = LinkedHashMap<String, List<Long>>()
        leaveTrash(noteIds) {
            noteIds.forEach { id -> repository.restoreFromTrash(id)?.let { gone[it] = gone[it].orEmpty() + id } }
            sayRestored(noteIds, gone, onOpen)
        }
    }

    private fun sayRestored(noteIds: Set<Long>, gone: Map<String, List<Long>>, onOpen: (Long) -> Unit) {
        val only = noteIds.singleOrNull()
        val folder = gone.keys.singleOrNull()?.let(::shortName)
        val restored = if (only != null) text(R.string.note_restored) else repository.quantityText(R.plurals.notes_restored, noteIds.size)
        PaperSonarController.show(
            message = when {
                gone.isEmpty() -> restored
                folder == null -> text(R.string.their_folders_are_gone, restored)
                only != null -> text(R.string.restored_without_folder, folder)
                else -> text(R.string.their_folder_is_gone, restored, folder)
            },
            tone = SonarTone.SUCCESS,
            morphIcon = PaperIcons.MorphRestoreArrow,
            actionLabel = when {
                gone.size > 1 -> text(R.string.make_them_again)
                gone.isNotEmpty() -> text(R.string.make_it_again)
                only != null -> text(R.string.open)
                else -> null
            },
            onAction = when {
                gone.isNotEmpty() -> ({ makeAgain(gone) })
                only != null -> ({
                    NoteTransitionKeys.opensFromRow(only, PaperFolds.message)
                    onOpen(only)
                })
                else -> null
            }
        )
    }

    private fun makeAgain(gone: Map<String, List<Long>>) {
        change(BoardChange(), { text(R.string.folder_failed) }) {
            gone.forEach { (name, noteIds) -> repository.putBackInto(name, noteIds) }
            val folder = gone.keys.singleOrNull()
            PaperSonarController.show(
                message = if (folder != null) text(R.string.folder_is_back, shortName(folder)) else text(R.string.folders_are_back),
                tone = SonarTone.SUCCESS,
                morphIcon = PaperIcons.MorphFolder
            )
        }
    }

    fun deleteForever(noteIds: Set<Long>) = leaveTrash(noteIds) {
        repository.deleteForever(noteIds.toList())
        val message = if (noteIds.size == 1) text(R.string.deleted_forever) else repository.quantityText(R.plurals.notes_deleted_forever, noteIds.size)
        PaperSonarController.show(message, tone = SonarTone.DESTRUCTIVE, morphIcon = PaperIcons.MorphTrashOpen)
    }

    fun emptyTrash() = leaveTrash(uiState.value.trashedNotes.map { it.note.id }) {
        repository.emptyTrash()
        PaperSonarController.show(text(R.string.trash_emptied), tone = SonarTone.DESTRUCTIVE, morphIcon = PaperIcons.MorphTrashOpen)
    }

    private val _reading = MutableStateFlow<NoteWithLines?>(null)
    val reading: StateFlow<NoteWithLines?> = _reading.asStateFlow()

    fun readTrashed(noteId: Long) {
        viewModelScope.launch {
            val note = runCatching { repository.getNoteWithLines(noteId) }.getOrElse {
                if (it is CancellationException) throw it
                null
            }
            if (note != null && note.note.isLocked && !LockedNoteVault.isUnsealed()) return@launch
            if (note == null || note.isSealed) {
                PaperSonarController.show(text(R.string.trashed_unreadable), tone = SonarTone.DESTRUCTIVE)
            } else {
                _reading.value = note
            }
        }
    }

    fun stopReading() {
        _reading.value = null
    }

    fun lastReminderCheck(): ReminderCheck? = repository.reminders.lastCheck()

    fun finishReminder(note: NoteEntity) {
        change(BoardChange(), { nameOf(listOf(note.id)) }) { repository.finishReminder(note.id, note.reminderAt) }
    }

    fun snoozeReminder(note: NoteEntity) {
        val until = System.currentTimeMillis() + SNOOZE_MS
        change(BoardChange(), { nameOf(listOf(note.id)) }) { repository.snoozeReminder(note.id, until, note.reminderAt) }
    }

    fun cancelSnooze(note: NoteEntity) {
        change(BoardChange(), { nameOf(listOf(note.id)) }) { repository.cancelSnooze(note.id) }
    }

    internal val backup = BackupTransfer(repository, viewModelScope)

    val folderToOpen = MutableStateFlow<Long?>(null)
    internal val fileProblems = MutableStateFlow(emptyList<FileProblem>())

    internal suspend fun importFiles(
        files: FileImport,
        uris: List<Uri>,
        folderId: Long?,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): ImportReport = files.run(uris, folderId, onProgress).also { showWhenReady(it.noteIds.firstOrNull()) }

    internal fun fileImport(context: Context) = FileImport.from(context.applicationContext, repository)

    fun exportMarkdown(context: Context, uri: Uri, withLocked: Boolean, withPictures: Boolean = false, format: SketchFormat = SketchFormat.Png) {
        val app = context.applicationContext
        BackupWork.start(app, uri) {
            val progress = ProgressMessage("export-markdown")
            val isNewFile = withContext(Dispatchers.IO) { isEmptyDocument(app, uri) }
            try {
                val result = withContext(Dispatchers.IO) {
                    val out = app.contentResolver.openOutputStream(uri, "wt") ?: error("no stream")
                    writeMarkdownZip(repository, out, withLocked, withPictures, format) { done, total ->
                        progress.show(text(R.string.exporting_notes, done, total))
                    }
                }
                val exported = app.resources.getQuantityString(R.plurals.exported_notes, result.written, result.written)
                val left = listOfNotNull(
                    result.lockedLeftOut.takeIf { it > 0 }
                        ?.let { app.resources.getQuantityString(R.plurals.export_skipped_locked, it, it) },
                    result.unreadable.takeIf { it > 0 }
                        ?.let { app.resources.getQuantityString(R.plurals.export_skipped_unreadable, it, it) },
                    result.missing.takeIf { it > 0 }
                        ?.let { app.resources.getQuantityString(R.plurals.export_skipped_pictures, it, it) }
                )
                progress.finish(
                    (listOf(exported) + left).joinToString(". "),
                    if (left.isEmpty()) SonarTone.SUCCESS else SonarTone.WARNING
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isNewFile) withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) } }
                progress.finish(text(if (isNewFile) R.string.export_failed else R.string.export_damaged), SonarTone.WARNING)
            }
        }
    }

    fun shortenTrash(context: Context, days: Int) {
        FontStyleStore.setTrashRetentionDays(context, days)
        viewModelScope.launch { runCatching { repository.purgeExpiredTrash(days.toLong()) } }
    }

    override fun onCleared() {
        AppLockSession.removeNoteHolder(forgetDeleted)
        backup.close()
    }

    companion object {
        private const val NAME_LENGTH = 32
        private const val SNOOZE_MS = 60 * 60_000L
    }

    class Factory(private val repository: NoteRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainBoardViewModel(repository) as T
        }
    }
}
