// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import android.content.Context
import android.content.SharedPreferences

object AppStorage {
    const val DATABASE_NAME = "papertabs_local.db"
    const val PREFS_NAME = "papertabs_prefs"
    const val WIDGET_PREFS_NAME = "papertabs_widget_prefs"
    const val OLD_SNOOZE_PREFS_NAME = "papertabs_snoozes"

    fun settings(context: Context): SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
