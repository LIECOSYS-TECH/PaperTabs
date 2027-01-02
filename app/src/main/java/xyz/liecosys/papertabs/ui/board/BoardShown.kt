// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.rememberNow

internal class BoardShown(
    val uiState: MainBoardUiState,
    val isListView: Boolean,
    val sortMode: BoardSortMode,
    val searchQuery: String,
    val query: String,
    val hits: SearchHits,
    val pages: BoardPages,
    val sections: List<BoardSection>,
    val displayedNotes: List<NoteWithLines>,
    val broughtBack: Set<Long>,
    val openFolderName: String?,
    val placeName: String?,
    val canArrange: Boolean,
    val hasActiveFilter: Boolean,
    val burns: BoardBurns,
    val sectionsWithAsh: List<BoardSection>
) {
    val noteIds = displayedNotes.map { it.note.id }
}

@Composable
internal fun BoardPage.rememberShown(): BoardShown {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isListView by AppSettings.isListView.collectAsStateWithLifecycle()
    val sortKey by AppSettings.boardSort.collectAsStateWithLifecycle()
    val sortMode = BoardSortMode.of(sortKey)
    val justEdited by viewModel.justEdited.collectAsStateWithLifecycle()
    val placing by viewModel.placing.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchText.collectAsStateWithLifecycle()
    val hideLockedTitles by AppSettings.hideLockedTitles.collectAsStateWithLifecycle()
    val now = if (filterType == BoardFilterType.OVERDUE) rememberNow() else 0L
    val hits by viewModel.searchHits.collectAsStateWithLifecycle()
    val query = if (isSearchActive && searchQuery.isNotBlank()) hits.query else ""
    val chosenView = BoardView(activeFolderFilter, sortMode, filterType, filterColorHex)
    val pages = rememberBoardPages(chosenView, gridState)
    val view = pages.shown
    val sections = remember(now, uiState.notes, uiState.folders, view, query, hits, hideLockedTitles, justEdited, placing) {
        val order = placing?.takeIf { view.sort == BoardSortMode.NEWEST }?.withIndex()?.associate { it.value to it.index }
        val found = notesIn(view, uiState, hits.takeIf { query.isNotEmpty() }, now)
        sectionsOf(
            notes = if (order == null) found.inOrderOf(
                view.sort,
                hideLockedTitles,
                justEdited
            ) else found.sortedBy { order[it.note.id] ?: -1 },
            folders = uiState.folders,
            openFolderId = (view.folder as? FolderFilter.Folder)?.folderId
        )
    }
    val displayedNotes = remember(sections) { sections.flatMap { it.notes } }
    val burns = rememberBoardBurns()
    val sectionsWithAsh = remember(sections, burns.version) {
        val inView = gridState.layoutInfo.visibleItemsInfo.mapTo(HashSet()) { it.key }
        burns.follow(sections, isBurned = viewModel::burned, isInView = { it in inView })
    }
    val broughtBack by viewModel.broughtBack.collectAsStateWithLifecycle()
    val openFolderName = (activeFolderFilter as? FolderFilter.Folder)?.let { open ->
        uiState.folders.firstOrNull { it.id == open.folderId }?.name
    }
    val placeName = if (activeFolderFilter is FolderFilter.Unfiled) stringResource(R.string.without_folder) else openFolderName
    return BoardShown(
        uiState = uiState,
        isListView = isListView,
        sortMode = sortMode,
        searchQuery = searchQuery,
        query = query,
        hits = hits,
        pages = pages,
        sections = sections,
        displayedNotes = displayedNotes,
        broughtBack = broughtBack,
        openFolderName = openFolderName,
        placeName = placeName,
        canArrange = (!isSearchActive || searchQuery.isBlank()) && sortMode.canArrange && filterType == BoardFilterType.ALL &&
            filterColorHex == null,
        hasActiveFilter = sortMode != BoardSortMode.NEWEST || filterType != BoardFilterType.ALL || filterColorHex != null,
        burns = burns,
        sectionsWithAsh = sectionsWithAsh
    )
}

private fun notesIn(view: BoardView, uiState: MainBoardUiState, hits: SearchHits?, now: Long): List<NoteWithLines> {
    val folderIds = (view.folder as? FolderFilter.Folder)?.let { open ->
        uiState.folders.filter { it.parentId == open.folderId }.map { it.id }.toSet() + open.folderId
    }
    return uiState.notes.filter { item ->
        val note = item.note
        val isInFolder = when (view.folder) {
            is FolderFilter.All -> true
            is FolderFilter.Unfiled -> note.folderId == null
            is FolderFilter.Folder -> note.folderId in folderIds.orEmpty()
        }
        val isOfType = when (view.type) {
            BoardFilterType.ALL -> true
            BoardFilterType.CHECKLISTS -> item.lines.any { it.isChecklist || it.lineType == NoteLineEntity.TYPE_CHECKBOX }
            BoardFilterType.REMINDERS -> note.reminderAt != null
            BoardFilterType.OVERDUE -> note.isOverdue(now)
            BoardFilterType.PICTURES -> !note.isLocked && item.lines.any { line -> line.picture?.let(Picture::read)?.isVoice == false }
            BoardFilterType.VOICES -> !note.isLocked && item.lines.any { line -> line.picture?.let(Picture::read)?.isVoice == true }
        }
        isInFolder && isOfType && (view.colorKey == null || note.colorHex.equals(view.colorKey, ignoreCase = true)) &&
            (hits == null || note.id in hits.noteIds)
    }
}
