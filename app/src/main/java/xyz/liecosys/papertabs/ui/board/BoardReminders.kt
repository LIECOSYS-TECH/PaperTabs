// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.repository.ReminderCheck

private const val SNOOZE_MS = 60 * 60_000L

fun MainBoardViewModel.lastReminderCheck(): ReminderCheck? = repository.reminders.lastCheck()

fun MainBoardViewModel.finishReminder(note: NoteEntity) {
    change(BoardChange(), { nameOf(listOf(note.id)) }) { repository.finishReminder(note.id, note.reminderAt) }
}

fun MainBoardViewModel.snoozeReminder(note: NoteEntity) {
    val until = System.currentTimeMillis() + SNOOZE_MS
    change(BoardChange(), { nameOf(listOf(note.id)) }) { repository.snoozeReminder(note.id, until, note.reminderAt) }
}

fun MainBoardViewModel.cancelSnooze(note: NoteEntity) {
    change(BoardChange(), { nameOf(listOf(note.id)) }) { repository.cancelSnooze(note.id) }
}
