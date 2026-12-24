// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.security.NoteCryptoVault

const val WIDGET_MAX_LINES = 30

data class WidgetNote(val item: NoteWithLines, val hiddenLines: Int)

fun readForWidget(context: Context, stored: NoteWithLines, maxLines: Int): WidgetNote? = runCatching {
    val vault = NoteCryptoVault.getInstance(context)
    val noteId = stored.note.id
    firstWrittenLines(stored.sortedLines(), maxLines) { vault.decrypt(it, "note:$noteId:line") }.let { (lines, hidden) ->
        WidgetNote(
            item = stored.copy(
                note = stored.note.copy(title = vault.decrypt(stored.note.title, "note:$noteId:title")),
                lines = lines
            ),
            hiddenLines = hidden
        )
    }
}.getOrNull()

fun firstWrittenLines(
    stored: List<NoteLineEntity>,
    maxLines: Int,
    decrypt: (String) -> String
): Pair<List<NoteLineEntity>, Int> {
    val lines = ArrayList<NoteLineEntity>(maxLines)
    stored.forEachIndexed { index, line ->
        if (lines.size == maxLines) {
            return lines to stored.subList(index, stored.size).count { it.text.isNotEmpty() }
        }
        val text = decrypt(line.text)
        if (text.isNotBlank()) lines += line.copy(text = text)
    }
    return lines to 0
}

suspend fun awaitVault(context: Context) {
    (context.applicationContext as? PaperTabsApp)?.awaitVault()
}
