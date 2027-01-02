// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.Manifest
import android.content.Context
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.DrawingTooBig
import xyz.liecosys.papertabs.data.sketch.NewerDrawing
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.reminder.localTime
import xyz.liecosys.papertabs.ui.board.CurrentFolder
import xyz.liecosys.papertabs.ui.board.MoveToFolderSheet
import xyz.liecosys.papertabs.ui.board.NoteSharing
import xyz.liecosys.papertabs.ui.board.movedMessage
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.dateText
import xyz.liecosys.papertabs.ui.components.momentText
import xyz.liecosys.papertabs.ui.components.openNotificationSettings
import xyz.liecosys.papertabs.ui.components.putText
import xyz.liecosys.papertabs.ui.components.repeatText
import xyz.liecosys.papertabs.ui.pictures.AddPicture
import xyz.liecosys.papertabs.ui.pictures.PictureChoice
import xyz.liecosys.papertabs.ui.pictures.ShareDrawing
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.FirstLockWarning
import xyz.liecosys.papertabs.ui.security.ignoreCoveredTouches
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
internal fun NotePage.Sheets(folders: List<FolderEntity>, clipboard: Clipboard) {
    MoveSheet(folders)
    Questions()
    ShareSheets()
    AddSheets(clipboard)
    TimeSheets()
    if (showInfoDialog) Info(folders)
}

@Composable
private fun NotePage.MoveSheet(folders: List<FolderEntity>) {
    if (!showMoveSheet) return
    val before = uiState.folderId
    val say: (Boolean, String) -> Unit = { worked, message ->
        if (worked) {
            PaperSonarController.show(
                message = message,
                morphIcon = PaperIcons.MorphFolder,
                actionLabel = resources.getString(R.string.undo),
                onAction = { viewModel.moveToFolder(before) }
            )
        } else {
            didNotWork(R.string.move_failed)
        }
    }
    MoveToFolderSheet(
        folders = folders,
        current = CurrentFolder(before),
        onMove = { folderId, name ->
            showMoveSheet = false
            if (folderId != before) viewModel.moveToFolder(folderId) { say(it, movedMessage(resources, 1, folderId, name)) }
        },
        onMoveToNew = { name ->
            showMoveSheet = false
            viewModel.moveToNewFolder(name) { say(it, resources.getQuantityString(R.plurals.moved_notes, 1, 1, name)) }
        },
        onDismiss = { showMoveSheet = false }
    )
}

@Composable
private fun NotePage.Questions() {
    if (asksDiscard) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { asksDiscard = false },
            title = { Text(stringResource(R.string.voice_discard_title)) },
            text = { Text(stringResource(R.string.voice_discard_text)) },
            dismissButton = {
                PaperButton(destructive = true, onClick = {
                    asksDiscard = false
                    VoiceRecorder.discard()
                }) { Text(stringResource(R.string.voice_discard)) }
            },
            confirmButton = {
                PaperButton(onClick = { asksDiscard = false }) { Text(stringResource(R.string.voice_keep)) }
            }
        )
    }

    if (showDiscardDialog) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = ::staysHere,
            title = { Text(stringResource(R.string.discard_title)) },
            text = {
                Text(uiState.saveError?.let { stringResource(R.string.discard_body_failed, it) } ?: stringResource(R.string.discard_body))
            },
            dismissButton = {
                PaperButton(
                    destructive = true,
                    onClick = {
                        showDiscardDialog = false
                        discardEdits()
                    }
                ) { Text(stringResource(R.string.discard)) }
            },
            confirmButton = {
                PaperButton(
                    primary = true,
                    onClick = {
                        if (uiState.saveError == null) staysHere() else showDiscardDialog = false
                        if (uiState.saveError != null) handleBack() else unlockThen { viewModel.unlockAndSave() }
                    }
                ) { Text(stringResource(if (uiState.saveError != null) R.string.retry else R.string.unlock_to_save)) }
            }
        )
    }

    if (showLockWarning) {
        FirstLockWarning.Sheet(
            onBackUp = {
                showLockWarning = false
                backUp()
            },
            onLock = {
                showLockWarning = false
                lockNote()
            },
            onDismiss = { showLockWarning = false }
        )
    }

    if (asksDeleteForever) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { asksDeleteForever = false },
            title = { Text(stringResource(R.string.delete_unreadable_title)) },
            text = { Text(stringResource(R.string.delete_unreadable_about)) },
            dismissButton = { PaperButton(onClick = { asksDeleteForever = false }) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                PaperButton(destructive = true, modifier = Modifier.ignoreCoveredTouches(), onClick = {
                    asksDeleteForever = false
                    finish(viewModel.deleteNote())
                }) { Text(stringResource(R.string.delete_forever)) }
            }
        )
    }
}

