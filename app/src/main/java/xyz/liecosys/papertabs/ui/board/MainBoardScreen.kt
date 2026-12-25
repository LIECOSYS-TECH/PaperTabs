// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import xyz.liecosys.papertabs.ui.components.KeyShortcuts
import xyz.liecosys.papertabs.ui.components.rememberNow
import android.content.res.Resources
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.ui.components.BarHeight
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperBottomBar
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenu
import xyz.liecosys.papertabs.ui.components.PaperMenuPages
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.ProgressMessage
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.aboveSharedPages
import xyz.liecosys.papertabs.ui.components.awaitHold
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.components.sharedSource
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.security.FirstFrameHold
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens


private val CardHeight = 196.dp

private val IdsSaver = Saver<Set<Long>, LongArray>(save = { it.toLongArray() }, restore = { it.toSet() })

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainBoardScreen(
    viewModel: MainBoardViewModel,
    onOpenNote: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onBackUp: () -> Unit = {},
    onOpenTrash: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isListView by FontStyleStore.isListView.collectAsStateWithLifecycle()
    val gridState = rememberLazyStaggeredGridState()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val isWideScreen = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    var activeFolderFilter by rememberSaveable(stateSaver = FolderFilterSaver) { mutableStateOf<FolderFilter>(FolderFilter.All) }
    val sortKey by FontStyleStore.boardSort.collectAsStateWithLifecycle()
    val sortMode = BoardSortMode.of(sortKey)
    val justEdited by viewModel.justEdited.collectAsStateWithLifecycle()
    val placing by viewModel.placing.collectAsStateWithLifecycle()
    var filterType by rememberSaveable { mutableStateOf(BoardFilterType.ALL) }
    var filterColorHex by rememberSaveable { mutableStateOf<String?>(null) }
    var isMenuOpen by rememberSaveable { mutableStateOf(false) }
    var showsSorting by rememberSaveable { mutableStateOf(false) }
    var showsColors by remember { mutableStateOf(false) }
    var showRemindersDialog by remember { mutableStateOf(false) }
    var showExportMdWarning by remember { mutableStateOf(false) }
    var fileProblems by remember { mutableStateOf(emptyList<FileProblem>()) }
    var showMoveToFolderDialog by remember { mutableStateOf(false) }

    val importTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val folderId = (activeFolderFilter as? FolderFilter.Folder)?.folderId
        AppLockSession.whenUnlocked {
            scope.launch {
                val progress = ProgressMessage("import-files")
                runCatching {
                    viewModel.importFiles(viewModel.fileImport(context), uris, folderId) { done, total ->
                        progress.show(resources.getString(R.string.importing_files, done, total))
                    }
                }.onSuccess { report ->
                    val problems = report.problems
                    val only = report.noteIds.singleOrNull()
                    progress.finish(
                        message = importMessage(resources, report),
                        tone = if (problems.isEmpty()) SonarTone.SUCCESS else SonarTone.WARNING,
                        actionLabel = when {
                            problems.size > 1 -> resources.getString(R.string.see_why)
                            problems.isEmpty() && only != null -> resources.getString(R.string.open)
                            else -> null
                        },
                        onAction = { if (problems.size > 1) fileProblems = problems else only?.let(onOpenNote) }
                    )
                }.onFailure {
                    if (it is CancellationException) throw it
                    progress.finish(resources.getString(R.string.import_failed), SonarTone.DESTRUCTIVE)
                }
            }
        }
    }

    val exportMdZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        AppLockSession.whenUnlocked {
            val activity = context as? FragmentActivity
            when {
                viewModel.uiState.value.notes.none { it.note.isLocked } -> viewModel.exportMarkdown(context, uri, withLocked = true)
                activity == null || !BiometricHelper.canAuthenticate(context) -> viewModel.exportMarkdown(context, uri, withLocked = false)
                else -> BiometricHelper.authenticate(
                    activity = activity,
                    title = resources.getString(R.string.export_locked_title),
                    subtitle = resources.getString(R.string.export_locked_reason),
                    requireLockedKey = true,
                    onSuccess = { viewModel.exportMarkdown(context, uri, withLocked = true) },
                    onError = { viewModel.exportMarkdown(context, uri, withLocked = false) }
                )
            }
        }
    }

    var draggingNoteId by remember { mutableStateOf<Long?>(null) }
    var heldNoteId by remember { mutableStateOf<Long?>(null) }
    var dragStartSlot by remember { mutableStateOf(Offset.Zero) }
    var dragTotal by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(draggingNoteId) {
        val activeId = draggingNoteId ?: return@LaunchedEffect
        while (draggingNoteId == activeId) {
            val layout = gridState.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.key == activeId }
            if (item != null) {
                val itemTop = dragStartSlot.y + dragTotal.y
                val itemBottom = itemTop + item.size.height
                val edgeThreshold = 120f
                val delta = when {
                    itemTop < layout.viewportStartOffset + edgeThreshold -> -24f
                    itemBottom > layout.viewportEndOffset - layout.afterContentPadding - edgeThreshold -> 24f
                    else -> 0f
                }
                if (delta != 0f) gridState.scrollBy(delta)
            }
            kotlinx.coroutines.delay(16L)
        }
    }
    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var beganByHold by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable(stateSaver = IdsSaver) { mutableStateOf(emptySet()) }
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    val searchQuery by viewModel.searchText.collectAsStateWithLifecycle()
    var startsSearch by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(uiState.isLoaded, uiState.folders) {
        val open = activeFolderFilter as? FolderFilter.Folder ?: return@LaunchedEffect
        if (uiState.isLoaded && uiState.folders.none { it.id == open.folderId }) activeFolderFilter = FolderFilter.All
    }

    val exitSelection = {
        isSelectionMode = false
        showsColors = false
        selectedIds = emptySet()
    }

    fun toggleSelected(noteId: Long) {
        selectedIds = if (noteId in selectedIds) selectedIds - noteId else selectedIds + noteId
        if (selectedIds.isEmpty() && beganByHold) exitSelection()
    }

    val closeSearch = {
        focusManager.clearFocus()
        isSearchActive = false
        viewModel.searchText.value = ""
    }

    val hideLockedTitles by FontStyleStore.hideLockedTitles.collectAsStateWithLifecycle()
    val now = if (filterType == BoardFilterType.OVERDUE) rememberNow() else 0L
    val hits by viewModel.searchHits.collectAsStateWithLifecycle()
    val query = if (isSearchActive && searchQuery.isNotBlank()) hits.query else ""
    val chosenView = BoardView(activeFolderFilter, sortMode, filterType, filterColorHex)
    val pages = rememberBoardPages(chosenView, gridState)
    val view = pages.shown
    val displayedNotes = remember(now, uiState.notes, uiState.folders, view, query, hits, hideLockedTitles, justEdited, placing) {
        var list = when (val f = view.folder) {
            is FolderFilter.All -> uiState.notes
            is FolderFilter.Unfiled -> uiState.notes.filter { it.note.folderId == null }
            is FolderFilter.Folder -> {
                val childIds = uiState.folders.filter { it.parentId == f.folderId }.map { it.id }.toSet()
                val validIds = childIds + f.folderId
                uiState.notes.filter { it.note.folderId in validIds }
            }
        }
        list = when (view.type) {
            BoardFilterType.ALL -> list
            BoardFilterType.CHECKLISTS -> list.filter { item ->
                item.lines.any { it.isChecklist || it.lineType == NoteLineEntity.TYPE_CHECKBOX }
            }
            BoardFilterType.REMINDERS -> list.filter { it.note.reminderAt != null }
            BoardFilterType.OVERDUE -> list.filter { it.note.isOverdue(now) }
        }
        if (view.colorKey != null) {
            list = list.filter { it.note.colorHex.equals(view.colorKey, ignoreCase = true) }
        }
        if (query.isNotEmpty()) {
            list = list.filter { it.note.id in hits.noteIds }
        }
        val order = placing?.takeIf { view.sort == BoardSortMode.NEWEST }?.withIndex()?.associate { it.value to it.index }
        if (order == null) list.inOrderOf(view.sort, hideLockedTitles, justEdited) else list.sortedBy { order[it.note.id] ?: -1 }
    }

    val hasPinned = displayedNotes.any { it.note.isPinned }
    val pinnedCount = if (hasPinned) displayedNotes.indexOfLast { it.note.isPinned } + 1 else 0
    val isSplit = hasPinned && pinnedCount < displayedNotes.size
    val placeOf = { index: Int -> index + (if (hasPinned) 1 else 0) + (if (isSplit && index >= pinnedCount) 1 else 0) }
    SideEffect {
        val noteId = viewModel.takeReturn() ?: return@SideEffect
        val index = displayedNotes.indexOfFirst { it.note.id == noteId }
        if (sortMode == BoardSortMode.NEWEST && index != -1 && placeOf(index) < gridState.firstVisibleItemIndex) {
            gridState.requestScrollToItem(placeOf(index))
        }
    }

    val newNoteId by viewModel.newNoteId.collectAsStateWithLifecycle()
    LaunchedEffect(newNoteId, displayedNotes) {
        val place = displayedNotes.indexOfFirst { it.note.id == newNoteId }
        if (place == -1) return@LaunchedEffect
        val index = placeOf(place)
        snapshotFlow { gridState.layoutInfo.totalItemsCount }.first { it > index }
        val row = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (row == null || row.offset.y < 0) gridState.animateScrollToItem(index)
        viewModel.showWhenReady(null)
    }

    BackHandler(enabled = isSearchActive || isSelectionMode || activeFolderFilter !is FolderFilter.All) {
        when {
            isSearchActive -> closeSearch()
            isSelectionMode -> exitSelection()
            else -> activeFolderFilter = FolderFilter.All
        }
    }

    LaunchedEffect(displayedNotes, isSelectionMode, uiState.isLoaded) {
        if (!uiState.isLoaded || selectedIds.isEmpty()) return@LaunchedEffect
        val shown = displayedNotes.mapTo(HashSet()) { it.note.id }
        if (!shown.containsAll(selectedIds)) selectedIds = selectedIds.intersect(shown)
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) snapshotFlow { gridState.isScrollInProgress }.collect { if (it) keyboard?.hide() }
    }

    DisposableEffect(Unit) {
        onDispose { PaperSonarController.rest(viewModel) }
    }
    DisposableEffect(Unit) {
        onDispose { if (draggingNoteId != null) viewModel.cancelDragOrder() }
    }

    val dismissEmptySearchModifier = if (isSearchActive && searchQuery.isEmpty()) {
        Modifier.pointerInput(Unit) { detectTapGestures { closeSearch() } }
    } else {
        Modifier
    }

    val folderToOpen by viewModel.folderToOpen.collectAsStateWithLifecycle()
    LaunchedEffect(folderToOpen) {
        activeFolderFilter = FolderFilter.Folder(folderToOpen ?: return@LaunchedEffect)
        viewModel.folderToOpen.value = null
    }

    val drawerContentBlock: @Composable () -> Unit = {
        FolderDrawerContent(
            folders = uiState.folders,
            noteCount = uiState.notes.size,
            counts = uiState.counts,
            activeFilter = activeFolderFilter,
            onSelectFilter = { filter ->
                activeFolderFilter = filter
                if (!isWideScreen) scope.launch { drawerState.close() }
            },
            trashCount = uiState.trashedNotes.size,
            onCreateFolder = { name, parentId, onFailed, onSaved -> viewModel.createFolder(name, parentId, onFailed) { onSaved() } },
            onRenameFolder = viewModel::renameFolder,
            onArrangeFolders = viewModel::arrangeFolders,
            onDeleteFolder = { id, notesGo ->
                val delete = {
                    if ((activeFolderFilter as? FolderFilter.Folder)?.folderId == id) {
                        activeFolderFilter = FolderFilter.All
                    }
                    viewModel.trashFolder(id, notesGo)
                }
                if (notesGo != NotesGo.ToTrash || !folderHoldsLockedNote(id, uiState.folders, uiState.notes)) {
                    delete()
                } else {
                    val activity = context as? FragmentActivity
                    BiometricHelper.authenticate(
                        activity = activity,
                        title = resources.getString(R.string.trash_locked),
                        subtitle = resources.getString(R.string.verify_trash_locked),
                        onSuccess = delete
                    )
                }
            },
            onOpenReminders = {
                if (!isWideScreen) scope.launch { drawerState.close() }
                showRemindersDialog = true
            },
            onOpenTrash = onOpenTrash,
            onImportTextOrMarkdown = {
                if (!isWideScreen) scope.launch { drawerState.close() }
                AppLockSession.beginBriefExit()
                importTextLauncher.launch(arrayOf("text/plain", "text/markdown", "text/x-markdown"))
            },
            onExportMarkdownZip = {
                if (!isWideScreen) scope.launch { drawerState.close() }
                showExportMdWarning = true
            }
        )
    }

    val withLocked: (String, String, () -> Unit) -> Unit = { title, reason, action ->
        if (uiState.notes.none { it.note.id in selectedIds && it.note.isLocked }) {
            action()
        } else {
            BiometricHelper.authenticate(context as? FragmentActivity, title = title, subtitle = reason, onSuccess = action)
        }
    }
    val pinsSelected = uiState.notes.any { it.note.id in selectedIds && !it.note.isPinned }
    val pinSelected: () -> Unit = {
        withLocked(
            resources.getString(R.string.change_locked),
            resources.getString(R.string.verify_change_locked)
        ) {
            val count = selectedIds.size
            offerUndo(
                resources,
                resources.getQuantityString(if (pinsSelected) R.plurals.pinned_notes else R.plurals.unpinned_notes, count, count),
                viewModel.bulkSetPinned(selectedIds, pinsSelected),
                if (pinsSelected) PaperIcons.MorphPinOn else PaperIcons.MorphPinOff
            )
            exitSelection()
        }
    }
    val trashSelected: () -> Unit = {
        if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        withLocked(
            resources.getString(R.string.trash_locked),
            resources.getString(R.string.verify_trash_locked)
        ) {
            viewModel.trash(selectedIds)
            exitSelection()
        }
    }
    val startSelecting: () -> Unit = {
        if (searchQuery.isBlank()) closeSearch()
        isMenuOpen = false
        isSelectionMode = true
        beganByHold = false
        selectedIds = emptySet()
    }
    val openFolderName = (activeFolderFilter as? FolderFilter.Folder)?.let { open ->
        uiState.folders.firstOrNull { it.id == open.folderId }?.name
    }
    val shownIds = displayedNotes.map { it.note.id }
    val currentShownIds by rememberUpdatedState(shownIds)
    val placeName = if (activeFolderFilter is FolderFilter.Unfiled) stringResource(R.string.without_folder) else openFolderName
    fun newNote() {
        if (filterType == BoardFilterType.REMINDERS || filterType == BoardFilterType.OVERDUE) {
            filterType = BoardFilterType.ALL
            PaperSonarController.show(resources.getString(R.string.filter_removed))
        }
        viewModel.createNewNote(
            folderId = (activeFolderFilter as? FolderFilter.Folder)?.folderId,
            colorHex = filterColorHex,
            asChecklist = filterType == BoardFilterType.CHECKLISTS,
            onCreated = { newId ->
                NoteTransitionKeys.fabNoteId = newId
                onOpenNote(newId)
            }
        )
    }
    KeyShortcuts.ForBoard(
        onNewNote = ::newNote,
        onSearch = {
            if (uiState.notes.isNotEmpty() && !isSelectionMode && !isSearchActive) {
                startsSearch = true
                isSearchActive = true
            }
        }
    )
    val currentSort by rememberUpdatedState(sortMode)
    fun dragOver(noteId: Long, targetId: Long) {
        if (currentSort == BoardSortMode.NEWEST) viewModel.placeNoteInDrag(noteId, targetId, currentShownIds) else viewModel.moveNoteInDrag(noteId, targetId)
    }
    fun drop(noteId: Long) {
        if (currentSort == BoardSortMode.NEWEST) viewModel.commitPlace(noteId) else viewModel.commitDragOrder(currentShownIds)
    }
    fun mover(note: NoteWithLines, by: Int): (() -> Unit)? {
        val next = displayedNotes.getOrNull(displayedNotes.indexOf(note) + by)?.takeIf { it.note.isPinned == note.note.isPinned } ?: return null
        return {
            dragOver(note.note.id, next.note.id)
            drop(note.note.id)
        }
    }

    val offerManual = {
        PaperSonarController.show(
            message = resources.getString(R.string.reorder_needs_manual),
            actionLabel = resources.getString(R.string.switch_order),
            onAction = { FontStyleStore.setBoardSort(context, BoardSortMode.MANUAL.name) },
            key = "reorder-needs-manual"
        )
    }
    val hasActiveFilter = sortMode != BoardSortMode.NEWEST || filterType != BoardFilterType.ALL || filterColorHex != null
    val density = LocalDensity.current
    val navigationHeight = with(density) { screenInsets().getBottom(this).toDp() }
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val keyboardHeight by produceState(0, density) {
        snapshotFlow { ime.getBottom(density) to imeTarget.getBottom(density) }.collect { (now, target) -> if (now == target) value = now }
    }
    val belowNotes = maxOf(navigationHeight, with(density) { keyboardHeight.toDp() }) + BarHeight + 24.dp

    val boardBody: @Composable (Modifier) -> Unit = { bodyModifier ->
    Box(modifier = bodyModifier.background(PaperPalette.BoardCanvas)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        ) {
            val isWideText = density.fontScale >= 1.8f
            Column(Modifier.aboveSharedPages()) {
            BoardTopRow(
                title = when {
                    isSelectionMode && isWideText -> "${selectedIds.size}"
                    isSelectionMode -> stringResource(R.string.selected_count, selectedIds.size)
                    activeFolderFilter is FolderFilter.Unfiled -> stringResource(R.string.unfiled)
                    else -> openFolderName ?: stringResource(R.string.board_title)
                },
                count = if (query.isNotEmpty() && hits.isStillLoading) {
                    stringResource(R.string.still_loading)
                } else if (query.isNotEmpty()) {
                    pluralStringResource(R.plurals.matches, displayedNotes.size, displayedNotes.size)
                } else if (displayedNotes.isEmpty()) {
                    stringResource(R.string.no_notes)
                } else {
                    pluralStringResource(R.plurals.notes_count, displayedNotes.size, displayedNotes.size)
                },
                saysCount = query.isNotEmpty(),
                start = if (isWideScreen && !isSelectionMode) {
                    null
                } else {
                    {
                        val isDrawerOpening = drawerState.targetValue == DrawerValue.Open
                        PaperRoundButton(
                            icon = if (isSelectionMode || isDrawerOpening) PaperIcons.MorphCloseX else PaperIcons.MorphMenu,
                            label = stringResource(
                                when {
                                    isSelectionMode -> R.string.cancel_selection
                                    isDrawerOpening -> R.string.close_menu
                                    else -> R.string.folders_and_menu
                                }
                            ),
                            onClick = { if (isSelectionMode) exitSelection() else scope.launch { drawerState.open() } }
                        )
                    }
                },
                end = {
                    if (isSelectionMode) {
                        val allSelected = displayedNotes.isNotEmpty() && selectedIds.size == displayedNotes.size
                        SelectAllButton(allSelected) {
                            selectedIds = if (allSelected) emptySet() else displayedNotes.map { it.note.id }.toSet()
                        }
                    } else {
                        PaperRoundButton(
                            icon = PaperIcons.MorphMore,
                            label = stringResource(R.string.more_options),
                            modifier = Modifier.sharedSource("settings"),
                            hasDot = hasActiveFilter,
                            onClick = {
                                keyboard?.hide()
                                showsSorting = false
                                isMenuOpen = true
                            }
                        )
                    }
                }
            )
            val remove = stringResource(R.string.remove)
            ActiveChips(
                buildList {
                    if (isSelectionMode && isSearchActive && searchQuery.isNotBlank()) {
                        add(ActiveChip(stringResource(R.string.search_chip, searchQuery.trim()), stringResource(R.string.close_search), closeSearch))
                    }
                    if (sortMode != BoardSortMode.NEWEST) {
                        add(ActiveChip(stringResource(sortMode.label), remove) { FontStyleStore.setBoardSort(context, BoardSortMode.NEWEST.name) })
                    }
                    if (filterType != BoardFilterType.ALL) {
                        add(ActiveChip(stringResource(filterType.label), remove) { filterType = BoardFilterType.ALL })
                    }
                    PaperPalette.PastelSwatches.firstOrNull { it.storedKey.equals(filterColorHex, ignoreCase = true) }?.let {
                        add(ActiveChip(stringResource(it.label), remove) { filterColorHex = null })
                    }
                }
            )
            }

            BoardOffer(
                notes = uiState.notes,
                isQuiet = isSelectionMode || isSearchActive || filterType != BoardFilterType.ALL || filterColorHex != null,
                onBackUp = onBackUp
            )

            if (!uiState.isLoaded || (displayedNotes.isEmpty() && query.isNotEmpty() && hits.isStillLoading)) {
                OpeningNotes()
            } else if (displayedNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(dismissEmptySearchModifier)
                        .padding(28.dp)
                        .padding(bottom = belowNotes),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyBoard(
                        kind = when {
                            query.isNotEmpty() -> EmptyKind.Search(query, placeName)
                            filterType != BoardFilterType.ALL || filterColorHex != null -> EmptyKind.Filter
                            activeFolderFilter is FolderFilter.Folder -> EmptyKind.Folder
                            activeFolderFilter is FolderFilter.Unfiled -> EmptyKind.Unfiled
                            else -> EmptyKind.Board
                        },
                        canSearchAll = activeFolderFilter !is FolderFilter.All || filterType != BoardFilterType.ALL || filterColorHex != null,
                        onSearchAll = {
                            activeFolderFilter = FolderFilter.All
                            filterType = BoardFilterType.ALL
                            filterColorHex = null
                        },
                        onNewNote = ::newNote,
                        onImport = {
                            AppLockSession.beginBriefExit()
                            importTextLauncher.launch(arrayOf("text/plain", "text/markdown", "text/x-markdown"))
                        },
                        onRestore = onBackUp
                    )
                }
            } else {
                val cardHeight = if (isListView) null else CardHeight * LocalDensity.current.fontScale.coerceAtLeast(1f)
                LazyVerticalStaggeredGrid(
                    state = gridState,
                    columns = if (isListView) StaggeredGridCells.Fixed(1) else StaggeredGridCells.Adaptive(150.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = belowNotes
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 0.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = pages.alpha }
                        .then(if (isListView) Modifier.paperPageWidth(672.dp) else Modifier)
                        .then(dismissEmptySearchModifier)
                ) {
                    if (hasPinned) {
                        item(key = "pinned", span = StaggeredGridItemSpan.FullLine, contentType = "label") {
                            Text(
                                text = stringResource(R.string.pinned),
                                style = MaterialTheme.typography.titleSmall,
                                color = PaperPalette.MutedOliveTaupe,
                                modifier = Modifier.animateItem().padding(start = 4.dp, top = 4.dp).semantics { heading() }
                            )
                        }
                    }
                    val card: @Composable LazyStaggeredGridItemScope.(NoteWithLines) -> Unit = { noteWithLines ->
                        val noteId = noteWithLines.note.id
                        val isDragging = draggingNoteId == noteId
                        val isSelected = isSelectionMode && noteId in selectedIds
                        val dragScale by animateFloatAsState(
                            targetValue = if (isDragging) 1.04f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "dragScale"
                        )

                        val canDrag = !isSelectionMode && (!isSearchActive || searchQuery.isBlank()) && sortMode.canArrange && filterType == BoardFilterType.ALL && filterColorHex == null
                        val offersManual = !isSelectionMode && !isSearchActive && !sortMode.canArrange && displayedNotes.size > 1
                        val dragHandle = if (canDrag) {
                            val coords = remember(noteId) { arrayOfNulls<LayoutCoordinates>(1) }
                            Modifier
                                .onGloballyPositioned { coords[0] = it }
                                .pointerInput(noteId) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        var moved = false
                                        try {
                                            heldNoteId = noteId
                                            val held = awaitHold(down) ?: return@awaitEachGesture
                                            val handle = coords[0] ?: return@awaitEachGesture
                                            val start = gridState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == noteId } ?: return@awaitEachGesture
                                            dragStartSlot = Offset(start.offset.x.toFloat(), start.offset.y.toFloat())
                                            dragTotal = Offset.Zero
                                            draggingNoteId = noteId
                                            if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            var lastRoot = handle.localToRoot(held)
                                            var lastSwapAtMs = 0L
                                            while (true) {
                                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                                val rootNow = handle.localToRoot(change.position)
                                                change.consume()
                                                if (!change.pressed) break
                                                dragTotal += rootNow - lastRoot
                                                lastRoot = rootNow

                                                val layout = gridState.layoutInfo
                                                val me = layout.visibleItemsInfo.firstOrNull { it.key == noteId } ?: continue
                                                val nowMs = android.os.SystemClock.uptimeMillis()
                                                if (nowMs - lastSwapAtMs < 90L) continue
                                                val top = dragStartSlot + dragTotal
                                                val target = layout.visibleItemsInfo.firstOrNull { candidate ->
                                                    candidate.key != noteId && isPointInside(
                                                        x = top.x + me.size.width / 2f,
                                                        y = top.y + me.size.height / 2f,
                                                        offset = candidate.offset,
                                                        size = candidate.size
                                                    )
                                                }
                                                val targetId = target?.key as? Long ?: continue
                                                lastSwapAtMs = nowMs
                                                if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                dragOver(noteId, targetId)
                                                moved = true
                                            }
                                        } finally {
                                            heldNoteId = null
                                            if (draggingNoteId == noteId) {
                                                draggingNoteId = null
                                                dragTotal = Offset.Zero
                                                if (moved) drop(noteId) else viewModel.cancelDragOrder()
                                            }
                                        }
                                    }
                                }
                        } else {
                            null
                        }

                        Box(
                            modifier = Modifier
                                .then(if (!isDragging && !pages.isTurning) Modifier.animateItem() else Modifier)
                                .zIndex(if (isDragging) 1f else 0f)
                        ) {
                        PaperNoteCard(
                            noteWithLines = noteWithLines,
                            isDragging = isDragging || heldNoteId == noteId,
                            isSelected = isSelected,
                            searchQuery = if (isSearchActive) searchQuery.trim() else "",
                            dragHandle = dragHandle,
                            isSelecting = isSelectionMode,
                            height = cardHeight,
                            onHandleHold = if (offersManual) offerManual else null,
                            onMoveUp = if (canDrag) mover(noteWithLines, -1) else null,
                            onMoveDown = if (canDrag) mover(noteWithLines, 1) else null,
                            ignoreLongPress = { heldNoteId == noteId || draggingNoteId == noteId },
                            onLongClick = {
                                if (!isSelectionMode) {
                                    isSelectionMode = true
                                    beganByHold = true
                                    selectedIds = setOf(noteId)
                                } else {
                                    toggleSelected(noteId)
                                }
                            },
                            onClick = {
                                if (isSelectionMode) {
                                    if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    toggleSelected(noteId)
                                } else if (noteWithLines.note.isLocked) {
                                    val activity = context as? FragmentActivity
                                    BiometricHelper.authenticate(
                                        activity = activity,
                                        title = resources.getString(R.string.unlock_note),
                                        subtitle = resources.getString(R.string.verify_open_note),
                                        requireLockedKey = true,
                                        onSuccess = { onOpenNote(noteId) }
                                    )
                                } else {
                                    onOpenNote(noteId)
                                }
                            },
                            modifier = Modifier.graphicsLayer {
                                scaleX = dragScale
                                scaleY = dragScale
                                if (isDragging) {
                                    val slot = gridState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.key == noteId }?.offset
                                    if (slot != null) {
                                        translationX = dragStartSlot.x + dragTotal.x - slot.x.toFloat()
                                        translationY = dragStartSlot.y + dragTotal.y - slot.y.toFloat()
                                    }
                                }
                            }
                        )
                        }
                    }
                    items(displayedNotes.take(pinnedCount), key = { it.note.id }, contentType = { "note_card" }) { card(it) }
                    if (isSplit) {
                        item(key = "others", span = StaggeredGridItemSpan.FullLine, contentType = "label") {
                            Text(
                                text = stringResource(R.string.other_notes),
                                style = MaterialTheme.typography.titleSmall,
                                color = PaperPalette.MutedOliveTaupe,
                                modifier = Modifier.animateItem().padding(start = 4.dp, top = 16.dp).semantics { heading() }
                            )
                        }
                    }
                    items(displayedNotes.drop(pinnedCount), key = { it.note.id }, contentType = { "note_card" }) { card(it) }
                }
            }
        }
        PaperBottomBar(
            modifier = Modifier.align(Alignment.BottomCenter).aboveSharedPages(slides = true),
            onHeight = { PaperSonarController.liftAbove(it + 8.dp, viewModel) }
        ) {
            val startSearching = {
                startsSearch = true
                isSearchActive = true
            }
            LaunchedEffect(isSearchActive) {
                if (startsSearch) searchFocus.requestFocus()
                startsSearch = false
            }
            if (uiState.notes.isNotEmpty() || isSearchActive) BoardBar(isSelectionMode, startSearching.takeUnless { isSearchActive }) { isSelecting ->
            if (isSelecting) {
                SelectionBar(
                    hasSelection = selectedIds.isNotEmpty(),
                    showsColors = showsColors,
                    pins = pinsSelected || selectedIds.isEmpty(),
                    onColors = { showsColors = !showsColors },
                    onColor = { swatch ->
                        val count = selectedIds.size
                        offerUndo(
                            resources,
                            resources.getQuantityString(R.plurals.recolored_notes, count, count),
                            viewModel.bulkUpdateColor(selectedIds, swatch.storedKey)
                        )
                        exitSelection()
                    },
                    onMove = { showMoveToFolderDialog = true },
                    onPin = pinSelected,
                    onTrash = trashSelected
                )
            } else {
                SearchPill(
                    hint = placeName?.let { stringResource(R.string.search_in, it) } ?: stringResource(R.string.search_notes),
                    isOpen = isSearchActive,
                    query = searchQuery,
                    focus = searchFocus,
                    onFocus = {
                        searchFocus.requestFocus()
                        keyboard?.show()
                    },
                    onQuery = { viewModel.searchText.value = it.replace('\n', ' ') },
                    onDone = { keyboard?.hide() },
                    onClose = closeSearch
                )
            }
            }
                AnimatedVisibility(
                    visible = !isSearchActive && !isSelectionMode,
                    enter = expandHorizontally(PaperMotion.move(), Alignment.End, clip = false) + fadeIn(PaperMotion.fade()),
                    exit = shrinkHorizontally(PaperMotion.move(), Alignment.End, clip = false) + fadeOut(PaperMotion.fade())
                ) {
                    Row {
                        Spacer(Modifier.width(12.dp))
                        NewNoteButton(
                            onClick = ::newNote,
                            modifier = Modifier.sharedSource("fab")
                        )
                    }
                }
        }
        PaperMenu(
            isOpen = isMenuOpen,
            title = stringResource(R.string.more_options),
            onClose = { isMenuOpen = false },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.End))
                .padding(top = 50.dp, end = 4.dp),
            onBack = { showsSorting = false }.takeIf { showsSorting },
            hasPages = true
        ) {
            PaperMenuPages(showsSorting, stringResource(R.string.sort_and_filter), PaperIcons.MorphSort, { showsSorting = false }) { isSorting ->
                if (isSorting) {
                    SortAndFilter(
                        sort = sortMode,
                        onSort = { FontStyleStore.setBoardSort(context, it.name) },
                        type = filterType,
                        onType = { filterType = it },
                        colorKey = filterColorHex,
                        onColor = { filterColorHex = it }
                    )
                } else {
                    BoardMenuRows(
                        hasNotes = uiState.notes.isNotEmpty(),
                        isListView = isListView,
                        onSortAndFilter = { showsSorting = true },
                        onSwitchView = {
                            FontStyleStore.setListView(context, !isListView)
                            isMenuOpen = false
                        },
                        onSelect = startSelecting,
                        onSettings = {
                            isMenuOpen = false
                            onOpenSettings()
                        }
                    )
                }
            }
        }
    }
    }

    if (isWideScreen) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Start))
                    .width(248.dp)
                    .background(PaperPalette.BoardCanvas)
            ) {
                drawerContentBlock()
            }
            boardBody(Modifier.weight(1f).consumeWindowInsets(screenInsets().only(WindowInsetsSides.Start)))
        }
    } else {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerState = drawerState,
                    drawerContainerColor = PaperPalette.BoardCanvas,
                    modifier = Modifier.width(min(320, LocalConfiguration.current.screenWidthDp - 56).dp)
                ) {
                    drawerContentBlock()
                }
            }
        ) {
            boardBody(Modifier.fillMaxSize())
        }
    }

    if (showRemindersDialog) {
        RemindersOverviewDialog(
            notes = uiState.notes,
            onOpenNote = { item ->
                if (item.note.isLocked) {
                    val activity = context as? FragmentActivity
                    BiometricHelper.authenticate(
                        activity = activity,
                        title = resources.getString(R.string.unlock_note),
                        subtitle = resources.getString(R.string.verify_open_note),
                        requireLockedKey = true,
                        onSuccess = { onOpenNote(item.note.id) }
                    )
                } else {
                    onOpenNote(item.note.id)
                }
            },
            onDone = viewModel::finishReminder,
            onSnooze = viewModel::snoozeReminder,
            onCancelSnooze = viewModel::cancelSnooze,
            onDismiss = { showRemindersDialog = false }
        )
    }

    if (showExportMdWarning) {
        val lockedCount = uiState.notes.count { it.note.isLocked }
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { showExportMdWarning = false },
            title = { Text(pluralStringResource(R.plurals.export_plain_title, uiState.notes.size, uiState.notes.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.export_plain_about), style = MaterialTheme.typography.bodyMedium)
                    if (lockedCount > 0) {
                        Text(
                            pluralStringResource(R.plurals.export_plain_locked, lockedCount, lockedCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = PaperPalette.DeleteIconTint
                        )
                    }
                    PaperButton(
                        onClick = {
                            showExportMdWarning = false
                            onBackUp()
                        }
                    ) { Text(stringResource(R.string.backup_instead)) }
                }
            },
            confirmButton = {
                PaperButton(
                    primary = true,
                    enabled = uiState.notes.isNotEmpty(),
                    onClick = {
                        showExportMdWarning = false
                        AppLockSession.beginBriefExit()
                        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
                        exportMdZipLauncher.launch("PaperTabs-Markdown-$stamp.zip")
                    }
                ) { Text(stringResource(R.string.export_plain)) }
            },
            dismissButton = {
                PaperButton(onClick = { showExportMdWarning = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (fileProblems.isNotEmpty()) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { fileProblems = emptyList() },
            title = { Text(stringResource(R.string.file_problems)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    fileProblems.forEach { problem ->
                        Column {
                            Text(problem.name, style = MaterialTheme.typography.titleSmall)
                            Text(problem.reason, style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
                        }
                    }
                }
            },
            confirmButton = {
                PaperButton(primary = true, onClick = { fileProblems = emptyList() }) { Text(stringResource(R.string.close)) }
            }
        )
    }

    if (showMoveToFolderDialog) {
        val moveTo: (Long?, String) -> Unit = { folderId, name ->
            val count = selectedIds.size
            offerUndo(
                resources,
                movedMessage(resources, count, folderId, name),
                viewModel.bulkSetNoteFolder(selectedIds, folderId)
            )
        }
        val chosen = uiState.notes.filter { it.note.id in selectedIds }.map { it.note.folderId }.distinct()
        val finishMove: (Long?, String) -> Unit = { folderId, name ->
            moveTo(folderId, name)
            showMoveToFolderDialog = false
            exitSelection()
        }
        MoveToFolderSheet(
            folders = uiState.folders,
            current = chosen.singleOrNull()?.let(::CurrentFolder) ?: CurrentFolder(null).takeIf { chosen.size == 1 },
            onMove = finishMove,
            onMoveToNew = { name -> viewModel.createFolder(name) { finishMove(it, name) } },
            onDismiss = { showMoveToFolderDialog = false }
        )
    }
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

private fun isPointInside(
    x: Float,
    y: Float,
    offset: IntOffset,
    size: IntSize
): Boolean {
    return x >= offset.x &&
        x <= offset.x + size.width &&
        y >= offset.y &&
        y <= offset.y + size.height
}

@Composable
private fun OpeningNotes() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(FirstFrameHold.MAX_HOLD_MS)
        visible = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "openingNotes"
    )
    if (!visible) return
    val spin by rememberInfiniteTransition(label = "openingSpin").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1000, easing = LinearEasing)),
        label = "openingSpinAngle"
    )
    val reducedMotion = rememberReducedMotion()
    Column(
        modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        MorphIcon(
            icon = PaperIcons.MorphLoader,
            contentDescription = null,
            tint = PaperPalette.MutedOliveTaupe,
            modifier = Modifier.size(PaperTokens.IconLarge).graphicsLayer { rotationZ = if (reducedMotion) 0f else spin }
        )
        Text(
            text = stringResource(R.string.opening_notes),
            style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe)
        )
    }
}

internal fun folderHoldsLockedNote(folderId: Long, folders: List<FolderEntity>, notes: List<NoteWithLines>): Boolean {
    val inside = mutableSetOf(folderId)
    while (folders.any { it.parentId in inside && inside.add(it.id) }) Unit
    return notes.any { it.note.isLocked && it.note.folderId in inside }
}

internal val FolderFilterSaver = Saver<FolderFilter, Long>(
    save = {
        when (it) {
            FolderFilter.All -> -1L
            FolderFilter.Unfiled -> -2L
            is FolderFilter.Folder -> it.folderId
        }
    },
    restore = {
        when (it) {
            -1L -> FolderFilter.All
            -2L -> FolderFilter.Unfiled
            else -> FolderFilter.Folder(it)
        }
    }
)
