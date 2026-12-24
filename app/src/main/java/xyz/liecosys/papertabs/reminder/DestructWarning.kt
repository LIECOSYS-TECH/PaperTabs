// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

object DestructWarning {
    private const val KEY_REBUILT = "destruct_warnings_ask_to_unlock"

    fun show(context: Context, note: NoteEntity) {
        val canNotify = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!canNotify) return
        NoteReminderScheduler.ensureNotificationChannel(context)
        FontStyleStore.init(context)

        val id = NoteReminderScheduler.destructWarnNotificationIdFor(note.id)
        val title = when {
            note.isLocked && FontStyleStore.hideLockedTitles.value -> "Private Note"
            note.isLocked -> "Locked note expires soon"
            FontStyleStore.appLockEnabled.value -> "A note expires soon"
            else -> "\"${note.title.trim().ifEmpty { "PaperTab" }}\" expires soon"
        }
        val destructAt = note.destructAt ?: return
        val dateFlag = if (DateUtils.isToday(destructAt)) 0 else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL
        val moment = DateUtils.formatDateTime(context, destructAt, DateUtils.FORMAT_SHOW_TIME or dateFlag)
        val notification = NotificationCompat.Builder(context, NoteReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_note)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.destruct_warning_text, moment))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setLocalOnly(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(openApp(context, id, MainActivity.EXTRA_NOTE_ID, note.id))
            .addAction(
                NotificationCompat.Action.Builder(0, "Keep Note", keepNote(context, id, note))
                    .setAuthenticationRequired(true)
                    .build()
            )
            .build()
        context.getSystemService(NotificationManager::class.java)?.notify(id, notification)
    }

    private fun keepNote(context: Context, id: Int, note: NoteEntity): PendingIntent {
        if (note.isLocked) return openApp(context, id + 1, MainActivity.EXTRA_KEEP_NOTE_ID, note.id)
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = ReminderActionReceiver.ACTION_KEEP_DESTRUCT
            putExtra(ReminderActionReceiver.EXTRA_NOTE_ID, note.id)
            putExtra(ReminderActionReceiver.EXTRA_NOTIF_ID, id)
        }
        return PendingIntent.getBroadcast(
            context,
            id + 1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openApp(context: Context, requestCode: Int, extra: String, noteId: Long): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(extra, noteId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    suspend fun rebuildShownOnce(context: Context, repository: NoteRepository) {
        val prefs = context.getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_REBUILT, false)) return
        val shown = context.getSystemService(NotificationManager::class.java)
            ?.activeNotifications.orEmpty().map { it.id }.toSet()
        if (shown.isNotEmpty()) {
            repository.getNotesWithTimer()
                .filter { NoteReminderScheduler.destructWarnNotificationIdFor(it.id) in shown }
                .forEach { show(context, it) }
        }
        prefs.edit().putBoolean(KEY_REBUILT, true).apply()
    }
}
