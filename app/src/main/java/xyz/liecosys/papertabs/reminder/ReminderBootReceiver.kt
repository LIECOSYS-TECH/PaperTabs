// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import xyz.liecosys.papertabs.PaperTabsApp

class ReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val isExpected = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> true
            else -> false
        }
        if (isExpected) work(context) { app, repository ->
            repository.checkReminders()
            KeptLists.refresh(app as PaperTabsApp)
        }
    }
}
