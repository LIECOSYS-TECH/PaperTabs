// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.ui.platform.AndroidClipboard
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import kotlinx.coroutines.CancellationException
import xyz.liecosys.papertabs.R

internal class SensitiveClipboard(
    private val inner: Clipboard,
    override val clipboardManager: ClipboardManager,
    private val clearLater: (() -> Unit)? = null
) : AndroidClipboard {
    override suspend fun getClipEntry(): ClipEntry? = inner.getClipEntry()

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        clipEntry?.clipData?.description?.let { description ->
            val extras = description.extras ?: PersistableBundle()
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            if (clearLater != null) extras.putBoolean(EXTRA_CLEAR_LATER, true)
            description.extras = extras
        }
        inner.setClipEntry(clipEntry)
        if (clipEntry != null) clearLater?.invoke()
    }
}

internal suspend fun Clipboard.putText(context: Context, text: String) {
    try {
        setClipEntry(ClipEntry(ClipData.newPlainText(context.getString(R.string.app_name), text)))
    } catch (problem: RuntimeException) {
        if (problem is CancellationException) throw problem
        PaperSonarController.show(context.getString(R.string.copy_failed), tone = SonarTone.WARNING)
    }
}
