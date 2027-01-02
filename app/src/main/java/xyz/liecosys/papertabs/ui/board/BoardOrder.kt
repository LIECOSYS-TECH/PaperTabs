// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.annotation.StringRes
import androidx.lifecycle.viewModelScope
import java.text.Collator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SAVE_FAILED
import xyz.liecosys.papertabs.ui.components.SonarTone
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
    fun placeOf(item: NoteWithLines) = justEdited?.takeIf {
        it.noteId == item.note.id && it.at > item.note.updatedAt
    }?.at ?: item.note.placedAt ?: item.note.updatedAt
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

internal fun List<NoteWithLines>.inOrder(ids: List<Long>): List<NoteWithLines> {
    val place = ids.withIndex().associate { it.value to it.index }
    return sortedBy { place[it.note.id] ?: -1 }
}

fun MainBoardViewModel.placeNoteInDrag(fromId: Long, toId: Long, shown: List<Long>) {
    val notes = uiState.value.notes.associate { it.note.id to it.note.section }
    val order = (_placing.value ?: shown).toMutableList()
    val fromIndex = order.indexOf(fromId)
    val toIndex = order.indexOf(toId)
    if (fromIndex == toIndex || fromIndex == -1 || toIndex == -1 || notes[fromId] != notes[toId]) return
    order.add(toIndex, order.removeAt(fromIndex))
    _justEdited.value = null
    _placing.value = order
}

fun MainBoardViewModel.commitPlace(noteId: Long) {
    val order = _placing.value ?: return
    val pinned = uiState.value.notes.filter { it.note.isPinned }.mapTo(HashSet()) { it.note.id }
    val sections = uiState.value.notes.associate { it.note.id to it.note.section }
    val group = order.filter { sections[it] == sections[noteId] }
    viewModelScope.launch {
        try {
            writing.withLock {
                if (noteId in pinned) {
                    val moving = group.toSet()
                    val next = group.iterator()
                    repository.updateBoardOrder(uiState.value.notes.map { if (it.note.id in moving) next.next() else it.note.id }, group)
                } else {
                    repository.placeAmongEdited(noteId, group)
                }
            }
            val placed = group.toSet()
            withTimeoutOrNull(2_000L) {
                uiState.first { state ->
                    state.notes.filter { it.note.id in placed }.inOrderOf(BoardSortMode.NEWEST, true).map { it.note.id } == group
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PaperSonarController.show(text(R.string.order_failed), tone = SonarTone.DESTRUCTIVE, key = SAVE_FAILED)
        } finally {
            _placing.update { if (it === order) null else it }
        }
    }
}

fun MainBoardViewModel.moveNoteInDrag(fromId: Long, toId: Long) {
    if (fromId == toId) return
    val sections = uiState.value.notes.associate { it.note.id to it.note.section }
    if (sections[fromId] != sections[toId]) return
    val order = (localDragOrder.value ?: uiState.value.notes.map { it.note.id }).toMutableList()
    val fromIndex = order.indexOf(fromId)
    val toIndex = order.indexOf(toId)
    if (fromIndex == -1 || toIndex == -1) return
    order.add(toIndex, order.removeAt(fromIndex))
    localDragOrder.value = order
}

fun MainBoardViewModel.commitDragOrder(among: List<Long>? = null) {
    val order = localDragOrder.value ?: return
    viewModelScope.launch {
        try {
            val shown = among?.toSet() ?: order.toSet()
            val moved = order.filter { it in shown }
            writing.withLock { repository.updateBoardOrder(order, moved) }
            changes.awaitStored { stored -> stored.notes.map { it.note.id }.filter { it in shown } == moved }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PaperSonarController.show(text(R.string.order_failed), tone = SonarTone.DESTRUCTIVE, key = SAVE_FAILED)
        } finally {
            localDragOrder.update { if (it === order) null else it }
        }
    }
}

fun MainBoardViewModel.cancelDragOrder() {
    _placing.value = null
    localDragOrder.value = null
}
