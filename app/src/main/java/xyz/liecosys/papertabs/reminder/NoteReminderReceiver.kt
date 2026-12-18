// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.PaperTabsApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.data.AppStorage

class NoteReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getLongExtra(NoteReminderScheduler.EXTRA_REMINDER_NOTE_ID, -1L)
        if (noteId <= 0L) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = appContext as? PaperTabsApp ?: return@launch
                val repository = app.repository
                val noteWithLines = repository.getNoteWithLines(noteId) ?: return@launch
                if (noteWithLines.note.deletedAt != null) return@launch

                val isSnooze = intent.getBooleanExtra("extra_is_snooze", false)
                if (isSnooze) {
                    NoteReminderScheduler.removeSnoozeRecord(appContext, noteId)
                }
                if (!isSnooze) {
                    val currentReminderAt = noteWithLines.note.reminderAt ?: System.currentTimeMillis()
                    val repeat = noteWithLines.note.reminderRepeat
                    val nextAt = NoteReminderScheduler.computeNextOccurrence(currentReminderAt, repeat)
                    if (nextAt != null) {
                        repository.setReminder(noteId, nextAt, repeat)
                    } else {
                        repository.clearReminderAfterFire(noteId)
                    }
                }

                val canNotify = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(
                        appContext,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                } else {
                    true
                }
                if (!canNotify) return@launch

                NoteReminderScheduler.ensureNotificationChannel(appContext)

                val isLocked = noteWithLines.note.isLocked
                val notificationPrefs = appContext
                    .getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)
                val hideLockedTitles = notificationPrefs.getBoolean("hide_locked_titles", false)
                val appLockEnabled = notificationPrefs.getBoolean("app_lock_enabled", false)
                val title = if (isLocked) {
                    if (hideLockedTitles) {
                        "Private Note"
                    } else {
                        noteWithLines.note.title.trim().ifEmpty { "Locked Note Reminder" }
                    }
                } else if (appLockEnabled) {
                    "PaperTabs Reminder"
                } else {
                    noteWithLines.note.title.trim().ifEmpty { "PaperTabs Reminder" }
                }
                val body = if (isLocked) {
                    "Unlock PaperTabs to view this private note"
                } else if (appLockEnabled) {
                    "Open PaperTabs to view this note"
                } else {
                    noteWithLines.sortedLines()
                        .mapNotNull { line ->
                            val clean = line.text.trim()
                            if (clean.isEmpty()) null
                            else if (line.isChecklist) {
                                val box = if (line.isChecked) "\u2611" else "\u2610"
                                "$box $clean"
                            } else clean
                        }
                        .take(4)
                        .joinToString("\n")
                        .ifEmpty { "Tap to open note" }
                }

                val notifId = NoteReminderScheduler.notificationIdFor(noteId)
                val openIntent = Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_NOTE_ID, noteId)
                }
                val contentIntent = PendingIntent.getActivity(
                    appContext,
                    notifId,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val snooze15Pi = buildActionPi(appContext, noteId, ReminderActionReceiver.ACTION_SNOOZE_15M, notifId, 1)
                val snooze1hPi = buildActionPi(appContext, noteId, ReminderActionReceiver.ACTION_SNOOZE_1H, notifId, 2)
                val donePi = buildActionPi(appContext, noteId, ReminderActionReceiver.ACTION_MARK_DONE, notifId, 3)

                val publicVersion = NotificationCompat.Builder(appContext, NoteReminderScheduler.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification_note)
                    .setContentTitle(if (isLocked && hideLockedTitles) "Private Note" else "PaperTabs Reminder")
                    .setContentText("Unlock device to view note reminder")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()

                val notification = NotificationCompat.Builder(appContext, NoteReminderScheduler.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification_note)
                    .setContentTitle(title)
                    .setContentText(body.lineSequence().firstOrNull() ?: body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(publicVersion)
                    .setAutoCancel(true)
                    .setContentIntent(contentIntent)
                    .addAction(0, "Snooze 15m", snooze15Pi)
                    .addAction(0, "Snooze 1h", snooze1hPi)
                    .addAction(0, "Done", donePi)
                    .build()

                val manager = appContext.getSystemService(NotificationManager::class.java)
                manager?.notify(notifId, notification)
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun buildActionPi(
        context: Context,
        noteId: Long,
        action: String,
        notifId: Int,
        slot: Int
    ): PendingIntent {
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            this.action = action
            putExtra(ReminderActionReceiver.EXTRA_NOTE_ID, noteId)
            putExtra(ReminderActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        return PendingIntent.getBroadcast(
            context,
            notifId * 10 + slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
