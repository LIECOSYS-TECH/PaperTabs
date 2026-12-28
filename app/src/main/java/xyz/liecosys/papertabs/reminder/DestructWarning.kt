// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.OwnIntents
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.brandColored
import xyz.liecosys.papertabs.ui.components.momentText
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.widget.PhoneTheme

object DestructWarning {
    fun show(context: Context, note: NoteEntity) {
        val destructAt = note.destructAt ?: return
        if (!ReminderNotices.canShow(context, ReminderNotices.SELF_DESTRUCT)) return
        ReminderNotices.ensureChannels(context)
        FontStyleStore.init(context)

        val title = when {
            note.isLocked && FontStyleStore.hideLockedTitles.value -> context.getString(R.string.private_note)
            note.isLocked -> context.getString(R.string.destruct_notice_locked)
            FontStyleStore.appLockEnabled.value -> context.getString(R.string.destruct_notice_any)
            else -> context.getString(
                R.string.destruct_notice_named,
                note.title.trim().ifEmpty { context.getString(R.string.app_name) }
            )
        }
        val isOpen = OpenNote.isOnScreen(note.id)
        val publicVersion = builder(context)
            .setContentTitle(context.getString(R.string.destruct_notice_any))
            .setContentText(context.getString(R.string.destruct_notice_public))
            .build()
        val notification = builder(context)
            .setContentTitle(brandColored(title, PhoneTheme.isDark(context)))
            .setContentText(context.getString(R.string.destruct_warning_text, momentText(context, destructAt)))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setOnlyAlertOnce(true)
            .setSilent(isOpen)
            .setAutoCancel(true)
            .setContentIntent(openApp(context, note.id, "warned") { putExtra(MainActivity.EXTRA_NOTE_ID, note.id) })
            .addAction(
                NotificationCompat.Action.Builder(0, context.getString(R.string.keep_note), keepNote(context, note, destructAt))
                    .setAuthenticationRequired(true)
                    .build()
            )
            .build()
        ReminderNotices.showDestruct(context, note.id, notification)
        if (isOpen) {
            OpenNote.say(
                context.getString(R.string.destruct_here, momentText(context, destructAt)),
                PaperIcons.MorphFuse,
                SonarTone.WARNING
            )
        }
    }

    fun sayDeleted(context: Context, noteId: Long, destructAt: Long) {
        FontStyleStore.init(context)
        if (!FontStyleStore.tellsAfterDestruct.value) return
        if (!ReminderNotices.canShow(context, ReminderNotices.SELF_DESTRUCT)) return
        ReminderNotices.ensureChannels(context)
        ReminderNotices.showDestruct(
            context,
            noteId,
            builder(context)
                .setContentTitle(context.getString(R.string.destruct_happened, momentText(context, destructAt)))
                .setSilent(true)
                .setAutoCancel(true)
                .setContentIntent(openApp(context, noteId, "gone"))
                .build()
        )
    }

    private fun builder(context: Context) = NotificationCompat.Builder(context, ReminderNotices.SELF_DESTRUCT)
        .setSmallIcon(R.drawable.ic_notification_fuse)
        .setColor(NOTICE_RED)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(Notification.CATEGORY_ALARM)
        .setLocalOnly(true)

    private fun keepNote(context: Context, note: NoteEntity, destructAt: Long): PendingIntent =
        if (note.isLocked) {
            openApp(context, note.id, "keep") {
                putExtra(MainActivity.EXTRA_KEEP_NOTE_ID, note.id)
                putExtra(MainActivity.EXTRA_KEEP_TIME, destructAt)
            }
        } else {
            ReminderAlert.button(context, note.id, ReminderActionReceiver.ACTION_KEEP_DESTRUCT, destructAt)
        }

    private fun openApp(context: Context, noteId: Long, kind: String, extras: Intent.() -> Unit = {}): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            OwnIntents.mark(context, Intent(context, MainActivity::class.java)).apply {
                data = NoteReminderScheduler.addressOf(noteId, kind)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                extras()
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
