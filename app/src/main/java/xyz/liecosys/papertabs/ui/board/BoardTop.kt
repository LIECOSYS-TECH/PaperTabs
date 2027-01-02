// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.TopPillRoom
import xyz.liecosys.papertabs.ui.components.aboveSharedPages
import xyz.liecosys.papertabs.ui.components.sharedSource
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
internal fun BoardPage.BoardTop(shown: BoardShown, isWideScreen: Boolean) = with(shown) {
    val keyboard = LocalSoftwareKeyboardController.current
    val isWideText = LocalDensity.current.fontScale >= 1.8f
    Column(Modifier.aboveSharedPages()) {
        BoardTopRow(
            title = when {
                isSelectionMode && isWideText -> "${selectedIds.size}"
                isSelectionMode -> stringResource(R.string.selected_count, selectedIds.size)
                activeFolderFilter is FolderFilter.Unfiled -> stringResource(R.string.unfiled)
                else -> openFolderName ?: stringResource(R.string.board_title)
            },
            count = if (query.isNotEmpty() && hits.isStillLoading) {
                stringResource(R.string.still_loading)
            } else if (query.isNotEmpty()) {
                pluralStringResource(R.plurals.matches, displayedNotes.size, displayedNotes.size)
            } else if (displayedNotes.isEmpty()) {
                stringResource(R.string.no_notes)
            } else {
                pluralStringResource(R.plurals.notes_count, displayedNotes.size, displayedNotes.size)
            },
            saysCount = query.isNotEmpty(),
            start = if (isWideScreen && !isSelectionMode) {
                null
            } else {
                {
                    PaperRoundButton(
                        icon = if (isSelectionMode) PaperIcons.MorphCloseX else PaperIcons.MorphMenu,
                        label = stringResource(if (isSelectionMode) R.string.cancel_selection else R.string.folders_and_menu),
                        onClick = { if (isSelectionMode) exitSelection() else scope.launch { drawerState.open() } }
                    )
                }
            },
            end = {
                if (isSelectionMode) {
                    val allSelected = displayedNotes.isNotEmpty() && selectedIds.size == displayedNotes.size
                    SelectAllButton(allSelected) {
                        selectedIds = if (allSelected) emptySet() else displayedNotes.map { it.note.id }.toSet()
                    }
                } else {
                    PaperRoundButton(
                        icon = PaperIcons.MorphMore,
                        label = stringResource(R.string.more_options),
                        modifier = Modifier.sharedSource("settings"),
                        hasDot = hasActiveFilter,
                        onClick = {
                            keyboard?.hide()
                            showsSorting = false
                            isMenuOpen = true
                        }
                    )
                }
            }
        )
        TopPillRoom()
        Chips(shown)
    }
}

@Composable
private fun BoardPage.Chips(shown: BoardShown) = with(shown) {
    val remove = stringResource(R.string.remove)
    ActiveChips(
        buildList {
            if (isSelectionMode && isSearchActive && searchQuery.isNotBlank()) {
                add(
                    ActiveChip(
                        stringResource(R.string.search_chip, searchQuery.trim()),
                        stringResource(R.string.close_search)
                    ) { closeSearch() }
                )
            }
            if (sortMode != BoardSortMode.NEWEST) {
                add(ActiveChip(stringResource(sortMode.label), remove) { AppSettings.setBoardSort(context, BoardSortMode.NEWEST.name) })
            }
            if (filterType != BoardFilterType.ALL) {
                add(ActiveChip(stringResource(filterType.label), remove) { filterType = BoardFilterType.ALL })
            }
            PaperPalette.PastelSwatches.firstOrNull { it.storedKey.equals(filterColorHex, ignoreCase = true) }?.let {
                add(ActiveChip(stringResource(it.label), remove) { filterColorHex = null })
            }
        }
    )
}
