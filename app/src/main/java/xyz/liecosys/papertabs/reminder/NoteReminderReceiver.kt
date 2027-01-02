// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class NoteReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getLongExtra(NoteReminderScheduler.EXTRA_REMINDER_NOTE_ID, -1L)
        val isSnooze = when (intent.action) {
            NoteReminderScheduler.ACTION_REMINDER -> false
            NoteReminderScheduler.ACTION_SNOOZE -> true
            else -> return
        }
        if (noteId <= 0L) return
        work(context) { app, repository -> ReminderAlert.fire(app, repository, noteId, isSnooze) }
    }
}
