// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import xyz.liecosys.papertabs.PaperTabsApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_SNOOZE_15M = "xyz.liecosys.papertabs.ACTION_SNOOZE_15M"
        const val ACTION_SNOOZE_1H = "xyz.liecosys.papertabs.ACTION_SNOOZE_1H"
        const val ACTION_MARK_DONE = "xyz.liecosys.papertabs.ACTION_MARK_DONE"
        const val ACTION_KEEP_DESTRUCT = "xyz.liecosys.papertabs.ACTION_KEEP_DESTRUCT"
        const val EXTRA_NOTE_ID = "extra_action_note_id"
        const val EXTRA_NOTIF_ID = "extra_action_notif_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L)
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
        val action = intent.action ?: return
        if (noteId <= 0L) return

        val appContext = context.applicationContext
        if (notifId > 0) {
            appContext.getSystemService(NotificationManager::class.java)?.cancel(notifId)
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = appContext as? PaperTabsApp ?: return@launch
                val repo = app.repository
                when (action) {
                    ACTION_SNOOZE_15M -> {
                        NoteReminderScheduler.scheduleSnoozeReminder(
                            appContext,
                            noteId,
                            System.currentTimeMillis() + 15L * 60_000L
                        )
                    }
                    ACTION_SNOOZE_1H -> {
                        NoteReminderScheduler.scheduleSnoozeReminder(
                            appContext,
                            noteId,
                            System.currentTimeMillis() + 60L * 60_000L
                        )
                    }
                    ACTION_MARK_DONE -> {
                        NoteReminderScheduler.cancelSnoozeReminder(appContext, noteId)
                        val existing = repo.getNoteWithLines(noteId)?.note
                        if (existing?.reminderRepeat == null) {
                            repo.setReminder(noteId, null, null)
                        }
                    }
                    ACTION_KEEP_DESTRUCT -> {
                        repo.setDestruct(noteId, null, null)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
