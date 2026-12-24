// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RemindersOverviewDialog(
    notes: List<NoteWithLines>,
    onOpenNote: (NoteWithLines) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val now = remember { System.currentTimeMillis() }
    val hideLocked by FontStyleStore.hideLockedTitles.collectAsStateWithLifecycle()
    val is24 = DateFormat.is24HourFormat(context)
    val fmt = remember(is24) {
        SimpleDateFormat(if (is24) "MMM d, HH:mm" else "MMM d, h:mm a", Locale.getDefault())
    }

    val scheduled = remember(notes) {
        notes.filter { it.note.reminderAt != null || it.note.destructAt != null }
            .sortedBy { it.note.reminderAt ?: it.note.destructAt ?: Long.MAX_VALUE }
    }
    val overdue = remember(scheduled, now) {
        scheduled.filter { (it.note.reminderAt ?: Long.MAX_VALUE) <= now }
    }
    val upcoming = remember(scheduled, now) {
        scheduled.filter { (it.note.reminderAt ?: Long.MAX_VALUE) > now }
    }

    PaperAlertDialog(
        shape = RoundedCornerShape(24.dp),
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        containerColor = PaperPalette.BoardCanvas,
        title = {
            Text(
                text = "Reminders & Timers",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    color = PaperPalette.PrimaryInk
                )
            )
        },
        text = {
            if (scheduled.isEmpty()) {
                Text(
                    text = "No active reminders or self-destruct timers.",
                    fontSize = 14.sp,
                    color = PaperPalette.MutedOliveTaupe
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (overdue.isNotEmpty()) {
                        Text(
                            text = "Overdue (${overdue.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PaperPalette.DeleteIconTint
                        )
                        overdue.forEach { item ->
                            ReminderOverviewRow(
                                item = item,
                                isOverdue = true,
                                hideLocked = hideLocked,
                                fmt = fmt,
                                onClick = {
                                    onDismiss()
                                    onOpenNote(item)
                                }
                            )
                        }
                    }
                    if (upcoming.isNotEmpty()) {
                        Text(
                            text = "Upcoming (${upcoming.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PaperPalette.ChecklistActiveTint,
                            modifier = Modifier.padding(top = if (overdue.isNotEmpty()) 6.dp else 0.dp)
                        )
                        upcoming.forEach { item ->
                            ReminderOverviewRow(
                                item = item,
                                isOverdue = false,
                                hideLocked = hideLocked,
                                fmt = fmt,
                                onClick = {
                                    onDismiss()
                                    onOpenNote(item)
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            PaperButton(primary = true, onClick = onDismiss) {
                Text("Close", color = PaperPalette.PrimaryInk)
            }
        }
    )
}

@Composable
private fun ReminderOverviewRow(
    item: NoteWithLines,
    isOverdue: Boolean,
    hideLocked: Boolean,
    fmt: SimpleDateFormat,
    onClick: () -> Unit
) {
    val displayTitle = when {
        item.note.isLocked && hideLocked -> "Private Note"
        item.note.title.isNotBlank() -> item.note.title.trim()
        item.note.isLocked -> "Locked Note"
        else -> item.sortedLines().firstOrNull { it.text.isNotBlank() }?.text ?: "Untitled Note"
    }
    val timeLabel = buildString {
        item.note.reminderAt?.let {
            append(if (isOverdue) "Overdue · " else "")
            append(fmt.format(Date(it)))
        }
        item.note.destructAt?.let {
            if (isNotEmpty()) append(" · ")
            append("⏳ ").append(fmt.format(Date(it)))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PaperPalette.colorFromHex(item.note.colorHex))
            .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
            .paperPress(pressScale = 0.97f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = PaperPalette.PrimaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = timeLabel,
                fontSize = 12.sp,
                color = if (isOverdue) PaperPalette.DeleteIconTint else PaperPalette.MutedOliveTaupe
            )
        }
    }
}
