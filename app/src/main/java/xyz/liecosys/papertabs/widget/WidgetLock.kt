// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

internal object WidgetLock {
    fun isLocked(context: Context): Boolean {
        FontStyleStore.init(context.applicationContext)
        return FontStyleStore.appLockEnabled.value
    }

    fun isLockedFor(context: Context, appWidgetId: Int): Boolean =
        isLocked(context) && !PaperNoteWidgetPrefs.isShownWithAppLock(context, appWidgetId)
}
