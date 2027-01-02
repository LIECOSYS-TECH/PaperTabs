// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.ui.components.KeyShortcuts

@Composable
internal fun BoardPage.FollowsTheNotes(shown: BoardShown) = with(shown) {
    val isReturning = viewModel.returnsTo != null
    SideEffect {
        val noteId = (if (isReturning) viewModel.takeReturn() else null) ?: return@SideEffect
        val index = displayedNotes.indexOfFirst { it.note.id == noteId }
        val place = if (index == -1) return@SideEffect else sections.placeOf(index)
        val first = gridState.firstVisibleItemIndex
        if (place < first || (viewModel.cardsInView > 0 && place >= first + viewModel.cardsInView)) gridState.requestScrollToItem(place)
    }

    val newNoteId by viewModel.newNoteId.collectAsStateWithLifecycle()
    LaunchedEffect(newNoteId, displayedNotes) {
        val place = displayedNotes.indexOfFirst { it.note.id == newNoteId }
        if (place == -1) return@LaunchedEffect
        val index = sections.placeOf(place)
        snapshotFlow { gridState.layoutInfo.totalItemsCount }.first { it > index }
        val row = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (row == null || row.offset.y < 0) gridState.animateScrollToItem(index)
        viewModel.showWhenReady(null)
    }

    LaunchedEffect(broughtBack, displayedNotes) {
        if (broughtBack.isEmpty()) return@LaunchedEffect
        val place = displayedNotes.indexOfFirst { it.note.id in broughtBack }
        if (place != -1) {
            val index = sections.placeOf(place)
            snapshotFlow { gridState.layoutInfo.totalItemsCount }.first { it > index }
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) gridState.scrollToItem(index)
        }
        delay(BACK_WITHIN_MS)
        viewModel.areBack()
    }

    LaunchedEffect(displayedNotes, isSelectionMode, uiState.isLoaded) {
        if (!uiState.isLoaded || selectedIds.isEmpty()) return@LaunchedEffect
        val shown = displayedNotes.mapTo(HashSet()) { it.note.id }
        if (!shown.containsAll(selectedIds)) selectedIds = selectedIds.intersect(shown)
    }
}

@Composable
internal fun BoardPage.FollowsTheFolder(shown: BoardShown, drawerWidthPx: Float) {
    val uiState = shown.uiState
    LaunchedEffect(uiState.isLoaded, uiState.folders) {
        val open = activeFolderFilter as? FolderFilter.Folder ?: return@LaunchedEffect
        if (uiState.isLoaded && uiState.folders.none { it.id == open.folderId }) activeFolderFilter = FolderFilter.All
    }

    val folderToOpen by viewModel.folderToOpen.collectAsStateWithLifecycle()
    LaunchedEffect(folderToOpen) {
        activeFolderFilter = FolderFilter.Folder(folderToOpen ?: return@LaunchedEffect)
        viewModel.folderToOpen.value = null
    }

    LaunchedEffect(nextFolder) {
        val next = nextFolder ?: return@LaunchedEffect
        val open = drawerState.currentOffset
        try {
            coroutineScope {
                launch { drawerState.close() }
                snapshotFlow { drawerState.isClosed || drawerState.currentOffset < open - drawerWidthPx * DRAWER_GONE }.first { it }
                activeFolderFilter = next
            }
        } finally {
            if (nextFolder === next) {
                activeFolderFilter = next
                nextFolder = null
            }
        }
    }
}

@Composable
internal fun BoardPage.TakesBackAndKeys(shown: BoardShown) {
    val keyboard = LocalSoftwareKeyboardController.current
    BackHandler(enabled = isSelectionMode || isSearchActive || isFiltered || activeFolderFilter !is FolderFilter.All) {
        when {
            isSelectionMode -> exitSelection()
            isSearchActive -> closeSearch()
            isFiltered -> clearFilter()
            else -> activeFolderFilter = FolderFilter.All
        }
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) snapshotFlow { gridState.isScrollInProgress }.collect { if (it) keyboard?.hide() }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.cardsInView = gridState.layoutInfo.visibleItemsInfo.size
        }
    }
    DisposableEffect(Unit) {
        onDispose { if (drag.isCarried) viewModel.cancelDragOrder() }
    }

    KeyShortcuts.ForPage(
        onNewNote = { newNote() },
        onSearch = {
            if (shown.uiState.notes.isNotEmpty() && !isSelectionMode && !isSearchActive) openSearch()
        }
    )
}

private const val BACK_WITHIN_MS = 500L
private const val DRAWER_GONE = 0.6f
