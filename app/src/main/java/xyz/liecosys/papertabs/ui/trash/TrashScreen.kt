// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.trash

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.searchWords
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.board.BoardBar
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.board.SearchPill
import xyz.liecosys.papertabs.ui.board.SelectAllButton
import xyz.liecosys.papertabs.ui.board.isFoundBy
import xyz.liecosys.papertabs.ui.board.nameAmong
import xyz.liecosys.papertabs.ui.board.stopReading
import xyz.liecosys.papertabs.ui.components.BackPill
import xyz.liecosys.papertabs.ui.components.BarHeight
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.NewUnderTheFinger
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperBarAction
import xyz.liecosys.papertabs.ui.components.PaperBottomBar
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.TopPillRoom
import xyz.liecosys.papertabs.ui.components.foldable
import xyz.liecosys.papertabs.ui.components.momentText
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.components.rememberNow
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.security.ignoreCoveredTouches
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor
import xyz.liecosys.papertabs.ui.theme.written

private const val SEARCH_ABOVE = 10
private const val EMPTY_MS = 200
private const val EMPTY_AFTER_MS = 180

internal sealed interface TrashLeaves {
    data class SelfDestructs(val at: Long) : TrashLeaves
    data class InDays(val days: Int) : TrashLeaves
}

internal fun trashLeaves(note: NoteEntity, retentionDays: Int, now: Long): TrashLeaves {
    val deletedAt = note.deletedAt ?: now
    val destructAt = note.destructAt
    if (destructAt != null && destructAt < deletedAt + TimeUnit.DAYS.toMillis(retentionDays.toLong())) {
        return TrashLeaves.SelfDestructs(destructAt)
    }
    fun day(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    val days = ChronoUnit.DAYS.between(day(now), day(deletedAt + TimeUnit.DAYS.toMillis(retentionDays.toLong()))).toInt()
    return TrashLeaves.InDays(days.coerceIn(0, retentionDays))
}

@Composable
internal fun leavesText(leaves: TrashLeaves): String = when {
    leaves is TrashLeaves.SelfDestructs -> stringResource(R.string.self_destructs, momentText(LocalContext.current, leaves.at))
    leaves is TrashLeaves.InDays && leaves.days == 1 -> stringResource(R.string.deletes_tomorrow)
    leaves is TrashLeaves.InDays && leaves.days > 0 -> pluralStringResource(R.plurals.deletes_in, leaves.days, leaves.days)
    else -> stringResource(R.string.deletes_today)
}

@Composable
fun TrashScreen(
    viewModel: MainBoardViewModel,
    onNavigateBack: () -> Unit,
    onOpenNote: (Long) -> Unit = {}
) {
    val page = rememberTrashPage(viewModel, onOpenNote)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val hideLockedTitles by AppSettings.hideLockedTitles.collectAsStateWithLifecycle()
    val retentionDays by AppSettings.trashRetentionDays.collectAsStateWithLifecycle()
    val reading by viewModel.reading.collectAsStateWithLifecycle()
    val trashed = uiState.trashedNotes
    page.trashed = trashed
    NewUnderTheFinger(page.isSelecting)
    val now = rememberNow()
    val voiceWord = stringResource(R.string.voice_note)
    val words = remember(page.searchText, page.isSearching) { if (page.isSearching) searchWords(page.searchText) else emptyList() }
    val shown = remember(trashed, words, hideLockedTitles, voiceWord) {
        if (words.isEmpty()) trashed else trashed.filter { it.isFoundBy(words, hideLockedTitles, voiceWord) }
    }
    val hasBar = page.isSelecting || page.isSearching || trashed.size > SEARCH_ABOVE
    val leaves: @Composable (NoteEntity) -> String = { leavesText(trashLeaves(it, retentionDays, now)) }
    page.FollowsTheTrash(trashed, uiState.isTrashLoaded)

    Box(modifier = Modifier.fillMaxSize().background(PaperPalette.BoardCanvas)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .paperPageWidth()
        ) {
            page.TopRow(shown, onNavigateBack)
            TopPillRoom()
            Box(modifier = Modifier.fillMaxSize()) {
                page.TrashList(shown, hideLockedTitles, hasBar, leaves)
                androidx.compose.animation.AnimatedVisibility(
                    visible = shown.isEmpty() && uiState.isTrashLoaded,
                    enter = fadeIn(tween(EMPTY_MS, delayMillis = EMPTY_AFTER_MS)),
                    exit = fadeOut(PaperMotion.fade())
                ) { NothingInTrash(page.searchText.trim().takeIf { words.isNotEmpty() }, retentionDays) }
            }
        }
        AnimatedVisibility(
            visible = hasBar,
            enter = slideInVertically(PaperMotion.move()) { it } + fadeIn(PaperMotion.fade()),
            exit = slideOutVertically(PaperMotion.move()) { it } + fadeOut(PaperMotion.fade()),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            page.BottomBar()
        }
    }

    reading?.let { note ->
        val noteId = note.note.id
        LaunchedEffect(trashed) { if (trashed.none { it.note.id == noteId }) viewModel.stopReading() }
        TrashedNoteSheet(
            item = note,
            leaves = leaves(note.note),
            folder = note.goneFolder ?: uiState.folders.firstOrNull { it.id == note.note.folderId }?.nameAmong(uiState.folders),
            onRestore = { page.restoreRead(noteId) },
            onDelete = { page.toDelete = setOf(noteId) },
            onDismiss = viewModel::stopReading
        )
    }
    page.Questions(trashed.size)
}

