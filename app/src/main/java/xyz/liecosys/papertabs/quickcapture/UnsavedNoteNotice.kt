// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.reminder.NOTICE_BLUE

internal object UnsavedNoteNotice {
    private const val CHANNEL_ID = "quick_capture"
    private const val TAG = "quick_capture"

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun show(context: Context) {
        val open = writeNotePending(context, 0)
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.quick_channel), NotificationManager.IMPORTANCE_HIGH)
        )
        manager(context).notify(
            TAG,
            0,
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_note)
                .setColor(NOTICE_BLUE)
                .setContentTitle(context.getString(R.string.quick_not_saved_title))
                .setContentText(context.getString(R.string.quick_not_saved_about))
                .setStyle(Notification.BigTextStyle().bigText(context.getString(R.string.quick_not_saved_about)))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }

    fun clear(context: Context) = manager(context).cancel(TAG, 0)
}
