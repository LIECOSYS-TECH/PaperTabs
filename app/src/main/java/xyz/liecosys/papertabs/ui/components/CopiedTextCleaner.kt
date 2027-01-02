// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock

const val COPIED_TEXT_LIFE_MS = 60_000L
internal const val EXTRA_CLEAR_LATER = "xyz.liecosys.papertabs.CLEAR_LATER"

class CopiedTextCleaner : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        val current = clipboard.primaryClipDescription
        val isNewerCopy = current != null && current.extras?.getBoolean(EXTRA_CLEAR_LATER) != true
        if (!isNewerCopy) clipboard.clearPrimaryClip()
    }

    companion object {
        fun schedule(context: Context) {
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return
            val clear = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, CopiedTextCleaner::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val at = SystemClock.elapsedRealtime() + COPIED_TEXT_LIFE_MS
            if (alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, clear)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, clear)
            }
        }
    }
}
