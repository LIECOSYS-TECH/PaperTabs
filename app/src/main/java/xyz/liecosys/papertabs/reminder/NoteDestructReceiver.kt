// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.selfDestruct

class NoteDestructReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getLongExtra(NoteReminderScheduler.EXTRA_DESTRUCT_NOTE_ID, -1L)
        if (noteId <= 0L) return
        when (intent.action) {
            NoteReminderScheduler.ACTION_DESTRUCT_WARN -> work(context) { app, repository ->
                val note = repository.getNoteWithLines(noteId)?.note
                if (note != null && note.deletedAt == null) DestructWarning.show(app, note)
            }
            NoteReminderScheduler.ACTION_DESTRUCT_NOW -> work(context) { _, repository ->
                repository.selfDestruct(noteId, System.currentTimeMillis() + ReminderAlert.EARLY_MS)
            }
        }
    }
}
