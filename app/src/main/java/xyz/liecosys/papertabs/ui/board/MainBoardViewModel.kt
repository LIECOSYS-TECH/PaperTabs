// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.ui.components.ProgressMessage
import android.provider.DocumentsContract
import android.net.Uri
import android.content.Context
import xyz.liecosys.papertabs.data.repository.ReminderCheck
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.R
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Deferred
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.security.BackupCryptoManager
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.editor.parseMarkedLine
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class MainBoardUiState(
    val notes: List<NoteWithLines> = emptyList(),
    val trashedNotes: List<NoteWithLines> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val isLoaded: Boolean = false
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
            } catch (_: Exception) {
                PaperSonarController.show(
                    message = failure,
                    tone = SonarTone.DESTRUCTIVE,
                    actionLabel = text(R.string.retry),
                    onAction = { change(BoardChange(made.notes, made.folders), { failure }, work) },
                    key = "board-save-failed"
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

    init {
        viewModelScope.launch {
            repository.purgeExpiredTrash(FontStyleStore.trashRetentionDays.value.toLong())
            repository.cleanupExpiredDestructNotes()
        }
    }

    private val boardContent: Flow<MainBoardUiState> = combine(
        repository.observeAllNotes(),
        repository.observeTrashedNotes(),
        repository.observeAllFolders(),
        localDragOrder,
        changes.pending
    ) { dbNotes, trashed, folders, dragOrder, pending ->
        changes.stored.value = StoredBoard(dbNotes, trashed, folders)
        val base = if (dragOrder == null) dbNotes else dbNotes.inOrder(dragOrder)
        MainBoardUiState(
            notes = changes.shownNotes(base, pending),
            trashedNotes = changes.shownTrash(trashed, pending),
            folders = changes.shownFolders(folders, pending),
            isLoaded = true
        )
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

    fun createNewNote(folderId: Long? = null, onCreated: (Long) -> Unit) {
        if (isMakingNote) return
        isMakingNote = true
        viewModelScope.launch {
            try {
                val newId = repository.createNewNote(folderId)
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

    fun showWhenReady(noteId: Long?) {
        _newNoteId.value = noteId
    }

    fun createFolder(name: String, parentId: Long? = null, onCreated: (Long) -> Unit = {}) {
        change(BoardChange(), { text(R.string.folder_failed, name) }) { onCreated(repository.createFolder(name, parentId)) }
    }

    fun renameFolder(folderId: Long, newName: String) {
        change(
            BoardChange(folders = mapOf(folderId to FolderPatch(name = newName.trim()))),
            { text(R.string.folder_failed, newName) }
        ) { repository.renameFolder(folderId, newName) }
    }

    fun deleteFolder(folderId: Long, notesGo: NotesGo): () -> Unit {
        val folders = uiState.value.folders
        val ids = folders.filter { it.id == folderId || it.parentId == folderId }.map { it.id }
        val target = if (notesGo == NotesGo.ToParent) folders.firstOrNull { it.id == folderId }?.parentId else null
        val patch = NotePatch(hidden = notesGo == NotesGo.ToTrash, folder = FolderChoice(target))
        val inside = uiState.value.notes.filter { it.note.folderId in ids }.map { it.note.id }
        val failure = text(R.string.folder_failed, folders.firstOrNull { it.id == folderId }?.name.orEmpty())
        var deleted: NoteRepository.DeletedFolder? = null
        val made = change(
            BoardChange(inside.associateWith { patch }, ids.associateWith { FolderPatch(hidden = true) }),
            { failure }
        ) { deleted = repository.deleteFolder(folderId, notesGo) }
        return {
            changes.remove(made)
            change(BoardChange(), { failure }) { deleted?.let { repository.restoreFolder(it) } }
        }
    }

    fun bulkSetNoteFolder(noteIds: Set<Long>, folderId: Long?): () -> Unit = changeNotes(
        noteIds, folderId, { it.folderId }, { NotePatch(folder = FolderChoice(it)) }, repository::bulkSetNoteFolder
    )

    fun moveNoteInDrag(fromId: Long, toId: Long) {
        if (fromId == toId) return
        val order = (localDragOrder.value ?: uiState.value.notes.map { it.note.id }).toMutableList()
        val fromIndex = order.indexOf(fromId)
        val toIndex = order.indexOf(toId)
        if (fromIndex == -1 || toIndex == -1) return
        order.add(toIndex, order.removeAt(fromIndex))
        localDragOrder.value = order
    }

    fun commitDragOrder() {
        val order = localDragOrder.value ?: return
        viewModelScope.launch {
            try {
                writing.withLock { repository.updateBoardOrder(order) }
                val moved = order.toSet()
                changes.awaitStored { stored -> stored.notes.map { it.note.id }.filter { it in moved } == order }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PaperSonarController.show(text(R.string.order_failed), tone = SonarTone.DESTRUCTIVE, key = "board-save-failed")
            } finally {
                localDragOrder.update { if (it === order) null else it }
            }
        }
    }

    fun cancelDragOrder() {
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

    fun trashFromEditor(noteId: Long, written: Deferred<Boolean>): () -> Unit {
        val made = change(BoardChange(mapOf(noteId to NotePatch(hidden = true))), { text(R.string.delete_failed) }) {
            check(written.await())
        }
        return { bringBack(made, listOf(noteId)) }
    }

    private fun bringBack(trashing: BoardChange, noteIds: Collection<Long>) {
        val failure = nameOf(noteIds)
        change(BoardChange(), { failure }) {
            noteIds.forEach { repository.restoreFromTrash(it) }
            changes.remove(trashing)
        }
    }

    fun restoreFromTrash(noteId: Long) {
        change(BoardChange(mapOf(noteId to NotePatch(hiddenInTrash = true)))) { repository.restoreFromTrash(noteId) }
    }

    fun permanentlyDelete(noteId: Long) {
        change(BoardChange(mapOf(noteId to NotePatch(hiddenInTrash = true)))) { repository.permanentlyDelete(noteId) }
    }

    fun emptyTrash() {
        val ids = uiState.value.trashedNotes.map { it.note.id }
        change(BoardChange(ids.associateWith { NotePatch(hiddenInTrash = true) })) { repository.emptyTrash() }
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

    internal suspend fun importFiles(
        files: FileImport,
        uris: List<Uri>,
        folderId: Long?,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): ImportReport = files.run(uris, folderId, onProgress).also { showWhenReady(it.noteIds.firstOrNull()) }

    internal fun fileImport(context: Context) = FileImport.from(context.applicationContext, repository)

    fun exportMarkdown(context: Context, uri: Uri, withLocked: Boolean) {
        val app = context.applicationContext
        BackupWork.start(app, uri) {
            val progress = ProgressMessage("export-markdown")
            try {
                val result = withContext(Dispatchers.IO) {
                    val out = app.contentResolver.openOutputStream(uri, "wt") ?: error("no stream")
                    writeMarkdownZip(repository, out, withLocked) { done, total ->
                        progress.show(text(R.string.exporting_notes, done, total))
                    }
                }
                val exported = app.resources.getQuantityString(R.plurals.exported_notes, result.written, result.written)
                val left = listOfNotNull(
                    result.lockedLeftOut.takeIf { it > 0 }
                        ?.let { app.resources.getQuantityString(R.plurals.export_skipped_locked, it, it) },
                    result.unreadable.takeIf { it > 0 }
                        ?.let { app.resources.getQuantityString(R.plurals.export_skipped_unreadable, it, it) }
                )
                progress.finish(
                    (listOf(exported) + left).joinToString(". "),
                    if (left.isEmpty()) SonarTone.SUCCESS else SonarTone.WARNING
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) } }
                progress.finish(text(R.string.export_failed), SonarTone.WARNING)
            }
        }
    }

    fun shortenTrash(context: Context, days: Int) {
        FontStyleStore.setTrashRetentionDays(context, days)
        viewModelScope.launch { runCatching { repository.purgeExpiredTrash(days.toLong()) } }
    }

    override fun onCleared() {
        backup.close()
    }

    companion object {
        private const val SNOOZE_MS = 60 * 60_000L
    }

    class Factory(private val repository: NoteRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainBoardViewModel(repository) as T
        }
    }
}