@Composable
private fun NotePage.ShareSheets() {
    pictureChoice?.let { action ->
        PictureChoice(asksFormat, onDismiss = { pictureChoice = null }) { withPictures, format ->
            pictureChoice = null
            drawingsAs = format
            action(withPictures)
        }
    }

    sharedSketch?.let { shared ->
        val stored = shared.stored
        ShareDrawing(stored.sketch, shared.window, shared.isPicked, onDismiss = { sharedSketch = null }, onShareFile = { passphrase ->
            sharedSketch = null
            scope.launch {
                runCatching { NoteSharing.shareDrawingFile(context, stored, passphrase) }
                    .onFailure { if (it !is CancellationException) didNotWork(when (it) {
                        is DrawingTooBig -> R.string.drawing_too_big
                        is NewerDrawing -> R.string.drawing_newer_share
                        else -> R.string.share_failed
                    }) }
            }
        }) { format, look ->
            sharedSketch = null
            scope.launch {
                runCatching { NoteSharing.shareSketch(context, viewModel.pictures, stored.sketch, format, look) }
                    .onFailure { if (it !is CancellationException) didNotWork(R.string.share_failed) }
            }
        }
    }

    if (showLockedExportWarning) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = {
                showLockedExportWarning = false
                pendingExportAction = null
            },
            title = {
                Text(
                    text = stringResource(R.string.export_locked_question),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.export_locked_about),
                    style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.PrimaryInk)
                )
            },
            confirmButton = {
                PaperButton(primary = true,
                    onClick = {
                        val action = pendingExportAction
                        showLockedExportWarning = false
                        pendingExportAction = null
                        action?.invoke()
                    }
                ) {
                    Text(stringResource(R.string.export_anyway))
                }
            },
            dismissButton = {
                PaperButton(onClick = {
                    showLockedExportWarning = false
                    pendingExportAction = null
                }
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun NotePage.AddSheets(clipboard: Clipboard) {
    if (canUse) {
        AddPicture(
            showAddPicture,
            { showAddPicture = false },
            dropped,
            { dropped = null },
            { viewModel.openSketch(null, addingAt) },
            { record(null) },
            { uris -> viewModel.importAudio(context, uris, addingAt) }
        ) { uris, isFull, leftover ->
            viewModel.importPictures(context, uris, isFull, leftover, addingAt)
        }
    }

    linesController.tapped?.let { tapped ->
        LinkCard(
            span = tapped.span,
            noteTitle = fullState.value.title,
            onCopy = { text ->
                scope.launch { clipboard.putText(context, text) }
            },
            onDismiss = { linesController.tapped = null },
            onEdit = { linesController.editAt(tapped.key, tapped.span.end) },
            onRemind = { date ->
                suggestedMoment = date.at
                openReminderPicker()
            }
        )
    }
}

@Composable
private fun NotePage.TimeSheets() {
    val warningPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    if (showReminderDialog) {
        val at = uiState.reminderAt
        ReminderDialog(
            current = at?.let { ReminderPlan(it, uiState.reminderFirst ?: localTime(it, ZoneId.systemDefault()), uiState.reminderRepeat) },
            snoozeUntil = uiState.snoozeUntil?.takeIf { it > System.currentTimeMillis() },
            suggested = suggestedMoment,
            onSet = { plan ->
                showReminderDialog = false
                suggestedMoment = null
                viewModel.setReminder(plan) { worked ->
                    if (worked) {
                        feel(HapticFeedbackType.Confirm)
                        sayReminderSet(context, plan)
                    } else {
                        didNotWork(R.string.reminder_failed)
                    }
                }
            },
            onClear = {
                showReminderDialog = false
                viewModel.setReminder(null) { worked ->
                    if (worked) {
                        PaperSonarController.show(
                            message = resources.getString(R.string.reminder_cleared),
                            tone = SonarTone.NEUTRAL,
                            icon = PaperIcons.Bell
                        )
                    } else {
                        didNotWork(R.string.reminder_failed)
                    }
                }
            },
            onCancelSnooze = {
                viewModel.cancelSnooze { worked -> if (!worked) didNotWork(R.string.reminder_failed) }
            },
            onDismiss = {
                showReminderDialog = false
                suggestedMoment = null
            }
        )
    }

    if (showDestructDialog) {
        SelfDestructDialog(
            currentDestructAt = uiState.destructAt,
            currentNotifyMinutes = uiState.destructNotifyMinutes,
            onSelectDestruct = { destructAtMs, notifyMins ->
                showDestructDialog = false
                val before = uiState.destructAt
                val warningBefore = uiState.destructNotifyMinutes
                viewModel.setDestruct(destructAtMs, notifyMins) { worked ->
                    if (worked) {
                        if (notifyMins != null && !canNotify()) {
                            AppLockSession.beginBriefExit()
                            warningPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        PaperSonarController.show(
                            message = resources.getString(R.string.destruct_set, formatShortMoment(context, destructAtMs)),
                            tone = SonarTone.WARNING,
                            morphIcon = PaperIcons.MorphFuse,
                            actionLabel = resources.getString(R.string.undo),
                            onAction = {
                                viewModel.setDestruct(before, warningBefore) { undone ->
                                    if (!undone) didNotWork(R.string.destruct_failed)
                                }
                            }
                        )
                    } else {
                        didNotWork(R.string.destruct_failed)
                    }
                }
            },
            onClearDestruct = {
                showDestructDialog = false
                viewModel.setDestruct(null, null) { worked ->
                    if (worked) {
                        PaperSonarController.show(
                            message = resources.getString(R.string.timer_off),
                            tone = SonarTone.NEUTRAL,
                            morphIcon = PaperIcons.MorphFuse
                        )
                    } else {
                        didNotWork(R.string.destruct_failed)
                    }
                }
            },
            onDismiss = { showDestructDialog = false }
        )
    }
}

private fun sayReminderSet(context: Context, plan: ReminderPlan) {
    val isBlocked = !ReminderNotices.canShow(context, ReminderNotices.REMINDERS)
    val set = context.getString(R.string.reminder_set, momentText(context, plan.at))
    PaperSonarController.show(
        message = when {
            isBlocked -> context.getString(R.string.reminder_set_blocked)
            else -> listOfNotNull(set, repeatText(context, plan.repeat, plan.first)).joinToString(" · ")
        },
        tone = if (isBlocked) SonarTone.WARNING else SonarTone.SUCCESS,
        icon = PaperIcons.Bell,
        actionLabel = context.getString(R.string.turn_on).takeIf { isBlocked },
        onAction = { openNotificationSettings(context, ReminderNotices.REMINDERS) }.takeIf { isBlocked }
    )
}

@Composable
private fun NotePage.Info(folders: List<FolderEntity>) {
    val wordCount = remember(fullState.value.title, fullState.value.lines) {
        NoteCount.words(fullState.value.title, fullState.value.lines.map { it.text })
    }
    val charCount = remember(fullState.value.title, fullState.value.lines) {
        NoteCount.characters(fullState.value.title, fullState.value.lines.map { it.text })
    }
    NoteInfoDialog(
        createdAt = uiState.createdAt,
        updatedAt = uiState.updatedAt,
        folder = folders.firstOrNull { it.id == uiState.folderId }?.name,
        wordCount = wordCount,
        charCount = charCount,
        reminderAt = uiState.reminderAt,
        destructAt = uiState.destructAt,
        onDismiss = { showInfoDialog = false }
    )
}

@Composable
private fun NoteInfoDialog(
    createdAt: Long,
    updatedAt: Long,
    folder: String?,
    wordCount: Int,
    charCount: Int,
    reminderAt: Long?,
    destructAt: Long?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.note_info),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NoteInfoRow(
                    label = stringResource(R.string.created),
                    value = if (createdAt > 0L) fullMoment(context, createdAt) else stringResource(R.string.unknown_time)
                )
                NoteInfoRow(
                    label = stringResource(R.string.last_edited),
                    value = if (updatedAt > 0L) fullMoment(context, updatedAt) else stringResource(R.string.unknown_time)
                )
                NoteInfoRow(label = stringResource(R.string.folder), value = folder ?: stringResource(R.string.unfiled))
                NoteInfoRow(label = stringResource(R.string.words), value = wordCount.toString())
                NoteInfoRow(label = stringResource(R.string.characters), value = charCount.toString())
                NoteInfoRow(
                    label = stringResource(R.string.reminder),
                    value = if (reminderAt != null) fullMoment(context, reminderAt) else stringResource(R.string.none)
                )
                NoteInfoRow(
                    label = stringResource(R.string.self_destruct),
                    value = if (destructAt != null) fullMoment(context, destructAt) else stringResource(R.string.off)
                )
            }
        },
        confirmButton = {
            PaperButton(primary = true, onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

@Composable
private fun NoteInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

internal fun fullMoment(context: Context, at: Long): String =
    dateText(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)

internal class SharedSketch(val stored: StoredSketch, val window: Bounds?, val isPicked: Boolean)
