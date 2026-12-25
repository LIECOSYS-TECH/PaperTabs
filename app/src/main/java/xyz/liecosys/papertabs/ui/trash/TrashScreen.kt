// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.trash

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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.concurrent.TimeUnit
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.momentText
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperButtonSurface
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.security.ignoreCoveredTouches
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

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
    val elapsed = TimeUnit.MILLISECONDS.toDays((now - deletedAt).coerceAtLeast(0L)).toInt()
    return TrashLeaves.InDays((retentionDays - elapsed).coerceAtLeast(0))
}

@Composable
fun TrashScreen(
    viewModel: MainBoardViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val hideLockedTitles by FontStyleStore.hideLockedTitles.collectAsStateWithLifecycle()
    val trashRetentionDays by FontStyleStore.trashRetentionDays.collectAsStateWithLifecycle()
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var pendingDeleteNote by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PaperPalette.BoardCanvas)
            .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .paperPageWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .paperPress(pressScale = 0.92f, onClick = onNavigateBack)
                    .clip(CircleShape)
                    .paperButtonSurface()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MorphIcon(
                    icon = PaperIcons.MorphBackArrow,
                    contentDescription = "Back",
                    tint = PaperPalette.PrimaryInk,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Recently Deleted",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = PaperPalette.PrimaryInk
                    )
                )
            }

            if (uiState.trashedNotes.isNotEmpty()) {
                PaperButton(onClick = { showEmptyTrashConfirm = true }
                ) {
                    Text(
                        text = "Empty",
                        color = PaperPalette.DeleteIconTint,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (uiState.trashedNotes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Trash is empty",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = PaperPalette.MutedOliveTaupe
                        )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Deleted notes are kept for $trashRetentionDays days",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = PaperPalette.EmptyNoteInk
                        )
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 16.dp,
                    end = 16.dp,
                    bottom = 16.dp + screenInsets().asPaddingValues().calculateBottomPadding()
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = uiState.trashedNotes,
                    key = { it.note.id },
                    contentType = { "trash_item" }
                ) { item ->
                    val cardColor = PaperPalette.colorFromHex(item.note.colorHex)
                    val isLocked = item.note.isLocked
                    val title = if (isLocked && hideLockedTitles) {
                        "Private Note"
                    } else {
                        item.note.title.trim()
                    }
                    val preview = remember(item, isLocked) {
                        if (isLocked) {
                            "Locked note · verify to restore or delete"
                        } else {
                            item.sortedLines().firstOrNull { it.text.isNotBlank() }?.text.orEmpty()
                        }
                    }
                    val now = System.currentTimeMillis()
                    val leaves = trashLeaves(item.note, trashRetentionDays, now)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                            .background(cardColor)
                            .paperBorder(1.dp, PaperPalette.edgeOf(cardColor), RoundedCornerShape(PaperTokens.CornerMedium))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (title.isNotEmpty()) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PaperPalette.PrimaryInk
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (preview.isNotEmpty()) {
                                Text(
                                    text = preview,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.sp,
                                        color = PaperPalette.PrimaryInk
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (title.isEmpty()) {
                                Text(
                                    text = "Empty note",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.sp,
                                        fontStyle = FontStyle.Italic,
                                        color = PaperPalette.EmptyNoteInk
                                    )
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = when {
                                    leaves is TrashLeaves.SelfDestructs -> stringResource(R.string.self_destructs, momentText(context, leaves.at))
                                    leaves is TrashLeaves.InDays && leaves.days > 0 -> stringResource(R.string.deletes_in_days, leaves.days)
                                    else -> stringResource(R.string.deletes_today)
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .paperPress(pressScale = 0.88f) {
                                    val doRestore = {
                                        viewModel.restoreFromTrash(item.note.id)
                                        PaperSonarController.show(
                                            message = "Note restored",
                                            tone = SonarTone.SUCCESS,
                                            icon = PaperIcons.RestoreArrow
                                        )
                                    }
                                    if (isLocked) {
                                        val activity = context as? FragmentActivity
                                        if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                            BiometricHelper.authenticate(
                                                activity = activity,
                                                title = "Restore Locked Note",
                                                subtitle = "Verify your identity to restore this note",
                                                onSuccess = doRestore,
                                                onError = { msg ->
                                                    PaperSonarController.show(message = msg, tone = SonarTone.WARNING)
                                                }
                                            )
                                        } else {
                                            PaperSonarController.show(
                                                message = "Set a device screen lock to restore locked notes",
                                                tone = SonarTone.WARNING
                                            )
                                        }
                                    } else {
                                        doRestore()
                                    }
                                }
                                .clip(CircleShape)
                                .background(PaperPalette.ChecklistActiveBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = PaperIcons.RestoreArrow,
                                contentDescription = "Restore",
                                tint = PaperPalette.ChecklistActiveTint,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .paperPress(pressScale = 0.88f) {
                                    pendingDeleteNote = item.note.id to isLocked
                                }
                                .clip(CircleShape)
                                .background(PaperPalette.DeleteIconBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = PaperIcons.TrashOutline,
                                contentDescription = "Delete forever",
                                tint = PaperPalette.DeleteIconTint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEmptyTrashConfirm) {
        val anyLockedInTrash = uiState.trashedNotes.any { it.note.isLocked }
        PaperAlertDialog(
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { showEmptyTrashConfirm = false },
            containerColor = PaperPalette.BoardCanvas,
            title = {
                Text("Empty Trash?", color = PaperPalette.PrimaryInk)
            },
            text = {
                Text(
                    "Permanently delete all ${uiState.trashedNotes.size} note${if (uiState.trashedNotes.size == 1) "" else "s"} in Trash? This cannot be undone.",
                    color = PaperPalette.MutedOliveTaupe
                )
            },
            confirmButton = {
                PaperButton(primary = true,
                    modifier = Modifier.ignoreCoveredTouches(),
                    onClick = {
                        showEmptyTrashConfirm = false
                        val doEmpty = {
                            viewModel.emptyTrash()
                            PaperSonarController.show(
                                message = "Trash emptied",
                                tone = SonarTone.DESTRUCTIVE,
                                morphIcon = PaperIcons.MorphTrashOpen
                            )
                        }
                        if (anyLockedInTrash) {
                            val activity = context as? FragmentActivity
                            if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                BiometricHelper.authenticate(
                                    activity = activity,
                                    title = "Empty Trash",
                                    subtitle = "Verify your identity to permanently delete locked notes",
                                    onSuccess = doEmpty,
                                    onError = { msg ->
                                        PaperSonarController.show(message = msg, tone = SonarTone.WARNING)
                                    }
                                )
                            } else {
                                PaperSonarController.show(
                                    message = "Set a device screen lock to delete locked notes",
                                    tone = SonarTone.WARNING
                                )
                            }
                        } else {
                            doEmpty()
                        }
                    }
                ) {
                    Text("Empty Trash", color = PaperPalette.DeleteIconTint, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                PaperButton(onClick = { showEmptyTrashConfirm = false }) {
                    Text("Cancel", color = PaperPalette.PrimaryInk)
                }
            }
        )
    }

    pendingDeleteNote?.let { (targetId, isLockedTarget) ->
        PaperAlertDialog(
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { pendingDeleteNote = null },
            containerColor = PaperPalette.BoardCanvas,
            title = {
                Text("Delete Forever?", color = PaperPalette.PrimaryInk)
            },
            text = {
                Text(
                    "This note will be permanently deleted and cannot be recovered.",
                    color = PaperPalette.MutedOliveTaupe
                )
            },
            confirmButton = {
                PaperButton(primary = true,
                    modifier = Modifier.ignoreCoveredTouches(),
                    onClick = {
                        pendingDeleteNote = null
                        val doDelete = {
                            viewModel.permanentlyDelete(targetId)
                            PaperSonarController.show(
                                message = "Deleted forever",
                                tone = SonarTone.DESTRUCTIVE,
                                morphIcon = PaperIcons.MorphTrashOpen
                            )
                        }
                        if (isLockedTarget) {
                            val activity = context as? FragmentActivity
                            if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                BiometricHelper.authenticate(
                                    activity = activity,
                                    title = "Delete Locked Note",
                                    subtitle = "Verify your identity to permanently delete this note",
                                    onSuccess = doDelete,
                                    onError = { msg ->
                                        PaperSonarController.show(message = msg, tone = SonarTone.WARNING)
                                    }
                                )
                            } else {
                                PaperSonarController.show(
                                    message = "Set a device screen lock to delete locked notes",
                                    tone = SonarTone.WARNING
                                )
                            }
                        } else {
                            doDelete()
                        }
                    }
                ) {
                    Text("Delete Forever", color = PaperPalette.DeleteIconTint, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                PaperButton(onClick = { pendingDeleteNote = null }) {
                    Text("Cancel", color = PaperPalette.PrimaryInk)
                }
            }
        )
    }
}
