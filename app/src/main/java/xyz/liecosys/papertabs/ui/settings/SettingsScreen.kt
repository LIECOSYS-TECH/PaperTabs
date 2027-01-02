// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import android.text.format.DateUtils
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.board.BackupRestoreDialog
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.board.lastReminderCheck
import xyz.liecosys.papertabs.ui.board.shortenTrash
import xyz.liecosys.papertabs.ui.components.BackPill
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.TopPillRoom
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.EraseEverythingDialog
import xyz.liecosys.papertabs.ui.security.OwnerCheck
import xyz.liecosys.papertabs.ui.security.needsVerificationToErase
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
fun SettingsScreen(
    viewModel: MainBoardViewModel,
    onNavigateBack: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenFolder: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    var showBackupDialog by rememberSaveable { mutableStateOf(false) }
    var showEraseDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    val setTrashDays = askForTrashDays(viewModel, uiState.trashedNotes, activity)

    if (showBackupDialog) {
        BackupRestoreDialog(
            viewModel = viewModel,
            onDismiss = { showBackupDialog = false },
            onOpenNote = onOpenNote,
            onOpenFolder = onOpenFolder
        )
    }
    if (showEraseDialog && activity != null) {
        EraseEverythingDialog(
            activity = activity,
            onBackUp = {
                showEraseDialog = false
                showBackupDialog = true
            },
            onDismiss = { showEraseDialog = false }
        )
    }
    if (showAboutDialog) AboutDialog(onDismiss = { showAboutDialog = false })

    Scaffold(
        containerColor = PaperPalette.BoardCanvas,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PaperPalette.BoardCanvas)
                .padding(innerPadding)
        ) {
            BackRow(onNavigateBack)
            TopPillRoom()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .paperPageWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LookSection()
                NotesSection()
                SettingsSection(stringResource(R.string.voice_settings)) { VoiceRows() }
                SettingsSection(stringResource(R.string.reminders_and_timers)) { ReminderRows(viewModel.lastReminderCheck()) }
                PrivacySection(activity)
                KeepSection(
                    trashed = uiState.trashedNotes,
                    onBackup = { showBackupDialog = true },
                    onOpenTrash = onOpenTrash,
                    onTrashDays = setTrashDays,
                    onErase = { if (activity != null) scope.launch { askToErase(activity) { showEraseDialog = true } } }
                )
                AboutSection(onAbout = { showAboutDialog = true })
                SettingsFooter()
            }
        }
    }
}

@Composable
private fun BackRow(onNavigateBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) { BackPill(stringResource(R.string.settings), onNavigateBack) }
}

private suspend fun askToErase(activity: FragmentActivity, onVerified: () -> Unit) {
    if (!needsVerificationToErase(activity)) return onVerified()
    AppLockSession.beginBriefExit(AppLockSession.VERIFY_MS)
    OwnerCheck.authenticate(
        activity = activity,
        title = activity.getString(R.string.erase_verify_title),
        subtitle = activity.getString(R.string.erase_verify_reason),
        unlockNotes = false,
        onSuccess = {
            AppLockSession.endBriefExit()
            onVerified()
        },
        onError = { message ->
            AppLockSession.endBriefExit()
            if (message != null) PaperSonarController.show(message = message, tone = SonarTone.WARNING)
        }
    )
}

@Composable
private fun askForTrashDays(viewModel: MainBoardViewModel, trashed: List<NoteWithLines>, activity: FragmentActivity?): (Int) -> Unit {
    val context = LocalContext.current
    val resources = LocalResources.current
    var shorterTrash by remember { mutableStateOf<Pair<Int, List<NoteWithLines>>?>(null) }
    fun setTrashDays(days: Int) {
        viewModel.shortenTrash(context, days)
        PaperSonarController.show(
            message = resources.getQuantityString(R.plurals.trash_kept_for, days, days),
            tone = SonarTone.NEUTRAL,
            key = "setting-auto-purge"
        )
    }
    shorterTrash?.let { (days, doomed) ->
        val apply = {
            shorterTrash = null
            setTrashDays(days)
        }
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { shorterTrash = null },
            title = { Text(stringResource(R.string.trash_shorter_title)) },
            text = { Text(pluralStringResource(R.plurals.trash_shorter_about, doomed.size, doomed.size, days)) },
            confirmButton = {
                PaperButton(
                    destructive = true,
                    onClick = {
                        if (doomed.any { it.note.isLocked }) OwnerCheck.lowerProtection(activity) { apply() } else apply()
                    }
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                PaperButton(onClick = { shorterTrash = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    return { days ->
        val doomed = trashed.filter { it.isOlderThan(days) }
        if (doomed.isEmpty()) setTrashDays(days) else shorterTrash = days to doomed
    }
}

private fun NoteWithLines.isOlderThan(days: Int): Boolean =
    (note.deletedAt ?: return false) < System.currentTimeMillis() - days * DateUtils.DAY_IN_MILLIS
