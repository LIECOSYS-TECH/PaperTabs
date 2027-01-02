// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.Context
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.repository.bulkMoveToTrash
import xyz.liecosys.papertabs.data.repository.deleteForever
import xyz.liecosys.papertabs.data.repository.emptyTrash
import xyz.liecosys.papertabs.data.repository.folderName
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.purgeExpiredTrash
import xyz.liecosys.papertabs.data.repository.putBackInto
import xyz.liecosys.papertabs.data.repository.restoreFromTrash
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.PaperFolds
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SAVE_FAILED
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.editor.NoteLeft

private const val NAME_LENGTH = 32

fun MainBoardViewModel.bulkMoveToTrash(noteIds: Set<Long>): () -> Unit {
    val made = change(BoardChange(noteIds.associateWith { NotePatch(hidden = true) })) {
        repository.bulkMoveToTrash(noteIds.toList())
    }
    return { bringBack(made, noteIds) }
}

internal fun MainBoardViewModel.trashFromEditor(left: NoteLeft.Trashed) {
    val isLocked = notesOf(listOf(left.noteId)).any { it.isLocked }
    val made = change(BoardChange(mapOf(left.noteId to NotePatch(hidden = true))), { text(R.string.delete_failed) }) {
        check(left.written.await())
    }
    deleted.add(movedToTrash(left.title, isLocked)) { bringBack(made, listOf(left.noteId)) }
}

internal fun MainBoardViewModel.sayKept() =
    PaperSonarController.show(text(R.string.note_damaged_kept), tone = SonarTone.WARNING, key = SAVE_FAILED)

fun MainBoardViewModel.canChange(noteIds: Set<Long>): Boolean {
    if (uiState.value.notes.none { it.isDamaged && it.note.id in noteIds }) return true
    sayKept()
    return false
}

fun MainBoardViewModel.trash(noteIds: Set<Long>) {
    if (!canChange(noteIds)) return
    val note = notesOf(noteIds).singleOrNull()
    val message = if (note == null) {
        repository.quantityText(R.plurals.moved_to_trash_count, noteIds.size)
    } else {
        movedToTrash(note.title, note.isLocked)
    }
    deleted.add(message, bulkMoveToTrash(noteIds))
}

private fun MainBoardViewModel.movedToTrash(title: String, isLocked: Boolean): String = when {
    isLocked && AppSettings.hideLockedTitles.value -> text(R.string.private_moved_to_trash)
    title.isBlank() -> text(R.string.untitled_moved_to_trash)
    else -> text(R.string.moved_to_trash, shortName(title))
}

internal fun MainBoardViewModel.shortName(name: String): String {
    val clean = name.trim()
    if (clean.length <= NAME_LENGTH) return clean
    val end = NAME_LENGTH - 1
    return clean.take(if (clean[end - 1].isHighSurrogate()) end - 1 else end).trimEnd() + "\u2026"
}

fun MainBoardViewModel.areBack() {
    _broughtBack.value = emptySet()
}

private fun MainBoardViewModel.bringBack(trashing: BoardChange, noteIds: Collection<Long>) {
    val failure = nameOf(noteIds)
    change(BoardChange(), { failure }) {
        noteIds.forEach { repository.restoreFromTrash(it) }
        _broughtBack.value = noteIds.toSet()
        changes.remove(trashing)
    }
}

private fun MainBoardViewModel.leaveTrash(noteIds: Collection<Long>, work: suspend () -> Unit) {
    change(BoardChange(noteIds.associateWith { NotePatch(hiddenInTrash = true) }), work = work)
}

fun MainBoardViewModel.restoreFromTrash(noteIds: Set<Long>, onOpen: (Long) -> Unit) {
    val gone = LinkedHashMap<String, List<Long>>()
    leaveTrash(noteIds) {
        noteIds.forEach { id -> repository.restoreFromTrash(id)?.let { gone[it] = gone[it].orEmpty() + id } }
        sayRestored(noteIds, gone, onOpen)
    }
}

private fun MainBoardViewModel.sayRestored(noteIds: Set<Long>, gone: Map<String, List<Long>>, onOpen: (Long) -> Unit) {
    val only = noteIds.singleOrNull()
    val folder = gone.keys.singleOrNull()?.folderName()?.let(::shortName)
    val restored = if (only != null) text(R.string.note_restored) else repository.quantityText(R.plurals.notes_restored, noteIds.size)
    PaperSonarController.show(
        message = when {
            gone.isEmpty() -> restored
            folder == null -> text(R.string.their_folders_are_gone, restored)
            only != null -> text(R.string.restored_without_folder, folder)
            else -> text(R.string.their_folder_is_gone, restored, folder)
        },
        tone = SonarTone.SUCCESS,
        morphIcon = PaperIcons.MorphRestoreArrow,
        actionLabel = when {
            gone.size > 1 -> text(R.string.make_them_again)
            gone.isNotEmpty() -> text(R.string.make_it_again)
            only != null -> text(R.string.open)
            else -> null
        },
        onAction = when {
            gone.isNotEmpty() -> ({ makeAgain(gone) })
            only != null -> ({
                NoteTransitionKeys.opensFromRow(only, PaperFolds.message)
                onOpen(only)
            })
            else -> null
        }
    )
}

private fun MainBoardViewModel.makeAgain(gone: Map<String, List<Long>>) {
    change(BoardChange(), { text(R.string.folder_failed) }) {
        gone.forEach { (name, noteIds) -> repository.putBackInto(name, noteIds) }
        val folder = gone.keys.singleOrNull()?.folderName()
        PaperSonarController.show(
            message = if (folder != null) text(R.string.folder_is_back, shortName(folder)) else text(R.string.folders_are_back),
            tone = SonarTone.SUCCESS,
            morphIcon = PaperIcons.MorphFolder
        )
    }
}

fun MainBoardViewModel.deleteForever(noteIds: Set<Long>) = leaveTrash(noteIds) {
    repository.deleteForever(noteIds.toList())
    val message = if (noteIds.size == 1) text(R.string.deleted_forever) else repository.quantityText(
        R.plurals.notes_deleted_forever,
        noteIds.size
    )
    PaperSonarController.show(message, tone = SonarTone.DESTRUCTIVE, morphIcon = PaperIcons.MorphTrashOpen)
}

fun MainBoardViewModel.emptyTrash() = leaveTrash(uiState.value.trashedNotes.map { it.note.id }) {
    repository.emptyTrash()
    PaperSonarController.show(text(R.string.trash_emptied), tone = SonarTone.DESTRUCTIVE, morphIcon = PaperIcons.MorphTrashOpen)
}

fun MainBoardViewModel.readTrashed(noteId: Long) {
    viewModelScope.launch {
        val note = runCatching { repository.getNoteWithLines(noteId) }.getOrElse {
            if (it is CancellationException) throw it
            null
        }
        if (note != null && note.note.isLocked && !LockedNoteVault.isUnsealed()) return@launch
        if (note == null || note.isSealed) {
            PaperSonarController.show(text(R.string.trashed_unreadable), tone = SonarTone.DESTRUCTIVE)
        } else {
            _reading.value = note
        }
    }
}

fun MainBoardViewModel.stopReading() {
    _reading.value = null
}

fun MainBoardViewModel.shortenTrash(context: Context, days: Int) {
    AppSettings.trashRetentionDays.set(context, days)
    viewModelScope.launch { runCatching { repository.purgeExpiredTrash(days.toLong()) } }
}
