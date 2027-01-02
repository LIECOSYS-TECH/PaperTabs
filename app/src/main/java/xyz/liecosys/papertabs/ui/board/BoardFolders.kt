// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.repository.DeletedFolder
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.data.repository.bulkSetNoteFolder
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.deleteFolder
import xyz.liecosys.papertabs.data.repository.renameFolder
import xyz.liecosys.papertabs.data.repository.restoreFolder
import xyz.liecosys.papertabs.data.repository.setFolderOrder
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SAVE_FAILED
import xyz.liecosys.papertabs.ui.components.SonarTone

fun MainBoardViewModel.createFolder(name: String, parentId: Long? = null, onFailed: () -> Unit = {}, onCreated: (Long) -> Unit = {}) =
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

fun MainBoardViewModel.renameFolder(folderId: Long, newName: String, onFailed: () -> Unit = {}, onRenamed: () -> Unit = {}) =
    saveFolder(onFailed) {
        repository.renameFolder(folderId, newName)
        onRenamed()
    }

private fun MainBoardViewModel.saveFolder(onFailed: () -> Unit, work: suspend () -> Unit) {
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

fun MainBoardViewModel.arrangeFolders(folderIds: List<Long>) {
    val places = folderIds.withIndex().associate { (index, id) -> id to FolderPatch(place = index) }
    change(BoardChange(folders = places), { text(R.string.folder_order_failed) }) { repository.setFolderOrder(folderIds) }
}

fun MainBoardViewModel.deleteFolder(folderId: Long, notesGo: NotesGo): () -> Unit {
    val folders = uiState.value.folders
    val ids = folders.filter { it.id == folderId || it.parentId == folderId }.map { it.id }
    val target = if (notesGo == NotesGo.ToParent) folders.firstOrNull { it.id == folderId }?.parentId else null
    val patch = NotePatch(hidden = notesGo == NotesGo.ToTrash, folder = FolderChoice(target))
    val inside = uiState.value.notes.filter { it.note.folderId in ids }.map { it.note.id }
    var deleted: DeletedFolder? = null
    val made = change(
        BoardChange(inside.associateWith { patch }, ids.associateWith { FolderPatch(hidden = true) }),
        { text(R.string.folder_delete_failed) }
    ) { deleted = repository.deleteFolder(folderId, notesGo) }
    return {
        changes.remove(made)
        change(BoardChange(), { text(R.string.folder_failed) }) { deleted?.let { repository.restoreFolder(it) } }
    }
}

fun MainBoardViewModel.bulkSetNoteFolder(noteIds: Set<Long>, folderId: Long?): () -> Unit = changeNotes(
    noteIds, folderId, { it.folderId }, { NotePatch(folder = FolderChoice(it)) }, repository::bulkSetNoteFolder
)

fun MainBoardViewModel.trashFolder(folderId: Long, notesGo: NotesGo) {
    val name = uiState.value.folders.firstOrNull { it.id == folderId }?.name.orEmpty()
    deleted.add(text(R.string.folder_deleted, shortName(name)), deleteFolder(folderId, notesGo))
}
