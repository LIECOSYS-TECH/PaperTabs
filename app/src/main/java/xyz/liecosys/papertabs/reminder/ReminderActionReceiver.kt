// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.repository.keepNote

class ReminderActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_SNOOZE_15M = "xyz.liecosys.papertabs.ACTION_SNOOZE_15M"
        const val ACTION_SNOOZE_1H = "xyz.liecosys.papertabs.ACTION_SNOOZE_1H"
        const val ACTION_MARK_DONE = "xyz.liecosys.papertabs.ACTION_MARK_DONE"
        const val ACTION_KEEP_DESTRUCT = "xyz.liecosys.papertabs.ACTION_KEEP_DESTRUCT"
        const val ACTION_TICK = "xyz.liecosys.papertabs.ACTION_TICK"
        const val ACTION_STOP_KEEPING = "xyz.liecosys.papertabs.ACTION_STOP_KEEPING"
        const val EXTRA_LINE_ID = "extra_action_line_id"
        const val EXTRA_NOTE_ID = "extra_action_note_id"
        const val EXTRA_TIME = "extra_action_time"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L)
        if (noteId <= 0L) return
        val time = intent.getLongExtra(EXTRA_TIME, 0L).takeIf { it > 0L }
        when (intent.action) {
            ACTION_SNOOZE_15M -> snooze(context, noteId, time, 15)
            ACTION_SNOOZE_1H -> snooze(context, noteId, time, 60)
            ACTION_MARK_DONE -> work(context) { app, repository ->
                repository.finishReminder(noteId, time)
                ReminderNotices.cancelReminder(app, noteId)
            }
            ACTION_TICK -> work(context) { app, repository ->
                repository.setLineChecked(noteId, intent.getLongExtra(EXTRA_LINE_ID, -1L), isChecked = true)
                KeptLists.refresh(app as PaperTabsApp)
            }
            ACTION_STOP_KEEPING -> work(context) { app, _ -> KeptLists.stop(app, noteId) }
            ACTION_KEEP_DESTRUCT -> work(context) { app, repository ->
                repository.keepNote(noteId, time)
                ReminderNotices.cancelDestruct(app, noteId)
            }
        }
    }

    private fun snooze(context: Context, noteId: Long, time: Long?, minutes: Int) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        work(context) { app, repository ->
            repository.snoozeReminder(noteId, until, time)
            ReminderNotices.cancelReminder(app, noteId)
        }
    }
}
