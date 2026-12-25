// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.annotation.StringRes
import java.text.Collator
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal enum class BoardSortMode(@param:StringRes val label: Int) {
    NEWEST(R.string.sort_newest),
    CREATED(R.string.sort_created),
    OLDEST(R.string.sort_oldest),
    MANUAL(R.string.sort_manual),
    TITLE_AZ(R.string.sort_title),
    COLOR(R.string.sort_color);

    val canArrange: Boolean get() = this == NEWEST || this == MANUAL

    companion object {
        fun of(stored: String): BoardSortMode = entries.firstOrNull { it.name == stored } ?: NEWEST
    }
}

internal class JustEdited(val noteId: Long, val at: Long)

internal fun List<NoteWithLines>.inOrderOf(
    sort: BoardSortMode,
    hidesLockedTitles: Boolean,
    justEdited: JustEdited? = null
): List<NoteWithLines> {
    val pinned = compareByDescending<NoteWithLines> { it.note.isPinned }
    fun placeOf(item: NoteWithLines) = justEdited?.takeIf { it.noteId == item.note.id && it.at > item.note.updatedAt }?.at ?: item.note.placedAt ?: item.note.updatedAt
    return when (sort) {
        BoardSortMode.MANUAL -> this
        BoardSortMode.NEWEST -> sortedWith(pinned.thenByDescending { if (it.note.isPinned) 0L else placeOf(it) })
        BoardSortMode.CREATED -> sortedWith(pinned.thenByDescending { it.note.createdAt })
        BoardSortMode.OLDEST -> sortedWith(pinned.thenBy { it.note.updatedAt })
        BoardSortMode.TITLE_AZ -> sortedWith(byTitle(hidesLockedTitles))
        BoardSortMode.COLOR -> sortedWith(pinned.thenBy { colorPlace(it.note.colorHex) })
    }
}

private fun colorPlace(stored: String): Int =
    PaperPalette.PastelSwatches.indexOfFirst { it.storedKey.equals(stored, ignoreCase = true) }.let { if (it < 0) Int.MAX_VALUE else it }

internal fun byTitle(hidesLockedTitles: Boolean): Comparator<NoteWithLines> {
    val collator = Collator.getInstance()
    fun isHidden(item: NoteWithLines) = hidesLockedTitles && item.note.isLocked
    fun rank(item: NoteWithLines) = when {
        isHidden(item) -> 2
        item.note.title.isBlank() -> 1
        else -> 0
    }
    return compareByDescending<NoteWithLines> { it.note.isPinned }
        .thenBy(::rank)
        .thenComparing({ if (isHidden(it)) "" else it.note.title.trim() }, collator::compare)
        .thenByDescending { if (rank(it) > 0) it.note.updatedAt else 0L }
}
