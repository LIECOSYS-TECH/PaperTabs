// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import xyz.liecosys.papertabs.PaperTabsApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NoteDestructReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getLongExtra(NoteReminderScheduler.EXTRA_DESTRUCT_NOTE_ID, -1L)
        val action = intent.action ?: return
        if (noteId <= 0L) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = appContext as? PaperTabsApp ?: return@launch
                val repo = app.repository
                when (action) {
                    NoteReminderScheduler.ACTION_DESTRUCT_WARN -> {
                        val note = repo.getNoteWithLines(noteId)?.note ?: return@launch
                        if (note.deletedAt == null) DestructWarning.show(appContext, note)
                    }
                    NoteReminderScheduler.ACTION_DESTRUCT_NOW -> {
                        repo.selfDestruct(noteId)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