@Composable
private fun TrashPage.FollowsTheTrash(trashed: List<NoteWithLines>, isLoaded: Boolean) {
    LaunchedEffect(trashed) {
        val there = trashed.mapTo(HashSet()) { it.note.id }
        selected = selected.filterTo(HashSet()) { it in there }
        if (isLoaded && there.isEmpty()) {
            stopSelecting()
            stopSearching()
        }
    }
    LaunchedEffect(isSearching) { if (isSearching) runCatching { searchFocus.requestFocus() } }
    BackHandler(enabled = isSelecting || isSearching) { if (isSelecting) stopSelecting() else stopSearching() }
}

@Composable
private fun TrashPage.TopRow(shown: List<NoteWithLines>, onNavigateBack: () -> Unit) {
    AnimatedContent(
        targetState = isSelecting,
        transitionSpec = {
            fadeIn(PaperMotion.move()) togetherWith fadeOut(PaperMotion.fade()) using SizeTransform(clip = false) { _, _ -> PaperMotion.move() }
        },
        contentAlignment = Alignment.CenterStart,
        label = "trashTop"
    ) { selecting ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (selecting) {
                PaperRoundButton(PaperIcons.MorphCloseX, stringResource(R.string.cancel_selection), ::stopSelecting)
                Text(
                    text = stringResource(R.string.selected_count, selected.size),
                    style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.PrimaryInk),
                    modifier = Modifier.weight(1f).padding(start = 12.dp).semantics { heading() }
                )
                val all = shown.mapTo(HashSet()) { it.note.id }
                val hasAll = all.isNotEmpty() && selected.containsAll(all)
                SelectAllButton(hasAll) { selected = if (hasAll) emptySet() else all }
                return@Row
            }
            BackPill(stringResource(R.string.trash), onNavigateBack)
            AnimatedVisibility(trashed.isNotEmpty(), enter = fadeIn(PaperMotion.fade()), exit = fadeOut(PaperMotion.fade())) {
                PaperButton(destructive = true, onClick = { emptiesTrash = true }) {
                    Text(text = stringResource(R.string.empty_trash))
                }
            }
        }
    }
}

@Composable
private fun TrashPage.TrashList(
    shown: List<NoteWithLines>,
    hidesTitles: Boolean,
    hasBar: Boolean,
    leaves: @Composable (NoteEntity) -> String
) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 16.dp,
            end = 16.dp,
            bottom = 16.dp + (if (hasBar) BarHeight + 8.dp else 0.dp) + screenInsets().asPaddingValues().calculateBottomPadding()
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(
            items = shown,
            key = { it.note.id },
            contentType = { "trash_item" }
        ) { item ->
            val noteId = item.note.id
            TrashRow(
                item = item,
                hidesTitle = item.note.isLocked && hidesTitles,
                leaves = leaves(item.note),
                isSelecting = isSelecting,
                isSelected = noteId in selected,
                onOpen = { open(noteId) },
                onSelect = { select(noteId) },
                onRestore = { restore(setOf(noteId)) },
                onDelete = { toDelete = setOf(noteId) },
                modifier = Modifier.animateItem(PaperMotion.fade(), PaperMotion.list(), PaperMotion.fade()).foldable(noteId)
            )
        }
    }
}

@Composable
private fun NothingInTrash(searched: String?, retentionDays: Int) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (searched == null) stringResource(R.string.trash_is_empty) else stringResource(
                    R.string.no_match_in_trash,
                    searched
                ),
                style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.MutedOliveTaupe)
            )
            if (searched == null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = pluralStringResource(R.plurals.trash_kept_about, retentionDays, retentionDays),
                    style = MaterialTheme.typography.labelMedium.copy(color = PaperPalette.EmptyNoteInk)
                )
            }
        }
    }
}

@Composable
private fun TrashPage.BottomBar() {
    val keyboard = LocalSoftwareKeyboardController.current
    PaperBottomBar {
        BoardBar(isSelecting, { isSearching = true }.takeUnless { isSearching }) { selecting ->
            if (selecting) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    PaperBarAction(
                        stringResource(R.string.restore),
                        PaperIcons.MorphRestoreArrow,
                        { restore(selected) },
                        selected.isNotEmpty()
                    )
                    PaperBarAction(
                        text = stringResource(R.string.delete_forever),
                        icon = PaperIcons.MorphTrashIdle,
                        onClick = { toDelete = selected },
                        enabled = selected.isNotEmpty(),
                        tint = PaperPalette.DeleteIconTint
                    )
                }
            } else {
                SearchPill(
                    hint = stringResource(R.string.search_trash),
                    isOpen = isSearching,
                    query = searchText,
                    focus = searchFocus,
                    onFocus = {
                        searchFocus.requestFocus()
                        keyboard?.show()
                    },
                    onQuery = { searchText = it.replace('\n', ' ') },
                    onDone = { keyboard?.hide() },
                    onClose = ::stopSearching
                )
            }
        }
    }
}

