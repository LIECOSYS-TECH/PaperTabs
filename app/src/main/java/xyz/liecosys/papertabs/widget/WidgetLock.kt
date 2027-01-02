// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import xyz.liecosys.papertabs.data.settings.AppSettings

internal object WidgetLock {
    fun isLocked(context: Context): Boolean {
        AppSettings.init(context.applicationContext)
        return AppSettings.appLockEnabled.value
    }

    fun isLockedFor(context: Context, appWidgetId: Int): Boolean =
        isLocked(context) && !PaperNoteWidgetPrefs.isShownWithAppLock(context, appWidgetId)
}
