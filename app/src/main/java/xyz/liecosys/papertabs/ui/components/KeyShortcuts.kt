// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

internal object KeyShortcuts {
    private class Page(val newNote: (() -> Unit)?, val search: () -> Unit)

    private val pages = mutableListOf<Page>()

    fun press(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0 || !event.hasModifiers(KeyEvent.META_CTRL_ON)) return false
        if (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) return PaperSheetRegistry.pressMain()
        val shown = pages.lastOrNull()?.takeUnless { PaperSheetRegistry.hasOpenSheet() } ?: return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_N -> (pages.lastOrNull { it.newNote != null }?.newNote ?: return false)()
            KeyEvent.KEYCODE_F -> shown.search()
            else -> return false
        }
        return true
    }

    @Composable
    fun ForPage(onNewNote: (() -> Unit)?, onSearch: () -> Unit) {
        val newNote by rememberUpdatedState(onNewNote)
        val search by rememberUpdatedState(onSearch)
        DisposableEffect(Unit) {
            val mine = Page(onNewNote?.let { { newNote?.invoke() } }, { search() })
            pages += mine
            onDispose { pages -= mine }
        }
    }
}
