// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import xyz.liecosys.papertabs.R

enum class NoticeBlock { None, App, Channel }

object ReminderNotices {
    const val REMINDERS = "note_reminders"
    const val SELF_DESTRUCT = "self_destruct"
    private const val TAG_REMINDER = "reminder"
    private const val TAG_DESTRUCT = "destruct"
    private val DESTRUCT_VIBRATION = longArrayOf(0, 30, 50, 30, 50, 30, 50, 120)

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun ensureChannels(context: Context) {
        val manager = manager(context)
        if (manager.getNotificationChannel(REMINDERS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    REMINDERS,
                    context.getString(R.string.reminder_channel),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    enableLights(true)
                }
            )
        }
        if (manager.getNotificationChannel(SELF_DESTRUCT) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    SELF_DESTRUCT,
                    context.getString(R.string.destruct_channel),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    vibrationPattern = DESTRUCT_VIBRATION
                    enableLights(true)
                }
            )
        }
    }

    fun blockOf(context: Context, channel: String): NoticeBlock {
        val manager = manager(context)
        if (!manager.areNotificationsEnabled()) return NoticeBlock.App
        val isOff = manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE
        return if (isOff) NoticeBlock.Channel else NoticeBlock.None
    }

    fun canShow(context: Context, channel: String): Boolean = blockOf(context, channel) == NoticeBlock.None

    fun settingsIntent(context: Context, channel: String): Intent =
        if (blockOf(context, channel) == NoticeBlock.Channel) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, channel)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun idFor(noteId: Long): Int = noteId.hashCode()

    fun showReminder(context: Context, noteId: Long, notification: Notification) =
        manager(context).notify(TAG_REMINDER, idFor(noteId), notification)

    fun showDestruct(context: Context, noteId: Long, notification: Notification) =
        manager(context).notify(TAG_DESTRUCT, idFor(noteId), notification)

    fun hideText(context: Context) = runCatching {
        manager(context).activeNotifications.forEach { shown ->
            if (shown.tag != TAG_REMINDER && (shown.tag != TAG_DESTRUCT || shown.notification.publicVersion == null)) return@forEach
            val isReminder = shown.tag == TAG_REMINDER
            val builder = Notification.Builder.recoverBuilder(context, shown.notification).setStyle(null).setOnlyAlertOnce(true)
                .setContentTitle(context.getString(if (isReminder) R.string.reminder_notice else R.string.destruct_notice_any))
            if (isReminder) builder.setContentText(context.getString(R.string.reminder_notice_open))
            val plain = builder.build()
            plain.extras.remove(Notification.EXTRA_BIG_TEXT)
            plain.extras.remove(Notification.EXTRA_TITLE_BIG)
            manager(context).notify(shown.tag, shown.id, plain)
        }
    }

    fun cancelReminder(context: Context, noteId: Long) = manager(context).cancel(TAG_REMINDER, idFor(noteId))

    fun cancelDestruct(context: Context, noteId: Long) = manager(context).cancel(TAG_DESTRUCT, idFor(noteId))
}
