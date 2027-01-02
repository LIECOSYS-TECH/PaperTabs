// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.reminder.ReminderAlert
import xyz.liecosys.papertabs.ui.components.LastTap
import xyz.liecosys.papertabs.ui.components.LocalPaperSheets
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.daysUntil
import xyz.liecosys.papertabs.ui.components.momentText
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.rememberNow
import xyz.liecosys.papertabs.ui.components.untilText
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

internal enum class ReminderGroup(val label: Int) {
    Overdue(R.string.group_overdue),
    Today(R.string.group_today),
    Tomorrow(R.string.group_tomorrow),
    Later(R.string.group_later)
}

internal fun NoteEntity.nextMoment(now: Long): Long? {
    val reminder = if (isSnoozed(now)) snoozeUntil else reminderAt
    return listOfNotNull(reminder, destructAt).minOrNull()
}

internal fun groupReminders(notes: List<NoteWithLines>, now: Long): Map<ReminderGroup, List<NoteWithLines>> =
    notes.mapNotNull { item -> item.note.nextMoment(now)?.let { item to it } }
        .sortedBy { it.second }
        .groupBy({ (item, at) ->
            when {
                item.note.isOverdue(now) -> ReminderGroup.Overdue
                daysUntil(at, now) <= 0L -> ReminderGroup.Today
                daysUntil(at, now) == 1L -> ReminderGroup.Tomorrow
                else -> ReminderGroup.Later
            }
        }, { it.first })
        .toSortedMap()

@Composable
fun RemindersOverviewDialog(
    notes: List<NoteWithLines>,
    onOpenNote: (NoteWithLines, Rect?) -> Unit,
    onDone: (NoteEntity) -> Unit,
    onSnooze: (NoteEntity) -> Unit,
    onCancelSnooze: (NoteEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sheets = LocalPaperSheets.current
    val now = rememberNow()
    val hideLocked by AppSettings.hideLockedTitles.collectAsStateWithLifecycle()
    val groups = groupReminders(notes, now)

    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        containerColor = PaperPalette.BoardCanvas,
        title = {
            Text(
                text = stringResource(R.string.reminders_and_timers),
                style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.PrimaryInk)
            )
        },
        text = {
            if (groups.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_reminders),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PaperPalette.MutedOliveTaupe
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groups.forEach { (group, items) ->
                        val isOverdue = group == ReminderGroup.Overdue
                        Text(
                            text = stringResource(R.string.group_count, stringResource(group.label), items.size),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isOverdue) PaperPalette.DeleteIconTint else PaperPalette.MutedOliveTaupe
                        )
                        items.forEach { item ->
                            ReminderRow(
                                item = item,
                                now = now,
                                hideLocked = hideLocked,
                                onClick = {
                                    val row = LastTap.take()?.source?.place?.takeIf { it.isAttached }?.boundsInRoot()
                                    sheets?.fadeOutNext()
                                    onDismiss()
                                    onOpenNote(item, row)
                                },
                                onDone = { onDone(item.note) },
                                onSnooze = { onSnooze(item.note) },
                                onCancelSnooze = { onCancelSnooze(item.note) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            PaperButton(primary = true, onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderRow(
    item: NoteWithLines,
    now: Long,
    hideLocked: Boolean,
    onClick: () -> Unit,
    onDone: () -> Unit,
    onSnooze: () -> Unit,
    onCancelSnooze: () -> Unit
) {
    val context = LocalContext.current
    val note = item.note
    val title = when {
        note.isLocked && (hideLocked || note.title.isBlank()) -> stringResource(R.string.private_note)
        note.title.isNotBlank() -> note.title.trim()
        else -> item.sortedLines().firstOrNull { it.text.isNotBlank() }?.text ?: stringResource(R.string.untitled_note)
    }
    val isOverdue = note.isOverdue(now)
    val isSnoozed = note.isSnoozed(now)
    val times = if (note.isLocked && hideLocked) emptyList() else listOfNotNull(
        note.snoozeUntil?.takeIf { isSnoozed }?.let { stringResource(R.string.snoozed_until, untilText(context, it)) }
            ?: note.reminderAt?.let {
                stringResource(if (isOverdue) R.string.reminder_since else R.string.reminder_at, momentText(context, it))
            },
        note.destructAt?.let { stringResource(R.string.self_destructs, momentText(context, it)) }
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .background(PaperPalette.colorFromHex(note.colorHex))
            .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(PaperTokens.CornerMedium))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.written(),
            color = PaperPalette.PrimaryInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        times.forEach { time ->
            Text(
                text = time,
                style = MaterialTheme.typography.bodySmall,
                color = if (isOverdue) PaperPalette.DeleteIconTint else PaperPalette.MutedOliveTaupe
            )
        }
        if (isOverdue || isSnoozed) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp)
            ) {
                if (isOverdue) {
                    PaperButton(onClick = onDone) { Text(stringResource(ReminderAlert.doneWord(note.reminderRepeat))) }
                    PaperButton(onClick = onSnooze) { Text(stringResource(R.string.snooze_1h)) }
                } else {
                    PaperButton(onClick = onCancelSnooze) { Text(stringResource(R.string.cancel_snooze)) }
                }
            }
        }
    }
}
