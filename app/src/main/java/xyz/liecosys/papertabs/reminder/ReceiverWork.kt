// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.content.BroadcastReceiver
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.repository.NoteRepository

private const val VAULT_WAIT_MS = 8_000L

internal fun BroadcastReceiver.work(context: Context, block: suspend (Context, NoteRepository) -> Unit) {
    val app = context.applicationContext as? PaperTabsApp ?: return
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            withTimeoutOrNull(VAULT_WAIT_MS) { app.awaitVault() }
            block(app, app.repository)
        } catch (_: Throwable) {
        } finally {
            pending?.finish()
        }
    }
}