@Composable
private fun TrashPage.Questions(count: Int) {
    if (emptiesTrash) {
        DeleteForeverDialog(
            title = stringResource(R.string.empty_trash_question),
            about = pluralStringResource(R.plurals.empty_trash_about, count, count),
            confirm = stringResource(R.string.empty_trash),
            onDismiss = { emptiesTrash = false }
        ) { empty() }
    }
    toDelete?.let { noteIds ->
        val isOne = noteIds.size == 1
        DeleteForeverDialog(
            title = if (isOne) {
                stringResource(R.string.delete_forever_question)
            } else {
                pluralStringResource(R.plurals.delete_many_forever_question, noteIds.size, noteIds.size)
            },
            about = stringResource(if (isOne) R.string.delete_forever_about else R.string.delete_many_forever_about),
            confirm = stringResource(R.string.delete_forever),
            onDismiss = { toDelete = null }
        ) { deleteForever(noteIds) }
    }
}

private fun kindOf(item: NoteWithLines): Int? {
    if (item.note.isLocked || item.lines.any { it.text.isNotBlank() }) return null
    val first = item.sortedLines().firstNotNullOfOrNull { it.picture?.let(Picture::read) } ?: return null
    return if (first.isVoice) R.string.voice_note else if (first.isSketch) R.string.drawing else R.string.picture
}

@Composable
private fun TrashRow(
    item: NoteWithLines,
    hidesTitle: Boolean,
    leaves: String,
    isSelecting: Boolean,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onSelect: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardColor = PaperPalette.colorFromHex(item.note.colorHex).copy(alpha = 0.6f).compositeOver(PaperPalette.BoardCanvas)
    val title = if (hidesTitle) stringResource(R.string.private_note) else item.note.title.trim()
    val kind = remember(item) { kindOf(item) }?.let { stringResource(it) }.orEmpty()
    val preview = if (item.note.isLocked) {
        stringResource(R.string.locked_note)
    } else {
        remember(item) { item.sortedLines().firstOrNull { it.text.isNotBlank() }?.text } ?: kind
    }
    val spokenTitle = title.ifEmpty { kind }.ifEmpty { stringResource(R.string.untitled_note) }
    val shape = RoundedCornerShape(PaperTokens.CornerMedium)
    val edge by fadingColor(
        if (isSelected) PaperPalette.AccentTint else PaperPalette.edgeOf(PaperPalette.colorFromHex(item.note.colorHex)).copy(alpha = 0.6f),
        PaperMotion.move(),
        label = "edge"
    )
    val edgeWidth by animateDpAsState(if (isSelected) 2.5.dp else 1.dp, PaperMotion.move(), label = "edgeWidth")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isSelecting) Modifier.paperSelected(isSelected) else Modifier)
            .paperPress(
                onClickLabel = stringResource(if (isSelecting) R.string.select else R.string.open_trashed),
                onLongClickLabel = stringResource(R.string.select),
                onLongClick = onSelect,
                onClick = onOpen
            )
            .clip(shape)
            .background(cardColor)
            .paperBorder(edgeWidth, edge, shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (title.isNotEmpty()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.PrimaryInk).written(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (preview.isNotEmpty()) {
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.PrimaryInk).written(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (title.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_note),
                    style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.EmptyNoteInk)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = leaves, style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe))
        }
        AnimatedVisibility(!isSelecting) {
            Row {
                Spacer(modifier = Modifier.width(8.dp))
                RoundAction(
                    icon = PaperIcons.MorphRestoreArrow,
                    label = stringResource(R.string.restore_named, spokenTitle),
                    well = PaperPalette.NoteWell,
                    tint = PaperPalette.PrimaryInk,
                    onClick = onRestore
                )
                Spacer(modifier = Modifier.width(8.dp))
                RoundAction(
                    icon = PaperIcons.MorphTrashIdle,
                    label = stringResource(R.string.delete_named_forever, spokenTitle),
                    well = PaperPalette.DeleteIconBg,
                    tint = PaperPalette.DeleteIconTint,
                    onClick = onDelete
                )
            }
        }
    }
}

@Composable
private fun RoundAction(icon: MorphIconData, label: String, well: Color, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .paperPress(onClick = onClick)
            .clip(CircleShape)
            .background(well),
        contentAlignment = Alignment.Center
    ) {
        MorphIcon(icon = icon, contentDescription = label, tint = tint, modifier = Modifier.size(PaperTokens.IconMedium))
    }
}

@Composable
private fun DeleteForeverDialog(title: String, about: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperPalette.BoardCanvas,
        title = { Text(title, color = PaperPalette.PrimaryInk) },
        text = { Text(about, color = PaperPalette.MutedOliveTaupe) },
        confirmButton = {
            PaperButton(destructive = true, modifier = Modifier.ignoreCoveredTouches(), onClick = onConfirm) {
                Text(confirm)
            }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
