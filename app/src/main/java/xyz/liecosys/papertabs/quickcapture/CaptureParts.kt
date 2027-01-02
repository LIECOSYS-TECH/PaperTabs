// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.board.CurrentFolder
import xyz.liecosys.papertabs.ui.board.MoveToFolderSheet
import xyz.liecosys.papertabs.ui.components.FocusKeeper
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperSheet
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.editor.lineNumbers
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written
import xyz.liecosys.papertabs.widget.BoardRow
import xyz.liecosys.papertabs.widget.recordIntent

@Composable
internal fun CaptureHeader(state: QuickCaptureState, viewModel: QuickCaptureViewModel, keeper: FocusKeeper, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.weight(1f)) { TitleField(state, viewModel, keeper) }
        AnimatedVisibility(visible = state.isBlank && !state.isSaving) {
            val context = LocalContext.current
            PaperRoundButton(
                icon = PaperIcons.MorphMic,
                label = stringResource(R.string.voice_record_voice),
                onClick = {
                    context.startActivity(recordIntent(context))
                    onClose()
                },
                modifier = Modifier.padding(end = 8.dp),
                well = PaperPalette.NoteWell
            )
        }
        PaperRoundButton(
            icon = PaperIcons.MorphCloseX,
            label = stringResource(R.string.cancel),
            onClick = onClose,
            enabled = !state.isSaving,
            well = PaperPalette.NoteWell
        )
    }
}

@Composable
internal fun ColumnScope.CaptureLines(state: QuickCaptureState, viewModel: QuickCaptureViewModel, keeper: FocusKeeper) {
    Column(
        modifier = Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .heightIn(min = 130.dp)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .background(PaperPalette.NoteWell)
            .pointerInput(viewModel) { detectTapGestures { if (!viewModel.state.value.isSaving) viewModel.writeAtTheEnd() } }
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val numbers = remember(state.lines) { lineNumbers(state.lines) }
        state.lines.forEachIndexed { index, line ->
            key(line.clientKey) {
                LineRow(
                    line = line,
                    number = numbers[index],
                    position = index + 1,
                    count = state.lines.size,
                    isOnlyLine = state.lines.size == 1,
                    focusAt = if (state.pendingFocusKey == line.clientKey) state.pendingFocusOffset else null,
                    enabled = !state.isSaving,
                    viewModel = viewModel,
                    keeper = keeper
                )
            }
        }
    }
}

@Composable
internal fun CaptureActions(
    state: QuickCaptureState,
    viewModel: QuickCaptureViewModel,
    isLow: Boolean,
    onShowFolders: (() -> Unit) -> Unit,
    onChooseFolder: () -> Unit,
    onAddToNote: () -> Unit = {}
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = if (isLow) 6.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ListModes(state.listMode, enabled = !state.isSaving, viewModel::setListMode)
        if (isLow) {
            SaveButton(state.isSaving, viewModel::save, Modifier.weight(1f))
        } else {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                ChosenFolder(viewModel, onShowFolders, onChooseFolder)
            }
        }
    }
    if (isLow) return
    Row(Modifier.padding(top = 10.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        AnimatedVisibility(!state.isBlank) {
            PaperButton(onClick = onAddToNote, enabled = !state.isSaving, well = PaperPalette.NoteWell) { Text(stringResource(R.string.add_to_existing)) }
        }
        SaveButton(state.isSaving, viewModel::save, Modifier.weight(1f))
    }
}

@Composable
internal fun FolderChoice(viewModel: QuickCaptureViewModel, onDismiss: () -> Unit) {
    val folders by viewModel.folders.collectAsStateWithLifecycle(emptyList())
    MoveToFolderSheet(
        folders = folders,
        current = CurrentFolder(AppSettings.quickFolder.collectAsStateWithLifecycle().value),
        onMove = { folderId, _ ->
            onDismiss()
            viewModel.chooseFolder(folderId)
        },
        onMoveToNew = { name ->
            onDismiss()
            viewModel.chooseNewFolder(name)
        },
        onDismiss = onDismiss
    )
}

@Composable
internal fun NoteChoiceSheet(viewModel: QuickCaptureViewModel, onDismiss: () -> Unit) {
    val loaded by produceState<List<BoardRow>?>(null) { value = viewModel.openNotes() }
    val notes = loaded ?: return
    PaperSheet(onDismissRequest = onDismiss) {
        Text(
            text = stringResource(R.string.add_to_which),
            style = MaterialTheme.typography.titleLarge,
            color = PaperPalette.PrimaryInk,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() }
        )
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (notes.isEmpty()) item {
                Text(stringResource(R.string.no_open_notes), style = MaterialTheme.typography.bodyMedium, color = PaperPalette.MutedOliveTaupe)
            }
            items(notes, key = { it.note.id }) { row ->
                val title = row.note.title.trim()
                Column(
                    Modifier
                        .fillMaxWidth()
                        .paperPress {
                            onDismiss()
                            viewModel.addToNote(row.note.id)
                        }
                        .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                        .background(PaperPalette.colorFromHex(row.note.colorHex))
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(PaperTokens.CornerMedium))
                        .padding(14.dp)
                ) {
                    if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleSmall.written(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val line = row.line?.text.orEmpty()
                    if (line.isNotEmpty() || title.isEmpty()) Text(
                        line.ifEmpty { stringResource(R.string.empty_note) },
                        style = MaterialTheme.typography.bodyMedium.written(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = PaperTokens.Space3), Arrangement.End) {
            PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
internal fun DiscardQuestion(onDiscard: () -> Unit, onDismiss: () -> Unit) {
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperPalette.SurfaceCard,
        title = { Text(stringResource(R.string.discard_note_title), color = PaperPalette.PrimaryInk) },
        text = { Text(stringResource(R.string.discard_note_about), color = PaperPalette.MutedOliveTaupe) },
        confirmButton = {
            PaperButton(
                destructive = true,
                onClick = onDiscard
            ) { Text(stringResource(R.string.discard)) }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss) { Text(stringResource(R.string.keep_editing)) }
        }
    )
}
