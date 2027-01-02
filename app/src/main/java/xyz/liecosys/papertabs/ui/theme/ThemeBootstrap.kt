// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import android.app.UiModeManager
import android.content.Context
import xyz.liecosys.papertabs.data.settings.ThemeMode

object ThemeBootstrap {

    fun apply(context: Context, mode: ThemeMode) {
        val uiModeManager = context.getSystemService(UiModeManager::class.java) ?: return
        val target = when (mode) {
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
        }
        runCatching { uiModeManager.setApplicationNightMode(target) }
    }
}
