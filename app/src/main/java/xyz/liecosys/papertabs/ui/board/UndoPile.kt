// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone

internal class UndoPile(private val undoLabel: () -> String) {
    private class Entry(val message: String, val undo: () -> Unit)

    private val entries = ArrayDeque<Entry>()

    fun add(message: String, undo: () -> Unit) {
        if (PaperSonarController.toasts.value.none { it.source == KEY && !it.leaving }) entries.clear()
        entries.addLast(Entry(message, undo))
        show()
    }

    fun forget() {
        if (entries.isEmpty()) return
        entries.clear()
        PaperSonarController.toasts.value.filter { it.source == KEY }.forEach { PaperSonarController.remove(it.uid) }
    }

    private fun show() {
        val latest = entries.lastOrNull() ?: return
        PaperSonarController.show(
            message = latest.message,
            tone = SonarTone.DESTRUCTIVE,
            morphIcon = PaperIcons.MorphTrashOpen,
            actionLabel = undoLabel(),
            onAction = {
                if (entries.remove(latest)) latest.undo()
                show()
            },
            durationMs = (ONE_MS + (entries.size - 1) * EACH_MORE_MS).coerceAtMost(LONGEST_MS),
            key = KEY
        )
    }

    private companion object {
        const val KEY = "undo-delete"
        const val ONE_MS = 8_000L
        const val EACH_MORE_MS = 4_000L
        const val LONGEST_MS = 40_000L
    }
}
