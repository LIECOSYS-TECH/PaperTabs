// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import xyz.liecosys.papertabs.reminder.NOTICE_BLUE
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import xyz.liecosys.papertabs.R

internal object UnsavedNoteNotice {
    private const val CHANNEL_ID = "quick_capture"
    private const val TAG = "quick_capture"

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun show(context: Context) {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, QuickCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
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
