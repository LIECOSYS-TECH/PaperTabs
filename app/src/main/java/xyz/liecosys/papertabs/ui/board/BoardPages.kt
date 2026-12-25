// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

internal data class BoardView(val folder: FolderFilter, val sort: BoardSortMode, val type: BoardFilterType, val colorKey: String?)

@Stable
internal class BoardPages(first: BoardView) {
    var shown by mutableStateOf(first)
        private set
    var isTurning by mutableStateOf(false)
        private set
    private val fade = Animatable(1f)
    val alpha get() = fade.value

    suspend fun turnTo(next: BoardView, grid: LazyStaggeredGridState, isReduced: Boolean) {
        if (next == shown && fade.value == 1f) return
        isTurning = true
        if (!isReduced && next != shown) fade.animateTo(0f, tween(90))
        shown = next
        grid.requestScrollToItem(0)
        if (isReduced) fade.snapTo(1f) else fade.animateTo(1f, tween(150))
        isTurning = false
    }
}

@Composable
internal fun rememberBoardPages(chosen: BoardView, grid: LazyStaggeredGridState): BoardPages {
    val pages = remember { BoardPages(chosen) }
    val isReduced = rememberReducedMotion()
    LaunchedEffect(chosen) { pages.turnTo(chosen, grid, isReduced) }
    return pages
}

internal sealed interface EmptyKind {
    data object Board : EmptyKind
    data object Folder : EmptyKind
    data object Unfiled : EmptyKind
    data object Filter : EmptyKind
    class Search(val query: String, val place: String?) : EmptyKind
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmptyBoard(
    kind: EmptyKind,
    canSearchAll: Boolean,
    onSearchAll: () -> Unit,
    onNewNote: () -> Unit,
    onImport: () -> Unit,
    onRestore: () -> Unit
) {
    val shape = RoundedCornerShape(PaperTokens.CornerMedium)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .clip(shape)
            .background(PaperPalette.CanvasWell)
            .paperBorder(1.dp, PaperPalette.CardBorder, shape)
            .padding(24.dp)
    ) {
        Text(
            text = when (kind) {
                EmptyKind.Board -> stringResource(R.string.no_notes_yet)
                EmptyKind.Folder -> stringResource(R.string.folder_empty)
                EmptyKind.Unfiled -> stringResource(R.string.unfiled_empty)
                EmptyKind.Filter -> stringResource(R.string.filter_empty)
                is EmptyKind.Search -> if (kind.place == null) {
                    stringResource(R.string.search_empty, kind.query)
                } else {
                    stringResource(R.string.search_empty_in, kind.place, kind.query)
                }
            },
            style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.PrimaryInk),
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        if (kind == EmptyKind.Board) {
            Text(
                text = stringResource(R.string.no_notes_about),
                style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe),
                textAlign = TextAlign.Center
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (kind) {
                EmptyKind.Board -> {
                    PaperButton(onClick = onImport) { Text(stringResource(R.string.import_text_files)) }
                    PaperButton(onClick = onRestore) { Text(stringResource(R.string.restore_from_file)) }
                }
                EmptyKind.Folder -> PaperButton(onClick = onNewNote) { Text(stringResource(R.string.new_note)) }
                is EmptyKind.Search -> if (canSearchAll) PaperButton(onClick = onSearchAll) { Text(stringResource(R.string.search_all)) }
                EmptyKind.Filter, EmptyKind.Unfiled -> Unit
            }
        }
    }
}
