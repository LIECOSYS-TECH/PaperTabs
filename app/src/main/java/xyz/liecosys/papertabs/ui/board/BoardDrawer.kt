// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.OwnerCheck

@Composable
internal fun BoardPage.Drawer(shown: BoardShown, isWideScreen: Boolean, files: BoardFiles) {
    val uiState = shown.uiState
    fun closeDrawer() {
        if (!isWideScreen) scope.launch { drawerState.close() }
    }
    FolderDrawer(
        folders = uiState.folders,
        noteCount = uiState.notes.size,
        counts = uiState.counts,
        activeFilter = nextFolder ?: activeFolderFilter,
        onSelectFilter = { filter ->
            if (isWideScreen) activeFolderFilter = filter else nextFolder = filter
        },
        trashCount = uiState.trashedNotes.size,
        onCreateFolder = { name, parentId, onFailed, onSaved -> viewModel.createFolder(name, parentId, onFailed) { onSaved() } },
        onRenameFolder = viewModel::renameFolder,
        onArrangeFolders = viewModel::arrangeFolders,
        onDeleteFolder = { id, notesGo ->
            val delete = {
                if ((activeFolderFilter as? FolderFilter.Folder)?.folderId == id) {
                    activeFolderFilter = FolderFilter.All
                }
                viewModel.trashFolder(id, notesGo)
            }
            if (notesGo != NotesGo.ToTrash || !folderHoldsLockedNote(id, uiState.folders, uiState.notes)) {
                delete()
            } else {
                val activity = context as? FragmentActivity
                OwnerCheck.authenticate(
                    activity = activity,
                    title = resources.getString(R.string.trash_locked),
                    subtitle = resources.getString(R.string.verify_trash_locked),
                    onSuccess = delete
                )
            }
        },
        onOpenReminders = {
            closeDrawer()
            showRemindersDialog = true
        },
        onOpenTrash = exits.onOpenTrash,
        onBackUp = {
            closeDrawer()
            exits.onBackUp()
        },
        onImportTextOrMarkdown = {
            closeDrawer()
            leaveAppOnce {
                AppLockSession.beginBriefExit()
                files.texts.launch(NOTE_FILES)
            }
        },
        onOpenDrawing = {
            closeDrawer()
            leaveAppOnce {
                AppLockSession.beginBriefExit()
                files.drawing.launch(arrayOf("*/*"))
            }
        },
        onExportMarkdownZip = {
            closeDrawer()
            showExportMdWarning = true
        }
    )
}

internal fun folderHoldsLockedNote(folderId: Long, folders: List<FolderEntity>, notes: List<NoteWithLines>): Boolean {
    val inside = mutableSetOf(folderId)
    while (folders.any { it.parentId in inside && inside.add(it.id) }) Unit
    return notes.any { it.note.isLocked && it.note.folderId in inside }
}
