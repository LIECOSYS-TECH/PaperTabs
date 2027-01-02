// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.local.DamagedNoteException
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.getNotesWithTimer
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

internal object AlarmMigration {
    private const val KEY_VERSION = "alarm_schema_version"
    private const val VERSION = 1
    private const val SNOOZE_PREFIX = "snooze_"
    private const val WARN_NOTICE = 100_000
    private const val DESTRUCT_NOW = 200_000
    private const val DESTRUCT_WARN = 300_000
    private const val SNOOZE = 400_000

    suspend fun run(context: Context, dao: NoteDao, repository: NoteRepository) {
        val prefs = AppStorage.settings(context)
        if (prefs.getInt(KEY_VERSION, 0) >= VERSION) return
        val snoozes = oldSnoozes(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val shown = manager.activeNotifications.filter { it.tag == null }.map { it.id }.toSet()
        val ids = dao.getAllNoteIdsOnce().toSet() + snoozes.keys
        ids.forEach { cancelOldAlarms(context, it) }
        ids.forEach { id ->
            manager.cancel(oldId(id))
            manager.cancel(oldId(id) + WARN_NOTICE)
        }
        snoozes.forEach { (id, until) ->
            val note = dao.getNote(id) ?: return@forEach
            try {
                if (note.reminderAt == null) dao.setReminderMoment(id, until)
                dao.setSnooze(id, until, System.currentTimeMillis())
            } catch (_: DamagedNoteException) {
                return@forEach
            }
        }
        repository.getNotesWithTimer()
            .filter { oldId(it.id) + WARN_NOTICE in shown }
            .forEach { DestructWarning.show(context, it) }
        PaperNoteWidgetUpdater.updateAll(context)
        context.deleteSharedPreferences(AppStorage.OLD_SNOOZE_PREFS_NAME)
        prefs.edit(commit = true) { putInt(KEY_VERSION, VERSION) }
    }

    private fun oldSnoozes(context: Context): Map<Long, Long> =
        context.getSharedPreferences(AppStorage.OLD_SNOOZE_PREFS_NAME, Context.MODE_PRIVATE).all
            .mapNotNull { (key, value) ->
                val id = key.removePrefix(SNOOZE_PREFIX).toLongOrNull() ?: return@mapNotNull null
                (value as? Long)?.let { id to it }
            }.toMap()

    private fun oldId(noteId: Long): Int = (noteId xor (noteId ushr 32)).toInt() and 0x3FFFFFFF

    private fun cancelOldAlarms(context: Context, noteId: Long) {
        val id = oldId(noteId)
        cancelOld(context, NoteReminderReceiver::class.java, null, id)
        cancelOld(context, NoteReminderReceiver::class.java, null, id + SNOOZE)
        cancelOld(context, NoteDestructReceiver::class.java, NoteReminderScheduler.ACTION_DESTRUCT_NOW, id + DESTRUCT_NOW)
        cancelOld(context, NoteDestructReceiver::class.java, NoteReminderScheduler.ACTION_DESTRUCT_WARN, id + DESTRUCT_WARN)
    }

    private fun cancelOld(context: Context, receiver: Class<out BroadcastReceiver>, action: String?, code: Int) {
        val old = PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, receiver).setAction(action),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        NoteReminderScheduler.cancel(context, old)
    }
}
