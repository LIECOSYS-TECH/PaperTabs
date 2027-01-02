// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.Context
import android.content.res.Resources
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.CoroutineScope
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.searchWords
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.ui.components.DragBin
import xyz.liecosys.papertabs.ui.components.Feel
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.PaperFolds
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.security.OwnerCheck

internal class BoardExits(
    val onOpenNote: (Long) -> Unit,
    val onOpenSettings: () -> Unit,
    val onBackUp: () -> Unit,
    val onOpenTrash: () -> Unit
)

@Stable
internal class BoardPage(
    val viewModel: MainBoardViewModel,
    val context: Context,
    val scope: CoroutineScope,
    val feel: Feel,
    val gridState: LazyStaggeredGridState,
    val drawerState: DrawerState,
    val drag: BoardDrag,
    private val focusManager: FocusManager,
    exits: State<BoardExits>
) {
    val exits by exits
    lateinit var shown: BoardShown
    val resources: Resources get() = context.resources
    val searchFocus = FocusRequester()

    var activeFolderFilter by mutableStateOf<FolderFilter>(FolderFilter.All)
    var filterType by mutableStateOf(BoardFilterType.ALL)
    var filterColorHex by mutableStateOf<String?>(null)
    var isMenuOpen by mutableStateOf(false)
    var showsSorting by mutableStateOf(false)
    var exportsPictures by mutableStateOf(true)
    var drawingsAs by mutableStateOf(SketchFormat.Png)
    var isSelectionMode by mutableStateOf(false)
    var beganByHold by mutableStateOf(false)
    var selectedIds by mutableStateOf(emptySet<Long>())
    var isSearchActive by mutableStateOf(false)

    var showsColors by mutableStateOf(false)
    var showRemindersDialog by mutableStateOf(false)
    var showExportMdWarning by mutableStateOf(false)
    var showMoveToFolderDialog by mutableStateOf(false)
    var showsShare by mutableStateOf(false)
    var asksToTrash by mutableStateOf(false)
    var startsSearch by mutableStateOf(false)
    var nextFolder by mutableStateOf<FolderFilter?>(null)

    private val notes get() = shown.uiState.notes

    fun exitSelection() {
        isSelectionMode = false
        showsColors = false
        selectedIds = emptySet()
    }

    fun toggleSelected(noteId: Long) {
        selectedIds = if (noteId in selectedIds) selectedIds - noteId else selectedIds + noteId
        if (selectedIds.isEmpty() && beganByHold) exitSelection()
    }

    fun closeSearch() {
        focusManager.clearFocus()
        isSearchActive = false
        viewModel.searchText.value = ""
    }

    fun openSearch() {
        startsSearch = true
        isSearchActive = true
    }

    val isFiltered get() = filterType != BoardFilterType.ALL || filterColorHex != null

    fun clearFilter() {
        filterType = BoardFilterType.ALL
        filterColorHex = null
    }

    fun showAll() {
        activeFolderFilter = FolderFilter.All
        clearFilter()
    }

    fun open(note: NoteEntity) {
        val words = shown.query
        val go = {
            val isInText = notes.any { it.note.id == note.id && it.isFoundBy(searchWords(words), hideLockedTitles = false) }
            viewModel.found = words.takeIf { it.isNotBlank() && isInText }?.let { note.id to it }
            exits.onOpenNote(note.id)
        }
        if (!note.isLocked) return go()
        OwnerCheck.authenticate(
            activity = context as? FragmentActivity,
            title = resources.getString(R.string.unlock_note),
            subtitle = resources.getString(R.string.verify_open_note),
            requireLockedKey = true,
            onSuccess = go
        )
    }

    fun withLocked(title: String, reason: String, ids: Set<Long> = selectedIds, action: () -> Unit) {
        if (notes.none { it.note.id in ids && it.note.isLocked }) {
            action()
        } else {
            OwnerCheck.authenticate(context as? FragmentActivity, title = title, subtitle = reason, onSuccess = action)
        }
    }

    fun trashDropped(noteId: Long) = withLocked(
        resources.getString(R.string.trash_locked),
        resources.getString(R.string.verify_trash_locked),
        setOf(noteId)
    ) {
        if (notes.any { it.note.id == noteId && it.note.isLocked }) PaperFolds.fold(setOf(noteId))
        viewModel.trash(setOf(noteId))
    }

    val pinsSelected get() = notes.any { it.note.id in selectedIds && !it.note.isPinned }

    fun pinSelected() {
        val pins = pinsSelected
        withLocked(
            resources.getString(R.string.change_locked),
            resources.getString(R.string.verify_change_locked)
        ) {
            val count = selectedIds.size
            if (!viewModel.canChange(selectedIds)) return@withLocked
            feel.toggle(pins)
            offerUndo(
                resources,
                resources.getQuantityString(if (pins) R.plurals.pinned_notes else R.plurals.unpinned_notes, count, count),
                viewModel.bulkSetPinned(selectedIds, pins),
                if (pins) PaperIcons.MorphPinOn else PaperIcons.MorphPinOff
            )
            exitSelection()
        }
    }

    fun trashSelected() {
        feel(HapticFeedbackType.LongPress)
        withLocked(
            resources.getString(R.string.trash_locked),
            resources.getString(R.string.verify_trash_locked)
        ) {
            if (!viewModel.canChange(selectedIds)) return@withLocked
            PaperFolds.fold(selectedIds)
            viewModel.trash(selectedIds)
            exitSelection()
        }
    }

    fun selectedDropped() {
        if (selectedIds.size > 1) asksToTrash = true else trashSelected()
    }

    fun recolorSelected(colorKey: String) {
        if (!viewModel.canChange(selectedIds)) return
        val count = selectedIds.size
        offerUndo(
            resources,
            resources.getQuantityString(R.plurals.recolored_notes, count, count),
            viewModel.bulkUpdateColor(selectedIds, colorKey)
        )
        exitSelection()
    }

    fun moveSelected(folderId: Long?, name: String) {
        val count = selectedIds.size
        if (viewModel.canChange(selectedIds)) {
            offerUndo(resources, movedMessage(resources, count, folderId, name), viewModel.bulkSetNoteFolder(selectedIds, folderId))
        }
        showMoveToFolderDialog = false
        exitSelection()
    }

    fun startSelecting() {
        if (viewModel.searchText.value.isBlank()) closeSearch()
        isMenuOpen = false
        isSelectionMode = true
        beganByHold = false
        selectedIds = emptySet()
    }

    fun hold(noteId: Long) {
        if (isSelectionMode) return toggleSelected(noteId)
        isSelectionMode = true
        beganByHold = true
        selectedIds = setOf(noteId)
    }

    fun tap(note: NoteEntity) {
        if (!isSelectionMode) return open(note)
        feel.toggle(note.id !in selectedIds)
        toggleSelected(note.id)
    }

    fun newNote() {
        if (filterType != BoardFilterType.ALL && filterType != BoardFilterType.CHECKLISTS) {
            filterType = BoardFilterType.ALL
            PaperSonarController.show(resources.getString(R.string.filter_removed))
        }
        viewModel.createNewNote(
            folderId = (activeFolderFilter as? FolderFilter.Folder)?.folderId,
            colorHex = filterColorHex,
            asChecklist = filterType == BoardFilterType.CHECKLISTS,
            onCreated = { newId ->
                NoteTransitionKeys.opensFrom(newId, NoteTransitionKeys.ADD_BUTTON)
                exits.onOpenNote(newId)
            }
        )
    }

    private fun offerManual() {
        PaperSonarController.show(
            message = resources.getString(R.string.reorder_needs_manual),
            actionLabel = resources.getString(R.string.switch_order),
            onAction = { AppSettings.setBoardSort(context, BoardSortMode.MANUAL.name) },
            key = "reorder-needs-manual"
        )
    }

    private fun dragOver(noteId: Long, targetId: Long) {
        if (shown.sortMode == BoardSortMode.NEWEST) viewModel.placeNoteInDrag(noteId, targetId, shown.noteIds)
        else viewModel.moveNoteInDrag(noteId, targetId)
    }

    private fun drop(noteId: Long) {
        if (shown.sortMode == BoardSortMode.NEWEST) viewModel.commitPlace(noteId) else viewModel.commitDragOrder(shown.noteIds)
    }

    fun follow(next: BoardShown) {
        shown = next
        drag.isList = next.isListView
        drag.mates = { id ->
            val section = if (next.canArrange && !isSelectionMode) next.sections.firstOrNull { section -> section.notes.any { it.note.id == id } } else null
            section?.notes?.mapTo(HashSet()) { it.note.id }.orEmpty()
        }
        drag.onSwap = { from, to ->
            feel(HapticFeedbackType.SegmentFrequentTick)
            dragOver(from, to)
        }
        drag.onDrop = { id, moved ->
            feel(HapticFeedbackType.GestureEnd)
            if (moved) drop(id) else viewModel.cancelDragOrder()
            if (!moved && !isSelectionMode && !drag.goesBack && !DragBin.isOver && !next.sortMode.canArrange && !isSearchActive) offerManual()
        }
    }

    fun mover(note: NoteWithLines, by: Int): (() -> Unit)? {
        val next = shown.displayedNotes.getOrNull(shown.displayedNotes.indexOf(note) + by)
            ?.takeIf { it.note.section == note.note.section } ?: return null
        return {
            dragOver(note.note.id, next.note.id)
            drop(note.note.id)
        }
    }

    companion object {
        fun saver(make: () -> BoardPage) = listSaver<BoardPage, Any?>(
            save = {
                listOf(
                    it.activeFolderFilter.key, it.filterType.name, it.filterColorHex, it.isMenuOpen, it.showsSorting,
                    it.exportsPictures, it.drawingsAs.name,
                    it.isSelectionMode, it.beganByHold, it.selectedIds.toLongArray(), it.isSearchActive
                )
            },
            restore = { saved ->
                make().apply {
                    activeFolderFilter = FolderFilter.of(saved[0] as Long)
                    filterType = BoardFilterType.valueOf(saved[1] as String)
                    filterColorHex = saved[2] as String?
                    isMenuOpen = saved[3] as Boolean
                    showsSorting = saved[4] as Boolean
                    exportsPictures = saved[5] as Boolean
                    drawingsAs = SketchFormat.valueOf(saved[6] as String)
                    isSelectionMode = saved[7] as Boolean
                    beganByHold = saved[8] as Boolean
                    selectedIds = (saved[9] as LongArray).toSet()
                    isSearchActive = saved[10] as Boolean
                }
            }
        )
    }
}

@Composable
internal fun rememberBoardPage(viewModel: MainBoardViewModel, exits: BoardExits): BoardPage {
    val gridState = rememberLazyStaggeredGridState()
    val feel = rememberFeel()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drag = rememberBoardDrag(gridState)
    val focusManager = LocalFocusManager.current
    val currentExits = rememberUpdatedState(exits)
    val make = { BoardPage(viewModel, context, scope, feel, gridState, drawerState, drag, focusManager, currentExits) }
    return rememberSaveable(viewModel, context, gridState, drawerState, saver = BoardPage.saver(make), init = make)
}

private fun offerUndo(
    resources: Resources,
    message: String,
    undo: () -> Unit,
    icon: MorphIconData? = null
) {
    PaperSonarController.show(
        message = message,
        morphIcon = icon,
        actionLabel = resources.getString(R.string.undo),
        onAction = undo,
        key = "board-change"
    )
}
