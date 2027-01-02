// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

internal const val UNDO_STEPS = 200

internal class UndoSteps {
    private var isOpen = false
    private var field: Long? = null
    private var isDeleting = false
    private var lastAt = 0L
    private var chars = 0
    private var endsWord = false

    fun close() {
        isOpen = false
    }

    fun startsStep(inField: Long?, old: String, new: String, now: Long): Boolean {
        val shared = old.commonPrefixWith(new).length
        val rest = minOf(old.length, new.length) - shared
        val tail = old.substring(shared).commonSuffixWith(new.substring(shared)).length.coerceAtMost(rest)
        val added = new.substring(shared, new.length - tail)
        val deletes = new.length < old.length
        val starts = !isOpen || inField != field || deletes != isDeleting || now - lastAt >= PAUSE_MS ||
            (endsWord && added.isNotBlank()) || chars >= LONGEST
        isOpen = true
        field = inField
        isDeleting = deletes
        lastAt = now
        chars = (if (starts) 0 else chars) + maxOf(added.length, old.length - new.length, 1)
        endsWord = !deletes && added.lastOrNull()?.let { it.isWhitespace() || it in STOPS } == true
        return starts
    }

    private companion object {
        const val PAUSE_MS = 1_000L
        const val LONGEST = 40
        const val STOPS = ".\u06D4\u3002"
    }
}
