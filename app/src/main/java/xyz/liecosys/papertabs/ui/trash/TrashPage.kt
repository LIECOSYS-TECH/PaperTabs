// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.trash

import android.content.res.Resources
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.fragment.app.FragmentActivity
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.board.deleteForever
import xyz.liecosys.papertabs.ui.board.emptyTrash
import xyz.liecosys.papertabs.ui.board.readTrashed
import xyz.liecosys.papertabs.ui.board.restoreFromTrash
import xyz.liecosys.papertabs.ui.board.stopReading
import xyz.liecosys.papertabs.ui.components.PaperFolds
import xyz.liecosys.papertabs.ui.security.OwnerCheck

@Stable
internal class TrashPage(
    private val viewModel: MainBoardViewModel,
    private val activity: FragmentActivity?,
    private val resources: Resources,
    private val onOpenNote: (Long) -> Unit
) {
    var trashed = emptyList<NoteWithLines>()
    var emptiesTrash by mutableStateOf(false)
    var toDelete by mutableStateOf<Set<Long>?>(null)
    var isSelecting by mutableStateOf(false)
    var selected by mutableStateOf(emptySet<Long>())
    var isSearching by mutableStateOf(false)
    var searchText by mutableStateOf("")
    val searchFocus = FocusRequester()

    fun stopSelecting() {
        isSelecting = false
        selected = emptySet()
    }

    fun stopSearching() {
        isSearching = false
        searchText = ""
    }

    fun toggle(noteId: Long) {
        selected = if (noteId in selected) selected - noteId else selected + noteId
    }

    private fun afterVerifying(noteIds: Set<Long>, title: Int, subtitle: Int, opensNote: Boolean = false, action: () -> Unit) {
        if (trashed.none { it.note.id in noteIds && it.note.isLocked }) {
            action()
            return
        }
        OwnerCheck.authenticate(
            activity = activity,
            title = resources.getString(title),
            subtitle = resources.getString(subtitle),
            requireLockedKey = opensNote,
            onSuccess = action
        )
    }

    fun restore(noteIds: Set<Long>) {
        val restoreNow = {
            PaperFolds.fold(noteIds)
            viewModel.restoreFromTrash(noteIds, onOpenNote)
            stopSelecting()
        }
        if (noteIds.size == 1) {
            afterVerifying(noteIds, R.string.restore_locked_note, R.string.verify_restore, action = restoreNow)
        } else {
            afterVerifying(noteIds, R.string.restore_locked_notes, R.string.verify_restore_many, action = restoreNow)
        }
    }

    fun open(noteId: Long) {
        if (isSelecting) return toggle(noteId)
        afterVerifying(setOf(noteId), R.string.unlock_note, R.string.verify_open_note, opensNote = true) { viewModel.readTrashed(noteId) }
    }

    fun select(noteId: Long) {
        isSelecting = true
        toggle(noteId)
    }

    fun restoreRead(noteId: Long) {
        PaperFolds.fold(setOf(noteId))
        viewModel.restoreFromTrash(setOf(noteId), onOpenNote)
        viewModel.stopReading()
    }

    fun empty() {
        emptiesTrash = false
        val noteIds = trashed.mapTo(HashSet()) { it.note.id }
        afterVerifying(noteIds, R.string.empty_trash, R.string.verify_delete_many) {
            PaperFolds.fold(noteIds)
            viewModel.emptyTrash()
        }
    }

    fun deleteForever(noteIds: Set<Long>) {
        val isOne = noteIds.size == 1
        toDelete = null
        val deleteNow = {
            viewModel.stopReading()
            viewModel.deleteForever(noteIds)
            stopSelecting()
        }
        if (isOne) {
            afterVerifying(noteIds, R.string.delete_locked_note, R.string.verify_delete, action = deleteNow)
        } else {
            afterVerifying(noteIds, R.string.delete_forever, R.string.verify_delete_many, action = deleteNow)
        }
    }
}

@Composable
internal fun rememberTrashPage(viewModel: MainBoardViewModel, onOpenNote: (Long) -> Unit): TrashPage {
    val activity = LocalActivity.current as? FragmentActivity
    val resources = LocalResources.current
    val currentOnOpenNote by rememberUpdatedState(onOpenNote)
    val make = { TrashPage(viewModel, activity, resources) { currentOnOpenNote(it) } }
    return rememberSaveable(
        viewModel, activity, resources,
        saver = listSaver(save = { listOf<Any>(it.isSearching, it.searchText) }, restore = { saved ->
            make().apply {
                isSearching = saved[0] as Boolean
                searchText = saved[1] as String
            }
        }),
        init = make
    )
}
