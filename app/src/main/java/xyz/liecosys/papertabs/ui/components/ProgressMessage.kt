// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.os.SystemClock
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val QUICK_MS = 300L

private val working = HashMap<String, Int>()

internal suspend fun <T> whileShowing(message: String, key: String, work: suspend () -> T): T = coroutineScope {
    working.merge(key, 1, Int::plus)
    val showing = launch {
        delay(QUICK_MS)
        PaperSonarController.show(message, tone = SonarTone.LOADING, key = key)
    }
    try {
        work()
    } finally {
        showing.cancel()
        val left = (working[key] ?: 1) - 1
        if (left > 0) working[key] = left else {
            working.remove(key)
            PaperSonarController.dismiss(key)
        }
    }
}

class ProgressMessage(private val key: String) {
    private val startedAt = SystemClock.elapsedRealtime()

    fun show(message: String) {
        if (SystemClock.elapsedRealtime() - startedAt < QUICK_MS) return
        PaperSonarController.show(message, tone = SonarTone.LOADING, key = key)
    }

    fun finish(message: String, tone: SonarTone, actionLabel: String? = null, onAction: (() -> Unit)? = null) =
        PaperSonarController.show(message, tone = tone, key = key, actionLabel = actionLabel, onAction = onAction)
}
