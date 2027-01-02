// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.data.repository.SaveTracker

object BackupWork {
    private const val READ_WRITE =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val running = SaveTracker()

    fun start(context: Context, uri: Uri, work: suspend () -> Unit) {
        val resolver = context.applicationContext.contentResolver
        val kept = listOf(READ_WRITE, Intent.FLAG_GRANT_READ_URI_PERMISSION).firstOrNull { flags ->
            runCatching { resolver.takePersistableUriPermission(uri, flags) }.isSuccess
        }
        running.begin()
        runCatching {
            context.applicationContext.startForegroundService(Intent(context.applicationContext, BackupService::class.java))
        }
        scope.launch {
            try {
                work()
            } finally {
                running.end()
                if (kept != null) runCatching { resolver.releasePersistableUriPermission(uri, kept) }
            }
        }
    }
}
