// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperSteps
import xyz.liecosys.papertabs.ui.components.SheetExit
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
fun BackupRestoreDialog(
    viewModel: MainBoardViewModel,
    onDismiss: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenFolder: (Long) -> Unit,
    startWith: Uri? = null,
    onlyRestore: Boolean = false
) = with(rememberBackupForm(viewModel, startWith, onlyRestore, BackupExits(onDismiss, onOpenNote, onOpenFolder))) {
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        isPicking = false
        if (uri == null) viewModel.backup.reset() else viewModel.backup.save(context.applicationContext, uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        isPicking = false
        if (uri != null) AppLockSession.whenUnlocked { scope.launch { check(uri) } }
    }
    FollowsTheWork(exportLauncher)
    val pickBackup = {
        showImportPassphrase = false
        AppLockSession.beginBriefExit()
        isPicking = true
        importLauncher.launch(arrayOf("*/*"))
    }
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { if (!isBusy) close() },
        keepOnLock = isBusy || mode.isHeld || mode == BackupStep.LockedInBackup || mode == BackupStep.Saved,
        canDismiss = { !isBusy && !mode.isHeld },
        onHeld = { exit -> if (!isBusy && exit != SheetExit.TapOutside) goBack() },
        containerColor = PaperPalette.BoardCanvas,
        title = { Text(stringResource(mode.title), style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.PrimaryInk)) },
        text = {
            PaperSteps(mode, PaperPalette.BoardCanvas) { step ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (step) {
                        BackupStep.Menu -> MenuStep(pickBackup)
                        BackupStep.Pick -> PickStep()
                        BackupStep.LockedWarning -> LockedWarningStep()
                        BackupStep.Export -> ExportStep()
                        BackupStep.LockedInBackup -> LockedInBackupStep()
                        BackupStep.Choose -> ChooseStep()
                        BackupStep.Import -> ImportStep()
                        BackupStep.Saved -> SavedStep()
                    }
                }
            }
            when (val now = stage) {
                is BackupStage.Working -> BusyBar(stringResource(now.label), share = null)
                is BackupStage.Restoring -> BusyBar(
                    stringResource(R.string.restoring_notes, now.done, now.total),
                    now.done / now.total.coerceAtLeast(1).toFloat()
                )
                else -> Unit
            }
        },
        confirmButton = { MainButton(pickBackup) },
        dismissButton = {
            if (mode != BackupStep.Saved) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != home && !isBusy) {
                    PaperButton(
                        onClick = { goBack() }
                    ) {
                        Text(stringResource(R.string.back))
                    }
                }
                PaperButton(enabled = !isBusy, onClick = { close() }) {
                    Text(stringResource(R.string.close))
                }
            }
        }
    )
}

@Composable
private fun BackupForm.MainButton(pickBackup: () -> Unit) {
    val opened = (stage as? BackupStage.Opened)?.preview
    val hasWork = opened == null || !choice.onlyMissing || opened.missing > 0 || opened.folders > 0 ||
        (opened.hasSettings && choice.withSettings)
    val button: Pair<Int, () -> Unit> = when (mode) {
        BackupStep.Menu, BackupStep.LockedInBackup -> return
        BackupStep.Pick -> R.string.restore_pick to pickBackup
        BackupStep.LockedWarning -> R.string.go_on to { confirmLocked() }
        BackupStep.Export -> R.string.save_backup to { saveBackup() }
        BackupStep.Import -> R.string.next to { openBackup() }
        BackupStep.Saved -> R.string.done to { close() }
        BackupStep.Choose -> R.string.restore to { restore(false) }
    }
    val isEnabled = mode == BackupStep.LockedWarning || mode == BackupStep.Saved || (!isBusy && (mode != BackupStep.Choose || hasWork))
    PaperButton(primary = true, enabled = isEnabled, onClick = button.second) { Text(stringResource(button.first)) }
}
