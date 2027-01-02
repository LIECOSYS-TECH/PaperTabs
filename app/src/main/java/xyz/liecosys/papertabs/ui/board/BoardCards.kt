// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.binnable
import xyz.liecosys.papertabs.ui.components.foldable
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.components.unfolding
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.FirstFrameHold
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private val CARD_HEIGHT = 196.dp

@Composable
internal fun BoardPage.Cards(shown: BoardShown, files: BoardFiles, below: Dp) = with(shown) {
    val dismissEmptySearchModifier = if (isSearchActive && searchQuery.isEmpty()) {
        Modifier.pointerInput(Unit) { detectTapGestures { closeSearch() } }
    } else {
        Modifier
    }
    Box(Modifier.fillMaxSize()) {
        androidx.compose.animation.AnimatedVisibility(
            visible = displayedNotes.isEmpty() && burns.count == 0,
            modifier = Modifier.zIndex(1f),
            enter = fadeIn(PaperMotion.move()),
            exit = fadeOut(PaperMotion.fade())
        ) { NothingHere(shown, files, dismissEmptySearchModifier, below) }
        val cardHeight = if (isListView) null else CARD_HEIGHT * LocalDensity.current.fontScale.coerceAtLeast(1f)
        LazyVerticalStaggeredGrid(
            state = gridState,
            columns = if (isListView) StaggeredGridCells.Fixed(1) else StaggeredGridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = below
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalItemSpacing = 0.dp,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = pages.alpha }
                .then(if (isListView) Modifier.paperPageWidth(672.dp) else Modifier)
                .then(dismissEmptySearchModifier)
        ) {
            sectionsWithAsh.forEachIndexed { place, section ->
                if (section.hasLabel) {
                    item(key = section.key, span = StaggeredGridItemSpan.FullLine, contentType = "label") {
                        Text(
                            text = section.label(),
                            style = MaterialTheme.typography.titleSmall,
                            color = PaperPalette.MutedOliveTaupe,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .animateItem(PaperMotion.fade(), PaperMotion.list(), PaperMotion.fade())
                                .padding(start = 4.dp, end = 4.dp, top = if (place == 0) 4.dp else 16.dp)
                                .semantics { heading() }
                        )
                    }
                }
                items(section.notes, key = { it.note.id }, contentType = { "note_card" }) { Card(this@Cards, shown, it, cardHeight) }
            }
        }
    }
}

@Composable
private fun BoardPage.NothingHere(shown: BoardShown, files: BoardFiles, tapToClose: Modifier, below: Dp) = with(shown) {
    val hint = when {
        query.isNotEmpty() -> EmptyKind.Search(query, placeName)
        filterType != BoardFilterType.ALL || filterColorHex != null -> EmptyKind.Filter
        activeFolderFilter is FolderFilter.Folder -> EmptyKind.Folder
        activeFolderFilter is FolderFilter.Unfiled -> EmptyKind.Unfiled
        else -> EmptyKind.Board
    }
    val kept = remember { arrayOf(hint) }
    if (displayedNotes.isEmpty()) kept[0] = hint
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(tapToClose)
            .padding(28.dp)
            .padding(bottom = below),
        contentAlignment = Alignment.Center
    ) {
        EmptyBoard(
            kind = kept[0],
            canSearchAll = activeFolderFilter !is FolderFilter.All || filterType != BoardFilterType.ALL || filterColorHex != null,
            onSearchAll = { showAll() },
            onNewNote = { newNote() },
            onImport = {
                AppLockSession.beginBriefExit()
                files.texts.launch(NOTE_FILES)
            },
            onRestore = exits.onBackUp
        )
    }
}

@Composable
private fun LazyStaggeredGridItemScope.Card(page: BoardPage, shown: BoardShown, noteWithLines: NoteWithLines, cardHeight: Dp?) =
    with(page) {
        val pages = shown.pages
        val burns = shown.burns
        val broughtBack = shown.broughtBack
        val noteId = noteWithLines.note.id
        val isDragging = drag.noteId == noteId
        val isSelected = isSelectionMode && noteId in selectedIds
        val dragScale by animateFloatAsState(
            targetValue = if (isDragging && drag.isCarried) 1.03f else 1f,
            animationSpec = PaperMotion.press(),
            label = "dragScale"
        )

        val ticksOnBoard by AppSettings.ticksOnBoard.collectAsStateWithLifecycle()
        val canDrag = !isSelectionMode && shown.canArrange
        val dragHandle = if (!isSelectionMode || isSelected) {
            drag.handleFor(
                noteId = noteId,
                asksFirst = isSelected || noteWithLines.note.isLocked,
                onBinned = { if (isSelected) selectedDropped() else trashDropped(noteId) }
            ) {
                showsColors = false
                feel(HapticFeedbackType.LongPress)
            }
        } else {
            null
        }
        val carried = if (isSelected && drag.isCarried) selectedIds.size else 1
        val stepBack by animateFloatAsState(
            targetValue = if (carried > 1 && !isDragging) 0.4f else 1f,
            animationSpec = PaperMotion.fade(),
            label = "stepBack"
        )

        Box(
            modifier = Modifier
                .then(
                    if (!isDragging && !pages.isTurning) Modifier.animateItem(
                        PaperMotion.fade<Float>().takeIf { noteId !in broughtBack },
                        PaperMotion.list(),
                        PaperMotion.fade()
                    ) else Modifier
                )
                .zIndex(if (isDragging || noteId in broughtBack || burns.of(noteId) != null) 1f else 0f)
                .burning(noteId, burns)
        ) {
            PaperNoteCard(
                noteWithLines = noteWithLines,
                isDragging = (isDragging && drag.isCarried) || drag.heldId == noteId,
                isSelected = isSelected,
                carried = carried,
                searchQuery = if (isSearchActive) shown.searchQuery.trim() else "",
                dragHandle = dragHandle,
                isSelecting = isSelectionMode,
                height = cardHeight,
                onMoveUp = if (canDrag) mover(noteWithLines, -1) else null,
                onMoveDown = if (canDrag) mover(noteWithLines, 1) else null,
                ignoreLongPress = { drag.heldId == noteId || drag.noteId == noteId },
                onLongClick = { hold(noteId) },
                onClick = { tap(noteWithLines.note) },
                onTick = if (!ticksOnBoard || isSelectionMode) null else {
                    { line ->
                        feel.toggle(!line.isChecked)
                        viewModel.tick(noteId, line.id, !line.isChecked)
                    }
                },
                modifier = Modifier.foldable(noteId, isSelected).unfolding(noteId in broughtBack).graphicsLayer {
                    scaleX = dragScale
                    scaleY = dragScale
                    alpha = stepBack
                    drag.offsetOf(noteId).let {
                        translationX = it.x
                        translationY = it.y
                    }
                }.binnable(cardBinId(noteId))
            )
        }
    }

@Composable
internal fun OpeningNotes() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(FirstFrameHold.MAX_HOLD_MS)
        visible = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = PaperMotion.fade(),
        label = "openingNotes"
    )
    if (!visible) return
    val spin by rememberInfiniteTransition(label = "openingSpin").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1000, easing = LinearEasing)),
        label = "openingSpinAngle"
    )
    val reducedMotion = rememberReducedMotion()
    Column(
        modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        MorphIcon(
            icon = PaperIcons.MorphLoader,
            contentDescription = null,
            tint = PaperPalette.MutedOliveTaupe,
            modifier = Modifier.size(PaperTokens.IconLarge).graphicsLayer { rotationZ = if (reducedMotion) 0f else spin }
        )
        Text(
            text = stringResource(R.string.opening_notes),
            style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe)
        )
    }
}
