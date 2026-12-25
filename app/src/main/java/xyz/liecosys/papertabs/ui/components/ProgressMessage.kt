// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.os.SystemClock

private const val QUICK_MS = 300L

class ProgressMessage(private val key: String) {
    private val startedAt = SystemClock.elapsedRealtime()

    fun show(message: String) {
        if (SystemClock.elapsedRealtime() - startedAt < QUICK_MS) return
        PaperSonarController.show(message, tone = SonarTone.LOADING, key = key)
    }

    fun finish(message: String, tone: SonarTone, actionLabel: String? = null, onAction: (() -> Unit)? = null) =
        PaperSonarController.show(message, tone = tone, key = key, actionLabel = actionLabel, onAction = onAction)
}
