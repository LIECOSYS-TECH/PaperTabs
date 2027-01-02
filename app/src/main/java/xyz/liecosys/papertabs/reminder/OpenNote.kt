// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.security.AppLockSession

internal const val NOTICE_BLUE = 0xFF1B5E91.toInt()
internal const val NOTICE_RED = 0xFFC40000.toInt()

internal object OpenNote {
    @Volatile
    private var id: Long? = null

    fun shown(noteId: Long) {
        id = noteId
    }

    fun gone(noteId: Long) {
        if (id == noteId) id = null
    }

    fun isOnScreen(noteId: Long): Boolean = id == noteId && AppLockSession.isUnlocked.value

    fun say(message: String, icon: MorphIconData, tone: SonarTone) {
        PaperSonarController.show(message, tone = tone, morphIcon = icon)
    }
}
