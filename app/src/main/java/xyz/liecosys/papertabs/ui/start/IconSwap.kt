// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import kotlinx.coroutines.flow.first
import android.content.Context
import android.os.Bundle
import android.os.PowerManager
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.ui.board.BackupWork
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

internal object IconSwap {
    internal const val AFTER_LEAVING_MS = 1_500L
    private const val KEY_PAGE = "page_after_icon"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var swapping: Job? = null
    private var kept: Bundle? = null

    fun keep(context: Context, state: Bundle) {
        if (FontStyleStore.isIconWaiting(context)) kept = Bundle(state)
    }

    fun left(context: Context, page: String?) {
        if (AppLockSession.isBriefExit || !FontStyleStore.isIconWaiting(context)) return
        val app = context.applicationContext
        swapping?.cancel()
        swapping = scope.launch {
            delay(AFTER_LEAVING_MS)
            BackupWork.running.awaitIdle()
            VoiceRecorder.live.first { it == null }
            VoicePlayer.now.first { it?.isPlaying != true }
            if (app.getSystemService(PowerManager::class.java)?.isInteractive == false) return@launch
            prefs(app).edit(commit = true) { if (page == null) remove(KEY_PAGE) else putString(KEY_PAGE, page) }
            FontStyleStore.applyIcon(app)
        }
    }

    fun isBack() {
        swapping?.cancel()
        swapping = null
        kept = null
    }

    fun takeState(): Bundle? = kept.also { kept = null }

    fun takePage(context: Context): String? = prefs(context).let { prefs ->
        prefs.getString(KEY_PAGE, null)?.also { prefs.edit { remove(KEY_PAGE) } }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)
}
