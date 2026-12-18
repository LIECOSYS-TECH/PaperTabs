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
                val noteWithLines = repo.getNoteWithLines(noteId) ?: return@launch
                when (action) {
                    NoteReminderScheduler.ACTION_DESTRUCT_WARN -> {
                        if (noteWithLines.note.deletedAt != null) return@launch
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

                        val notifId = NoteReminderScheduler.destructWarnNotificationIdFor(noteId)
                        val notificationPrefs = appContext
                            .getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)
                        val hideLockedTitles = notificationPrefs.getBoolean("hide_locked_titles", false)
                        val appLockEnabled = notificationPrefs.getBoolean("app_lock_enabled", false)
                        val title = if (noteWithLines.note.isLocked) {
                            if (hideLockedTitles) "Private Note" else "Locked note expires soon"
                        } else if (appLockEnabled) {
                            "A note expires soon"
                        } else {
                            val name = noteWithLines.note.title.trim().ifEmpty { "PaperTab" }
                            "\"$name\" expires soon"
                        }
                        val mins = noteWithLines.note.destructNotifyMinutes ?: 60
                        val timeText = when {
                            mins >= 1440 -> "${mins / 1440}d"
                            mins >= 60 -> "${mins / 60}h"
                            else -> "${mins}m"
                        }

                        val openIntent = Intent(appContext, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(MainActivity.EXTRA_NOTE_ID, noteId)
                        }
                        val openPi = PendingIntent.getActivity(
                            appContext,
                            notifId,
                            openIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )

                        val keepIntent = Intent(appContext, ReminderActionReceiver::class.java).apply {
                            this.action = ReminderActionReceiver.ACTION_KEEP_DESTRUCT
                            putExtra(ReminderActionReceiver.EXTRA_NOTE_ID, noteId)
                            putExtra(ReminderActionReceiver.EXTRA_NOTIF_ID, notifId)
                        }
                        val keepPi = PendingIntent.getBroadcast(
                            appContext,
                            notifId + 1,
                            keepIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )

                        val notification = NotificationCompat.Builder(appContext, NoteReminderScheduler.CHANNEL_ID)
                            .setSmallIcon(R.drawable.ic_notification_note)
                            .setContentTitle(title)
                            .setContentText("Scheduled to self-destruct in $timeText. Tap Keep Note to cancel.")
                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                            .setAutoCancel(true)
                            .setContentIntent(openPi)
                            .addAction(0, "Keep Note", keepPi)
                            .build()

                        appContext.getSystemService(NotificationManager::class.java)
                            ?.notify(notifId, notification)
                    }
                    NoteReminderScheduler.ACTION_DESTRUCT_NOW -> {
                        val nm = appContext.getSystemService(NotificationManager::class.java)
                        nm?.cancel(NoteReminderScheduler.destructWarnNotificationIdFor(noteId))
                        nm?.cancel(NoteReminderScheduler.notificationIdFor(noteId))
                        repo.permanentlyDelete(noteId)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
