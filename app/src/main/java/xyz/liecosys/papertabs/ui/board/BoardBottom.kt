// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.PaperBottomBar
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenu
import xyz.liecosys.papertabs.ui.components.PaperMenuPages
import xyz.liecosys.papertabs.ui.components.aboveSharedPages
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.components.sharedSource
import xyz.liecosys.papertabs.ui.security.AppLockSession

@Composable
internal fun BoardPage.BoardBottom(shown: BoardShown, modifier: Modifier) = with(shown) {
    val keyboard = LocalSoftwareKeyboardController.current
    PaperBottomBar(modifier.aboveSharedPages(slides = true)) {
        LaunchedEffect(isSearchActive) {
            if (startsSearch) searchFocus.requestFocus()
            startsSearch = false
        }
        val button = BarButton(
            isInBar = isSearchActive || isSelectionMode,
            isClosing = isSearchActive,
            onClick = { if (isSearchActive) closeSearch() else newNote() },
            modifier = Modifier.sharedSource(NoteTransitionKeys.ADD_BUTTON)
        )
        val hasBar = uiState.notes.isNotEmpty() || isSearchActive
        BoardBar(isSelectionMode, ::openSearch.takeUnless { isSearchActive }, button, hasBar) { isSelecting ->
            if (isSelecting) {
                PickedBar()
            } else {
                SearchPill(
                    hint = placeName?.let { stringResource(R.string.search_in, it) } ?: stringResource(R.string.search_notes),
                    isOpen = isSearchActive,
                    query = searchQuery,
                    focus = searchFocus,
                    onFocus = {
                        searchFocus.requestFocus()
                        keyboard?.show()
                    },
                    onQuery = { viewModel.searchText.value = it.replace('\n', ' ') },
                    onDone = { keyboard?.hide() },
                    onClose = null
                )
            }
        }
    }
}

@Composable
private fun BoardPage.PickedBar() {
    val last = remember { arrayOf(false, true) }
    if (isSelectionMode) {
        last[0] = selectedIds.isNotEmpty()
        last[1] = pinsSelected || selectedIds.isEmpty()
    }
    SelectionBar(
        hasSelection = last[0],
        showsColors = showsColors,
        pins = last[1],
        onColors = { showsColors = !showsColors },
        onColor = { recolorSelected(it.storedKey) },
        onMove = { showMoveToFolderDialog = true },
        onPin = { pinSelected() },
        onShare = { showsShare = true },
        onTrash = { trashSelected() }
    )
}

@Composable
internal fun BoxScope.BoardMenu(page: BoardPage, shown: BoardShown) = with(page) {
    val sortMode = shown.sortMode
    val isListView = shown.isListView
    val hasAppLock by AppSettings.appLockEnabled.collectAsStateWithLifecycle()
    val lockAgain by AppSettings.lockAgain.collectAsStateWithLifecycle()
    val waitsToLock = hasAppLock && lockAgain.graceMs > 0L
    PaperMenu(
        isOpen = isMenuOpen,
        title = stringResource(R.string.more_options),
        onClose = { isMenuOpen = false },
        modifier = Modifier
            .align(Alignment.TopEnd)
            .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.End))
            .padding(top = 50.dp, end = 4.dp),
        onBack = { showsSorting = false }.takeIf { showsSorting },
        hasPages = true
    ) {
        PaperMenuPages(
            showsSorting,
            stringResource(R.string.sort_and_filter),
            PaperIcons.MorphSort,
            { showsSorting = false }
        ) { isSorting ->
            if (isSorting) {
                SortAndFilter(
                    sort = sortMode,
                    onSort = { AppSettings.setBoardSort(context, it.name) },
                    type = filterType,
                    onType = { filterType = it },
                    colorKey = filterColorHex,
                    onColor = { filterColorHex = it }
                )
            } else {
                BoardMenuRows(
                    hasNotes = shown.uiState.notes.isNotEmpty(),
                    isListView = isListView,
                    onSortAndFilter = { showsSorting = true },
                    onSwitchView = {
                        AppSettings.isListView.set(context, !isListView)
                        isMenuOpen = false
                    },
                    onSelect = { startSelecting() },
                    onSettings = {
                        isMenuOpen = false
                        exits.onOpenSettings()
                    },
                    onLockNow = {
                        isMenuOpen = false
                        AppLockSession.hide()
                    }.takeIf { waitsToLock }
                )
            }
        }
    }
}
