// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar
import xyz.liecosys.papertabs.data.AppStorage

object NoteReminderScheduler {

    const val CHANNEL_ID = "note_reminders"
    const val EXTRA_REMINDER_NOTE_ID = "extra_reminder_note_id"
    const val EXTRA_DESTRUCT_NOTE_ID = "extra_destruct_note_id"
    const val ACTION_DESTRUCT_WARN = "xyz.liecosys.papertabs.ACTION_DESTRUCT_WARN"
    const val ACTION_DESTRUCT_NOW = "xyz.liecosys.papertabs.ACTION_DESTRUCT_NOW"

    const val REPEAT_DAILY = "DAILY"
    const val REPEAT_WEEKDAYS = "WEEKDAYS"
    const val REPEAT_WEEKLY = "WEEKLY"

    fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Note Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Offline local reminders and self-destruct alerts"
            enableVibration(true)
            enableLights(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun computeNextOccurrence(baseMs: Long, repeat: String?): Long? {
        if (repeat.isNullOrBlank()) return null
        val cal = Calendar.getInstance().apply { timeInMillis = baseMs }
        val now = System.currentTimeMillis()
        when (repeat) {
            REPEAT_DAILY -> {
                do {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                } while (cal.timeInMillis <= now)
                return cal.timeInMillis
            }
            REPEAT_WEEKDAYS -> {
                do {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    val dow = cal.get(Calendar.DAY_OF_WEEK)
                    val isWeekday = dow != Calendar.SATURDAY && dow != Calendar.SUNDAY
                } while (!isWeekday || cal.timeInMillis <= now)
                return cal.timeInMillis
            }
            REPEAT_WEEKLY -> {
                do {
                    cal.add(Calendar.WEEK_OF_YEAR, 1)
                } while (cal.timeInMillis <= now)
                return cal.timeInMillis
            }
            else -> return null
        }
    }

    fun scheduleReminder(context: Context, noteId: Long, triggerAtMs: Long) {
        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)
        val pendingIntent = buildReminderPendingIntent(appContext, noteId)
        scheduleExactOrIdle(appContext, triggerAtMs, pendingIntent)
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    private const val SNOOZE_KEY_PREFIX = "snooze_"

    private fun snoozePrefs(context: Context) =
        context.applicationContext.getSharedPreferences(AppStorage.SNOOZE_PREFS_NAME, Context.MODE_PRIVATE)

    fun removeSnoozeRecord(context: Context, noteId: Long) {
        snoozePrefs(context).edit().remove("$SNOOZE_KEY_PREFIX$noteId").apply()
    }

    fun pendingSnoozes(context: Context): Map<Long, Long> =
        snoozePrefs(context).all.mapNotNull { (key, value) ->
            val id = key.removePrefix(SNOOZE_KEY_PREFIX).toLongOrNull()
            val at = value as? Long
            if (key.startsWith(SNOOZE_KEY_PREFIX) && id != null && at != null) id to at else null
        }.toMap()

    fun scheduleSnoozeReminder(context: Context, noteId: Long, triggerAtMs: Long) {
        val appContext = context.applicationContext
        snoozePrefs(appContext).edit().putLong("$SNOOZE_KEY_PREFIX$noteId", triggerAtMs).apply()
        ensureNotificationChannel(appContext)
        val pendingIntent = buildSnoozePendingIntent(appContext, noteId)
        scheduleExactOrIdle(appContext, triggerAtMs, pendingIntent)
    }

    fun cancelSnoozeReminder(context: Context, noteId: Long) {
        val appContext = context.applicationContext
        removeSnoozeRecord(appContext, noteId)
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = buildSnoozePendingIntent(appContext, noteId)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    fun cancelReminder(context: Context, noteId: Long) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = buildReminderPendingIntent(appContext, noteId)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
        cancelSnoozeReminder(appContext, noteId)
    }

    fun scheduleDestruct(
        context: Context,
        noteId: Long,
        destructAtMs: Long,
        notifyMinutesBefore: Int?
    ) {
        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)
        cancelDestruct(appContext, noteId)

        val destructPi = buildDestructPendingIntent(appContext, noteId, ACTION_DESTRUCT_NOW)
        scheduleExactOrIdle(appContext, destructAtMs, destructPi)

        if (notifyMinutesBefore != null && notifyMinutesBefore > 0) {
            val warnAtMs = destructAtMs - notifyMinutesBefore * 60_000L
            if (warnAtMs > System.currentTimeMillis() + 5_000L) {
                val warnPi = buildDestructPendingIntent(appContext, noteId, ACTION_DESTRUCT_WARN)
                scheduleExactOrIdle(appContext, warnAtMs, warnPi)
            }
        }
    }

    fun cancelDestruct(context: Context, noteId: Long) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        listOf(ACTION_DESTRUCT_NOW, ACTION_DESTRUCT_WARN).forEach { action ->
            val pi = buildDestructPendingIntent(appContext, noteId, action)
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    private fun scheduleExactOrIdle(context: Context, triggerAtMs: Long, pendingIntent: PendingIntent) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(pendingIntent)
        val safeTriggerAt = triggerAtMs.coerceAtLeast(System.currentTimeMillis() + 1_000L)
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTriggerAt, pendingIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTriggerAt, pendingIntent)
        }
    }

    fun notificationIdFor(noteId: Long): Int =
        ((noteId xor (noteId ushr 32)).toInt()) and 0x3FFFFFFF

    fun destructWarnNotificationIdFor(noteId: Long): Int =
        notificationIdFor(noteId) + 100_000

    private fun buildSnoozePendingIntent(context: Context, noteId: Long): PendingIntent {
        val intent = Intent(context, NoteReminderReceiver::class.java).apply {
            putExtra(EXTRA_REMINDER_NOTE_ID, noteId)
            putExtra("extra_is_snooze", true)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationIdFor(noteId) + 400_000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildReminderPendingIntent(context: Context, noteId: Long): PendingIntent {
        val intent = Intent(context, NoteReminderReceiver::class.java).apply {
            putExtra(EXTRA_REMINDER_NOTE_ID, noteId)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationIdFor(noteId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildDestructPendingIntent(
        context: Context,
        noteId: Long,
        action: String
    ): PendingIntent {
        val intent = Intent(context, NoteDestructReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_DESTRUCT_NOTE_ID, noteId)
        }
        val offset = if (action == ACTION_DESTRUCT_NOW) 200_000 else 300_000
        return PendingIntent.getBroadcast(
            context,
            notificationIdFor(noteId) + offset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
