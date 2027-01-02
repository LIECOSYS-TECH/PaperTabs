// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri

object NoteReminderScheduler {

    const val EXTRA_REMINDER_NOTE_ID = "extra_reminder_note_id"
    const val EXTRA_DESTRUCT_NOTE_ID = "extra_destruct_note_id"
    const val ACTION_REMINDER = "xyz.liecosys.papertabs.ACTION_REMINDER"
    const val ACTION_SNOOZE = "xyz.liecosys.papertabs.ACTION_SNOOZE"
    const val ACTION_DESTRUCT_WARN = "xyz.liecosys.papertabs.ACTION_DESTRUCT_WARN"
    const val ACTION_DESTRUCT_NOW = "xyz.liecosys.papertabs.ACTION_DESTRUCT_NOW"

    fun addressOf(noteId: Long, kind: String): Uri = Uri.parse("papertabs://note/$noteId/$kind")

    fun scheduleReminder(context: Context, noteId: Long, triggerAtMs: Long) =
        schedule(context, triggerAtMs, reminderAlarm(context, noteId))

    fun scheduleSnooze(context: Context, noteId: Long, triggerAtMs: Long) =
        schedule(context, triggerAtMs, snoozeAlarm(context, noteId))

    fun cancelReminder(context: Context, noteId: Long) {
        cancel(context, reminderAlarm(context, noteId))
        cancelSnooze(context, noteId)
    }

    fun cancelSnooze(context: Context, noteId: Long) = cancel(context, snoozeAlarm(context, noteId))

    fun scheduleDestruct(
        context: Context,
        noteId: Long,
        destructAtMs: Long,
        notifyMinutesBefore: Int?,
        warnNowIfLate: Boolean = false
    ) {
        cancelDestruct(context, noteId)
        schedule(context, destructAtMs, destructAlarm(context, noteId, ACTION_DESTRUCT_NOW))
        if (notifyMinutesBefore == null || notifyMinutesBefore <= 0) return
        val warnAtMs = destructAtMs - notifyMinutesBefore * 60_000L
        if (warnNowIfLate || warnAtMs > System.currentTimeMillis() + 5_000L) {
            schedule(context, warnAtMs, destructAlarm(context, noteId, ACTION_DESTRUCT_WARN))
        }
    }

    fun cancelDestruct(context: Context, noteId: Long) =
        listOf(ACTION_DESTRUCT_NOW, ACTION_DESTRUCT_WARN).forEach { cancel(context, destructAlarm(context, noteId, it)) }

    internal fun cancel(context: Context, alarm: PendingIntent) {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarm)
        alarm.cancel()
    }

    fun isExact(context: Context): Boolean =
        context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() != false

    private fun schedule(context: Context, triggerAtMs: Long, alarm: PendingIntent) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val at = triggerAtMs.coerceAtLeast(System.currentTimeMillis() + 1_000L)
        if (manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        }
    }

    internal fun reminderAlarm(context: Context, noteId: Long) =
        alarm(context, NoteReminderReceiver::class.java, ACTION_REMINDER, noteId, "reminder", EXTRA_REMINDER_NOTE_ID)

    internal fun snoozeAlarm(context: Context, noteId: Long) =
        alarm(context, NoteReminderReceiver::class.java, ACTION_SNOOZE, noteId, "snooze", EXTRA_REMINDER_NOTE_ID)

    internal fun destructAlarm(context: Context, noteId: Long, action: String) =
        alarm(context, NoteDestructReceiver::class.java, action, noteId, "destruct", EXTRA_DESTRUCT_NOTE_ID)

    private fun alarm(
        context: Context,
        receiver: Class<out BroadcastReceiver>,
        action: String,
        noteId: Long,
        kind: String,
        idExtra: String
    ): PendingIntent = PendingIntent.getBroadcast(
        context.applicationContext,
        0,
        Intent(action, addressOf(noteId, kind), context.applicationContext, receiver).putExtra(idExtra, noteId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
