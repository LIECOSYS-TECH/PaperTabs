// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.pictures.DrawingFormats
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
internal fun BoardPage.BoardSheets(shown: BoardShown, files: BoardFiles) {
    val uiState = shown.uiState
    val fileProblems by viewModel.fileProblems.collectAsStateWithLifecycle()
    if (showRemindersDialog) {
        RemindersOverviewDialog(
            notes = uiState.notes,
            onOpenNote = { item, row ->
                NoteTransitionKeys.opensFromRow(item.note.id, row)
                open(item.note)
            },
            onDone = viewModel::finishReminder,
            onSnooze = viewModel::snoozeReminder,
            onCancelSnooze = viewModel::cancelSnooze,
            onDismiss = { showRemindersDialog = false }
        )
    }
    if (showExportMdWarning) ExportWarning(uiState, files)
    if (fileProblems.isNotEmpty()) FileProblems(fileProblems)
    PaperMenuSheet(expanded = showsShare, onDismissRequest = { showsShare = false }, title = stringResource(R.string.share_chosen)) {
        PaperMenuRow(stringResource(R.string.share_text), PaperIcons.MorphShare, onClick = { shareChosen() })
        PaperMenuRow(stringResource(R.string.save_chosen_zip), PaperIcons.MorphExportFile, onClick = {
            showsShare = false
            AppLockSession.beginBriefExit()
            files.chosen.launch("PaperTabs-Markdown-${SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())}.zip")
        })
    }
    if (asksToTrash) TrashQuestion()
    if (showMoveToFolderDialog) {
        val chosen = uiState.notes.filter { it.note.id in selectedIds }.map { it.note.folderId }.distinct()
        MoveToFolderSheet(
            folders = uiState.folders,
            current = chosen.singleOrNull()?.let(::CurrentFolder) ?: CurrentFolder(null).takeIf { chosen.size == 1 },
            onMove = { folderId, name -> moveSelected(folderId, name) },
            onMoveToNew = { name -> viewModel.createFolder(name) { moveSelected(it, name) } },
            onDismiss = { showMoveToFolderDialog = false }
        )
    }
}

@Composable
private fun BoardPage.TrashQuestion() {
    val count = selectedIds.size
    val days by AppSettings.trashRetentionDays.collectAsStateWithLifecycle()
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { asksToTrash = false },
        title = { Text(pluralStringResource(R.plurals.trash_these, count, count)) },
        text = { Text(pluralStringResource(R.plurals.trash_kept_about, days, days), style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            PaperButton(
                destructive = true,
                onClick = {
                    asksToTrash = false
                    trashSelected()
                }
            ) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = {
            PaperButton(onClick = { asksToTrash = false }) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun BoardPage.ExportWarning(uiState: MainBoardUiState, files: BoardFiles) {
    val lockedCount = uiState.notes.count { it.note.isLocked }
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { showExportMdWarning = false },
        title = { Text(pluralStringResource(R.plurals.export_plain_title, uiState.notes.size, uiState.notes.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.export_plain_about), style = MaterialTheme.typography.bodyMedium)
                if (lockedCount > 0) {
                    Text(
                        pluralStringResource(R.plurals.export_plain_locked, lockedCount, lockedCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PaperPalette.DeleteIconTint
                    )
                }
                val pictureBytes by produceState(0L) { value = viewModel.backup.pictureBytes() }
                if (pictureBytes > 0L) {
                    PaperSwitchRow(
                        title = stringResource(R.string.with_pictures),
                        checked = exportsPictures
                    ) { exportsPictures = it }
                    val hasDrawings = remember(uiState.notes) {
                        uiState.notes.any { note -> note.lines.any { line -> line.picture?.let(Picture::read)?.isSketch == true } }
                    }
                    if (exportsPictures && hasDrawings) DrawingFormats(drawingsAs) { drawingsAs = it }
                }
                PaperButton(
                    onClick = {
                        showExportMdWarning = false
                        exits.onBackUp()
                    }
                ) { Text(stringResource(R.string.backup_instead)) }
            }
        },
        confirmButton = {
            PaperButton(
                primary = true,
                enabled = uiState.notes.isNotEmpty(),
                onClick = {
                    showExportMdWarning = false
                    AppLockSession.beginBriefExit()
                    val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
                    files.markdown.launch("PaperTabs-Markdown-$stamp.zip")
                }
            ) { Text(stringResource(R.string.export_plain)) }
        },
        dismissButton = {
            PaperButton(onClick = { showExportMdWarning = false }) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun BoardPage.FileProblems(fileProblems: List<FileProblem>) {
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { viewModel.fileProblems.value = emptyList() },
        title = { Text(stringResource(R.string.file_problems)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                fileProblems.forEach { problem ->
                    Column {
                        Text(problem.name, style = MaterialTheme.typography.titleSmall)
                        Text(problem.reason, style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
                    }
                }
            }
        },
        confirmButton = {
            PaperButton(primary = true, onClick = { viewModel.fileProblems.value = emptyList() }) { Text(stringResource(R.string.close)) }
        }
    )
}
