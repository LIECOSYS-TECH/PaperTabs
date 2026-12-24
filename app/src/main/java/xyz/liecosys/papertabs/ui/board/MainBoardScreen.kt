// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.awaitHold
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import xyz.liecosys.papertabs.ui.security.FirstFrameHold
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import androidx.activity.compose.BackHandler
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.data.deleteDocumentIfEmpty
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import androidx.compose.ui.semantics.Role
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.components.sharedContainer
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import androidx.compose.animation.animateContentSize

private enum class BoardSortMode(val label: String) {
    MANUAL("Manual"),
    NEWEST("Newest"),
    OLDEST("Oldest"),
    TITLE_AZ("Title A–Z"),
    COLOR("Color")
}

private enum class BoardFilterType(val label: String) {
    ALL("All"),
    CHECKLISTS("Checklists"),
    REMINDERS("Reminders"),
    OVERDUE("Overdue")
}

@Composable
fun MainBoardScreen(
    viewModel: MainBoardViewModel,
    snackbarHostState: SnackbarHostState,
    onOpenNote: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isListView by FontStyleStore.isListView.collectAsStateWithLifecycle()
    val gridState = rememberLazyStaggeredGridState()
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isWideScreen = LocalConfiguration.current.screenWidthDp >= 600
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    var activeFolderFilter by rememberSaveable(stateSaver = FolderFilterSaver) { mutableStateOf<FolderFilter>(FolderFilter.All) }
    var sortMode by rememberSaveable { mutableStateOf(BoardSortMode.MANUAL) }
    var filterType by rememberSaveable { mutableStateOf(BoardFilterType.ALL) }
    var filterColorHex by rememberSaveable { mutableStateOf<String?>(null) }
    var showSortFilterBar by rememberSaveable { mutableStateOf(false) }
    var showRemindersDialog by remember { mutableStateOf(false) }
    var showExportMdWarning by remember { mutableStateOf(false) }
    var showMoveToFolderDialog by remember { mutableStateOf(false) }

    val importTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        AppLockSession.whenUnlocked { scope.launch {
            var importedCount = 0
            var rejectedCount = 0
            val targetFolderId = (activeFolderFilter as? FolderFilter.Folder)?.folderId
            withContext(Dispatchers.IO) {
                uris.take(20).forEach { uri ->
                    runCatching {
                        val name = resolveBoardImportName(context, uri)
                        val allowed = name.endsWith(".txt", ignoreCase = true) ||
                            name.endsWith(".md", ignoreCase = true)
                        if (!allowed) {
                            rejectedCount++
                            return@runCatching
                        }
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            input.readNBytes(512 * 1024 + 1)
                        } ?: return@runCatching
                        if (bytes.size > 512 * 1024) {
                            rejectedCount++
                            return@runCatching
                        }
                        val text = decodeSafePlainText(bytes)
                        if (text == null) {
                            rejectedCount++
                            return@runCatching
                        }
                        viewModel.importPlainOrMarkdownText(name, text, targetFolderId)
                        importedCount++
                    }
                }
            }
            when {
                importedCount > 0 && rejectedCount == 0 -> {
                    PaperSonarController.show(
                        message = "Imported $importedCount note${if (importedCount == 1) "" else "s"}",
                        tone = SonarTone.SUCCESS,
                        morphIcon = PaperIcons.MorphCheck
                    )
                }
                importedCount > 0 && rejectedCount > 0 -> {
                    PaperSonarController.show(
                        message = "Imported $importedCount note(s) · skipped $rejectedCount non-.txt/.md file(s)",
                        tone = SonarTone.NEUTRAL,
                        morphIcon = PaperIcons.MorphCheck
                    )
                }
                rejectedCount > 0 -> {
                    PaperSonarController.show(
                        message = "Skipped unsupported, oversized, or non-text file",
                        tone = SonarTone.DESTRUCTIVE,
                        morphIcon = PaperIcons.MorphCloseX
                    )
                }
            }
        } }
    }

    val exportMdZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val writeZip = { scope.launch {
            runCatching {
                val zipBytes = viewModel.exportAllMarkdownZip()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(zipBytes)
                        out.flush()
                    } ?: error("Unable to open destination file.")
                }
            }.onSuccess {
                PaperSonarController.show(
                    message = "Exported Markdown archive",
                    tone = SonarTone.SUCCESS,
                    morphIcon = PaperIcons.MorphCheck
                )
            }.onFailure { err ->
                withContext(Dispatchers.IO) { deleteDocumentIfEmpty(context, uri) }
                PaperSonarController.show(
                    message = err.message ?: "Export failed",
                    tone = SonarTone.WARNING
                )
            }
        } }
        AppLockSession.whenUnlocked {
            BiometricHelper.withLockedNotesOpen(
                activity = context as? FragmentActivity,
                needed = viewModel.uiState.value.notes.any { it.note.isLocked },
                title = "Export Markdown Archive",
                subtitle = "Verify your identity to export locked notes as plain text",
                onReady = { writeZip() },
                onDenied = { msg ->
                    scope.launch(Dispatchers.IO) { deleteDocumentIfEmpty(context, uri) }
                    PaperSonarController.show(message = msg, tone = SonarTone.WARNING)
                }
            )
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
                val edgeThreshold = 140f
                val delta = when {
                    itemTop < layout.viewportStartOffset + edgeThreshold -> -24f
                    itemBottom > layout.viewportEndOffset - edgeThreshold -> 24f
                    else -> 0f
                }
                if (delta != 0f) gridState.scrollBy(delta)
            }
            kotlinx.coroutines.delay(16L)
        }
    }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(uiState.isLoaded, uiState.folders) {
        val open = activeFolderFilter as? FolderFilter.Folder ?: return@LaunchedEffect
        if (uiState.isLoaded && uiState.folders.none { it.id == open.folderId }) activeFolderFilter = FolderFilter.All
    }

    val exitSelection = {
        isSelectionMode = false
        selectedIds = emptySet()
    }

    val closeSearch = {
        isSearchActive = false
        searchQuery = ""
    }

    val hideLockedTitles by FontStyleStore.hideLockedTitles.collectAsStateWithLifecycle()
    val displayedNotes = remember(
        uiState.notes,
        uiState.folders,
        activeFolderFilter,
        sortMode,
        filterType,
        filterColorHex,
        isSearchActive,
        searchQuery,
        hideLockedTitles
    ) {
        val now = System.currentTimeMillis()
        var list = when (val f = activeFolderFilter) {
            is FolderFilter.All -> uiState.notes
            is FolderFilter.Unfiled -> uiState.notes.filter { it.note.folderId == null }
            is FolderFilter.Folder -> {
                val childIds = uiState.folders.filter { it.parentId == f.folderId }.map { it.id }.toSet()
                val validIds = childIds + f.folderId
                uiState.notes.filter { it.note.folderId in validIds }
            }
        }
        list = when (filterType) {
            BoardFilterType.ALL -> list
            BoardFilterType.CHECKLISTS -> list.filter { item ->
                item.lines.any { it.isChecklist || it.lineType == NoteLineEntity.TYPE_CHECKBOX }
            }
            BoardFilterType.REMINDERS -> list.filter { it.note.reminderAt != null }
            BoardFilterType.OVERDUE -> list.filter {
                val r = it.note.reminderAt
                r != null && r <= now
            }
        }
        if (filterColorHex != null) {
            list = list.filter { it.note.colorHex.equals(filterColorHex, ignoreCase = true) }
        }
        val q = searchQuery.trim()
        if (isSearchActive && q.isNotEmpty()) {
            list = list.filter { item ->
                (!(hideLockedTitles && item.note.isLocked) && item.note.title.contains(q, ignoreCase = true)) ||
                    (!item.note.isLocked && item.lines.any { it.text.contains(q, ignoreCase = true) })
            }
        }
        when (sortMode) {
            BoardSortMode.MANUAL -> list
            BoardSortMode.NEWEST -> list.sortedWith(compareByDescending<NoteWithLines> { it.note.isPinned }.thenByDescending { it.note.updatedAt })
            BoardSortMode.OLDEST -> list.sortedWith(compareByDescending<NoteWithLines> { it.note.isPinned }.thenBy { it.note.updatedAt })
            BoardSortMode.TITLE_AZ -> list.sortedWith(byTitle(hideLockedTitles))
            BoardSortMode.COLOR -> list.sortedWith(compareByDescending<NoteWithLines> { it.note.isPinned }.thenBy { it.note.colorHex })
        }
    }

    BackHandler(enabled = isSelectionMode || isSearchActive) {
        if (isSelectionMode) exitSelection() else closeSearch()
    }

    val dismissEmptySearchModifier = Modifier.pointerInput(isSearchActive, searchQuery) {
        if (isSearchActive && searchQuery.isEmpty()) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                closeSearch()
            }
        }
    }

    val triggerExportMdZip = {
        val hasLocked = uiState.notes.any { it.note.isLocked }
        if (hasLocked) {
            showExportMdWarning = true
        } else {
            AppLockSession.beginBriefExit()
            exportMdZipLauncher.launch("PaperTabs-Markdown.zip")
        }
    }

    val drawerContentBlock: @Composable () -> Unit = {
        FolderDrawerContent(
            folders = uiState.folders,
            notes = uiState.notes,
            activeFilter = activeFolderFilter,
            onSelectFilter = { filter ->
                activeFolderFilter = filter
                if (!isWideScreen) scope.launch { drawerState.close() }
            },
            onCreateFolder = { name, parentId -> viewModel.createFolder(name, parentId) },
            onRenameFolder = { id, name -> viewModel.renameFolder(id, name) },
            onDeleteFolderMoveToRoot = { id ->
                if ((activeFolderFilter as? FolderFilter.Folder)?.folderId == id) {
                    activeFolderFilter = FolderFilter.All
                }
                viewModel.deleteFolderMoveToRoot(id)
            },
            onDeleteFolderMoveToParent = { id ->
                if ((activeFolderFilter as? FolderFilter.Folder)?.folderId == id) {
                    activeFolderFilter = FolderFilter.All
                }
                viewModel.deleteFolderMoveToParent(id)
            },
            onDeleteFolderAndTrashNotes = { id ->
                val deleteAll = {
                    if ((activeFolderFilter as? FolderFilter.Folder)?.folderId == id) {
                        activeFolderFilter = FolderFilter.All
                    }
                    viewModel.deleteFolderAndTrashNotes(id)
                }
                if (!folderHoldsLockedNote(id, uiState.folders, uiState.notes)) {
                    deleteAll()
                } else {
                    val activity = context as? FragmentActivity
                    if (activity != null && BiometricHelper.canAuthenticate(context)) {
                        BiometricHelper.authenticate(
                            activity = activity,
                            title = "Trash Locked Notes",
                            subtitle = "Verify your identity to trash locked notes",
                            onSuccess = deleteAll
                        )
                    } else {
                        PaperSonarController.show(
                            message = "Set a device screen lock to trash locked notes",
                            tone = SonarTone.WARNING
                        )
                    }
                }
            },
            onOpenReminders = {
                if (!isWideScreen) scope.launch { drawerState.close() }
                showRemindersDialog = true
            },
            onImportTextOrMarkdown = {
                if (!isWideScreen) scope.launch { drawerState.close() }
                AppLockSession.beginBriefExit()
                importTextLauncher.launch(arrayOf("text/plain", "text/markdown", "text/x-markdown"))
            },
            onExportMarkdownZip = {
                if (!isWideScreen) scope.launch { drawerState.close() }
                triggerExportMdZip()
            }
        )
    }

    val boardBody: @Composable (Modifier) -> Unit = { bodyModifier ->
    Scaffold(
        modifier = bodyModifier,
        containerColor = PaperPalette.BoardCanvas,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            if (!isSelectionMode) {
                Box(
                    modifier = Modifier
                        .padding(end = 4.dp, bottom = 4.dp)
                        .size(56.dp)
                        .sharedContainer("fab", 16.dp, small = true)
                        .shadow(elevation = 5.dp, shape = RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.FabBackground)
                        .paperBorder(
                            width = 1.dp,
                            color = PaperPalette.FabBorder,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .paperPress(pressScale = 0.90f) {
                            val targetFolderId = (activeFolderFilter as? FolderFilter.Folder)?.folderId
                            viewModel.createNewNote(
                                folderId = targetFolderId,
                                onCreated = { newId ->
                                    NoteTransitionKeys.fabNoteId = newId
                                    onOpenNote(newId)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    MorphIcon(
                        icon = PaperIcons.MorphPlus,
                        contentDescription = stringResource(R.string.new_note),
                        tint = PaperPalette.PrimaryInk,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = isSelectionMode,
                label = "BoardHeaderMorph"
            ) { selectionMode ->
                if (!selectionMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            if (!isWideScreen) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(PaperPalette.LineBoxFill)
                                        .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape)
                                        .paperPress(pressScale = 0.88f) {
                                            scope.launch { drawerState.open() }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    MorphIcon(
                                        icon = if (drawerState.targetValue == DrawerValue.Open) PaperIcons.MorphCloseX else PaperIcons.MorphMenu,
                                        contentDescription = if (drawerState.targetValue == DrawerValue.Open) "Close menu" else "Folders & Menu",
                                        tint = PaperPalette.PrimaryInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                val headerTitle = when (val f = activeFolderFilter) {
                                    is FolderFilter.All -> stringResource(R.string.board_title)
                                    is FolderFilter.Unfiled -> "Unfiled"
                                    is FolderFilter.Folder -> uiState.folders.firstOrNull { it.id == f.folderId }?.name
                                        ?: stringResource(R.string.board_title)
                                }
                                var titleSize by remember(headerTitle) { mutableFloatStateOf(26f) }
                                Text(
                                    text = headerTitle,
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontSize = titleSize.sp,
                                        color = PaperPalette.PrimaryInk
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    onTextLayout = { result ->
                                        if (result.didOverflowWidth && titleSize > 16f) titleSize -= 1f
                                    }
                                )
                                val noteCountLabel = when (displayedNotes.size) {
                                    0 -> "Local board · Empty"
                                    1 -> "Local board · 1 note"
                                    else -> "Local board · ${displayedNotes.size} notes"
                                }
                                Text(
                                    text = noteCountLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 12.sp,
                                        color = PaperPalette.MutedOliveTaupe
                                    )
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (uiState.notes.isNotEmpty()) {
                                val hasActiveFilter = sortMode != BoardSortMode.MANUAL ||
                                    filterType != BoardFilterType.ALL ||
                                    filterColorHex != null
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (showSortFilterBar || hasActiveFilter) PaperPalette.AccentBg
                                            else PaperPalette.LineBoxFill
                                        )
                                        .paperPress(pressScale = 0.88f) {
                                            showSortFilterBar = !showSortFilterBar
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "⇅",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (showSortFilterBar || hasActiveFilter) {
                                            PaperPalette.AccentTint
                                        } else {
                                            PaperPalette.PrimaryInk
                                        }
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isListView) PaperPalette.AccentBg
                                            else PaperPalette.LineBoxFill
                                        )
                                        .paperPress(pressScale = 0.88f) {
                                            FontStyleStore.setListView(context, !isListView)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isListView) "☰" else "⊞",
                                        fontSize = 15.sp,
                                        color = if (isListView) {
                                            PaperPalette.AccentTint
                                        } else {
                                            PaperPalette.PrimaryInk
                                        }
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSearchActive) PaperPalette.AccentBg
                                            else PaperPalette.LineBoxFill
                                        )
                                        .paperPress(pressScale = 0.88f) {
                                            if (isSearchActive) closeSearch() else isSearchActive = true
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    MorphIcon(
                                        icon = if (isSearchActive) PaperIcons.MorphCloseX else PaperIcons.MorphSearch,
                                        contentDescription = "Search notes",
                                        tint = if (isSearchActive) {
                                            PaperPalette.AccentTint
                                        } else {
                                            PaperPalette.PrimaryInk
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(PaperPalette.LineBoxFill)
                                        .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape)
                                        .paperPress(pressScale = 0.88f) {
                                            closeSearch()
                                            isSelectionMode = true
                                            selectedIds = emptySet()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    MorphIcon(
                                        icon = PaperIcons.MorphSelectCircle,
                                        contentDescription = "Select notes",
                                        tint = PaperPalette.PrimaryInk,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .sharedContainer("settings", 20.dp, small = true)
                                    .clip(CircleShape)
                                    .background(PaperPalette.LineBoxFill)
                                    .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape)
                                    .paperPress(pressScale = 0.88f) {
                                        onOpenSettings()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = PaperIcons.SettingsGear,
                                    contentDescription = "Settings",
                                    tint = PaperPalette.PrimaryInk,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(PaperPalette.LineBoxFill)
                                        .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape)
                                        .paperPress(pressScale = 0.88f, onClick = exitSelection),
                                    contentAlignment = Alignment.Center
                                ) {
                                    MorphIcon(
                                        icon = PaperIcons.MorphCloseX,
                                        contentDescription = "Cancel selection",
                                        tint = PaperPalette.PrimaryInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "${selectedIds.size} selected",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PaperPalette.PrimaryInk
                                    )
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val allSelected = selectedIds.size == uiState.notes.size && uiState.notes.isNotEmpty()
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(PaperPalette.LineBoxFill)
                                        .paperPress(pressScale = 0.94f) {
                                            selectedIds = if (allSelected) {
                                                emptySet()
                                            } else {
                                                uiState.notes.map { it.note.id }.toSet()
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (allSelected) "None" else "All",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PaperPalette.PrimaryInk
                                    )
                                }

                                if (selectedIds.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(PaperPalette.LineBoxFill)
                                            .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape)
                                            .paperPress(pressScale = 0.88f) {
                                                showMoveToFolderDialog = true
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        MorphIcon(
                                            icon = PaperIcons.MorphFolder,
                                            contentDescription = "Move to folder",
                                            tint = PaperPalette.PrimaryInk,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    val anyUnpinned = uiState.notes
                                        .filter { it.note.id in selectedIds }
                                        .any { !it.note.isPinned }
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(PaperPalette.ChecklistActiveBg)
                                            .paperPress(pressScale = 0.88f) {
                                                val count = selectedIds.size
                                                val hasLockedSelected = uiState.notes.any { it.note.id in selectedIds && it.note.isLocked }
                                                val runBulkPin = {
                                                    viewModel.bulkSetPinned(selectedIds, anyUnpinned)
                                                    PaperSonarController.show(
                                                        message = if (anyUnpinned) "Pinned $count notes" else "Unpinned $count notes",
                                                        tone = if (anyUnpinned) SonarTone.SUCCESS else SonarTone.NEUTRAL,
                                                        morphIcon = if (anyUnpinned) PaperIcons.MorphPinOn else PaperIcons.MorphPinOff
                                                    )
                                                    exitSelection()
                                                }
                                                if (hasLockedSelected) {
                                                    val act = context as? FragmentActivity
                                                    if (act != null && BiometricHelper.canAuthenticate(context)) {
                                                        BiometricHelper.authenticate(
                                                            activity = act,
                                                            title = "Locked Notes Selected",
                                                            subtitle = "Verify your identity to modify locked notes",
                                                            onSuccess = runBulkPin
                                                        )
                                                    } else {
                                                        PaperSonarController.show(
                                                            message = "Set a device screen lock to modify locked notes",
                                                            tone = SonarTone.WARNING
                                                        )
                                                    }
                                                } else {
                                                    runBulkPin()
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        MorphIcon(
                                            icon = if (anyUnpinned) PaperIcons.MorphPinOn else PaperIcons.MorphPinOff,
                                            contentDescription = if (anyUnpinned) "Pin selected" else "Unpin selected",
                                            tint = PaperPalette.ChecklistActiveTint,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(PaperPalette.DeleteIconBg)
                                            .paperPress(pressScale = 0.88f) {
                                                if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                val deletedIds = selectedIds.toList()
                                                val count = deletedIds.size
                                                val hasLockedSelected = uiState.notes.any { it.note.id in selectedIds && it.note.isLocked }
                                                val runBulkTrash = {
                                                    viewModel.bulkMoveToTrash(deletedIds.toSet())
                                                    PaperSonarController.show(
                                                        message = "Moved $count note${if (count == 1) "" else "s"} to trash",
                                                        tone = SonarTone.DESTRUCTIVE,
                                                        morphIcon = PaperIcons.MorphTrashOpen,
                                                        actionLabel = "Undo",
                                                        onAction = {
                                                            viewModel.bulkRestoreFromTrash(deletedIds)
                                                        }
                                                    )
                                                    exitSelection()
                                                }
                                                if (hasLockedSelected) {
                                                    val act = context as? FragmentActivity
                                                    if (act != null && BiometricHelper.canAuthenticate(context)) {
                                                        BiometricHelper.authenticate(
                                                            activity = act,
                                                            title = "Trash Locked Notes",
                                                            subtitle = "Verify your identity to trash locked notes",
                                                            onSuccess = runBulkTrash
                                                        )
                                                    } else {
                                                        PaperSonarController.show(
                                                            message = "Set a device screen lock to trash locked notes",
                                                            tone = SonarTone.WARNING
                                                        )
                                                    }
                                                } else {
                                                    runBulkTrash()
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        MorphIcon(
                                            icon = PaperIcons.MorphTrashIdle,
                                            contentDescription = "Trash selected",
                                            tint = PaperPalette.DeleteIconTint,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = selectedIds.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Color:",
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                                PaperPalette.PastelSwatches.forEach { swatch ->
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(swatch.color)
                                            .paperBorder(1.dp, PaperPalette.SwatchBorder, CircleShape)
                                            .paperSelected(false, "Set color " + swatch.name)
                                            .paperPress(pressScale = 0.85f) {
                                                val count = selectedIds.size
                                                viewModel.bulkUpdateColor(selectedIds, swatch.hex)
                                                PaperSonarController.show(
                                                    message = "Updated color for $count notes",
                                                    tone = SonarTone.NEUTRAL
                                                )
                                                exitSelection()
                                            }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showSortFilterBar && !isSelectionMode) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(PaperPalette.SurfaceCard)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(18.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BoardSortMode.entries.forEach { mode ->
                            val selected = sortMode == mode
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) PaperPalette.AccentBg else PaperPalette.LineBoxFill)
                                    .paperBorder(
                                        1.dp,
                                        if (selected) PaperPalette.AccentTint else PaperPalette.CardBorder,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .paperPress(pressScale = 0.94f) { sortMode = mode }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = mode.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) PaperPalette.AccentTint else PaperPalette.PrimaryInk
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BoardFilterType.entries.forEach { ft ->
                            val selected = filterType == ft
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) PaperPalette.AccentBg else PaperPalette.LineBoxFill)
                                    .paperBorder(
                                        1.dp,
                                        if (selected) PaperPalette.AccentTint else PaperPalette.CardBorder,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .paperPress(pressScale = 0.94f) { filterType = ft }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = ft.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) PaperPalette.AccentTint else PaperPalette.PrimaryInk
                                )
                            }
                        }
                        PaperPalette.PastelSwatches.forEach { swatch ->
                            val selected = swatch.hex.equals(filterColorHex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(swatch.color)
                                    .paperBorder(
                                        width = if (selected) 2.2.dp else 1.dp,
                                        color = if (selected) PaperPalette.PrimaryInk else PaperPalette.SwatchBorder,
                                        shape = CircleShape
                                    )
                                    .paperSelected(selected, swatch.name)
                                    .paperPress(pressScale = 0.88f, role = Role.RadioButton) {
                                        filterColorHex = if (selected) null else swatch.hex
                                    }
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = isSearchActive && !isSelectionMode) {
                LaunchedEffect(Unit) { searchFocus.requestFocus() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(PaperPalette.SurfaceCard)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = PaperIcons.Search,
                        contentDescription = null,
                        tint = PaperPalette.MutedOliveTaupe,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search notes & checklists...",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    color = PaperPalette.TitlePlaceholderInk
                                )
                            )
                        }
                        PaperKeyboard {
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Search
                                ),
                                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    color = PaperPalette.PrimaryInk
                                ),
                                cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocus)
                            )
                        }
                    }
                    if (searchQuery.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .paperPress(pressScale = 0.85f) { searchQuery = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            MorphIcon(
                                icon = PaperIcons.MorphCloseX,
                                contentDescription = "Clear search",
                                tint = PaperPalette.MutedOliveTaupe,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

                        if (!uiState.isLoaded) {
                OpeningNotes()
            } else if (displayedNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(dismissEmptySearchModifier)
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(PaperPalette.LineBoxFill)
                            .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(20.dp))
                            .padding(24.dp)
                    ) {
                        val isTrulyEmpty = uiState.notes.isEmpty() && !isSearchActive &&
                            activeFolderFilter is FolderFilter.All &&
                            filterType == BoardFilterType.ALL && filterColorHex == null
                        Text(
                            text = if (isTrulyEmpty) "Your PaperTabs Board" else "No matching notes",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PaperPalette.PrimaryInk
                            )
                        )
                        Text(
                            text = if (isTrulyEmpty) {
                                "Your notes stay on this device, with their text encrypted."
                            } else {
                                "Try clearing your search or filter, or create a new note here."
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                        if (isTrulyEmpty) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(PaperPalette.PastelSkyBlue)
                                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                                        .paperPress(pressScale = 0.94f) {
                                            viewModel.createNewNote { newId -> onOpenNote(newId) }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "New PaperTab",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PaperPalette.PrimaryInk
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(PaperPalette.BoardCanvas)
                                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                                        .paperPress(pressScale = 0.94f) {
                                            AppLockSession.beginBriefExit()
                                            importTextLauncher.launch(arrayOf("text/plain", "text/markdown", "text/x-markdown"))
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Import .txt / .md",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PaperPalette.PrimaryInk
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                LazyVerticalStaggeredGrid(
                    state = gridState,
                    columns = StaggeredGridCells.Fixed(when { isListView -> 1; isWideScreen -> 3; else -> 2 }),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 12.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(dismissEmptySearchModifier)
                ) {
                    items(
                        items = displayedNotes,
                        key = { it.note.id },
                        contentType = { "note_card" }
                    ) { noteWithLines ->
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

                        val canDrag = !isSelectionMode && (!isSearchActive || searchQuery.isBlank()) && sortMode == BoardSortMode.MANUAL && filterType == BoardFilterType.ALL && filterColorHex == null && activeFolderFilter is FolderFilter.All
                        val cellCoords = remember(noteId) { arrayOfNulls<LayoutCoordinates>(1) }
                        val dragGesture = if (canDrag) {
                            Modifier.pointerInput(noteId) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    val coords = cellCoords[0] ?: return@awaitEachGesture
                                    val handleZone = 56.dp.toPx()
                                    if (down.position.x < size.width - handleZone || down.position.y > handleZone) {
                                        return@awaitEachGesture
                                    }
                                    heldNoteId = noteId
                                    val held = try {
                                        awaitHold(down, PointerEventPass.Initial)
                                    } finally {
                                        heldNoteId = null
                                    } ?: return@awaitEachGesture
                                    val start = gridState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.key == noteId } ?: return@awaitEachGesture
                                    dragStartSlot = Offset(start.offset.x.toFloat(), start.offset.y.toFloat())
                                    dragTotal = Offset.Zero
                                    draggingNoteId = noteId
                                    if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    var lastRoot = coords.localToRoot(held)
                                    var lastSwapAtMs = 0L
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        val rootNow = coords.localToRoot(change.position)
                                        dragTotal += rootNow - lastRoot
                                        lastRoot = rootNow
                                        change.consume()

                                        val layout = gridState.layoutInfo
                                        val me = layout.visibleItemsInfo.firstOrNull { it.key == noteId } ?: continue
                                        val nowMs = android.os.SystemClock.uptimeMillis()
                                        if (nowMs - lastSwapAtMs < 90L) continue
                                        val top = dragStartSlot + dragTotal
                                        val centreX = top.x + me.size.width / 2f
                                        val centreY = top.y + me.size.height / 2f
                                        val target = layout.visibleItemsInfo.firstOrNull { candidate ->
                                            candidate.key != noteId && isPointInside(
                                                x = centreX,
                                                y = centreY,
                                                offset = candidate.offset,
                                                size = candidate.size
                                            )
                                        }
                                        val targetId = target?.key as? Long ?: continue
                                        lastSwapAtMs = nowMs
                                        if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.moveNoteInDrag(noteId, targetId)
                                    }
                                    draggingNoteId = null
                                    dragTotal = Offset.Zero
                                    viewModel.commitDragOrder()
                                }
                            }
                        } else {
                            Modifier
                        }

                        Box(
                            modifier = Modifier
                                .then(if (!isDragging) Modifier.animateItem() else Modifier)
                                .zIndex(if (isDragging) 1f else 0f)
                                .onGloballyPositioned { cellCoords[0] = it }
                                .then(dragGesture)
                        ) {
                        PaperNoteCard(
                            noteWithLines = noteWithLines,
                            isDragging = isDragging || heldNoteId == noteId,
                            isSelected = isSelected,
                            searchQuery = if (isSearchActive) searchQuery.trim() else "",
                            showDragHandle = canDrag,
                            ignoreLongPress = { heldNoteId == noteId || draggingNoteId == noteId },
                            onLongClick = {
                                if (!isSelectionMode) {
                                    isSelectionMode = true
                                    selectedIds = setOf(noteId)
                                } else {
                                    selectedIds = if (noteId in selectedIds) {
                                        selectedIds - noteId
                                    } else {
                                        selectedIds + noteId
                                    }
                                }
                            },
                            onClick = {
                                if (isSelectionMode) {
                                    if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedIds = if (noteId in selectedIds) {
                                        selectedIds - noteId
                                    } else {
                                        selectedIds + noteId
                                    }
                                } else if (noteWithLines.note.isLocked) {
                                    val activity = context as? FragmentActivity
                                    if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                        BiometricHelper.authenticate(
                                            activity = activity,
                                            title = "Unlock Note",
                                            subtitle = "Verify your identity to open this note",
                                            requireLockedKey = true,
                                            onSuccess = { onOpenNote(noteId) }
                                        )
                                    } else {
                                        PaperSonarController.show(
                                            message = BiometricHelper.unavailableReason(
                                                BiometricHelper.getAuthStatus(context)
                                            ),
                                            tone = SonarTone.WARNING,
                                            morphIcon = PaperIcons.MorphLockClosed
                                        )
                                    }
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
                }
            }
        }
    }
    }

    if (isWideScreen) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(248.dp)
                    .background(PaperPalette.BoardCanvas)
            ) {
                drawerContentBlock()
            }
            boardBody(Modifier.weight(1f))
        }
    } else {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = PaperPalette.BoardCanvas) {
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
                    if (activity != null && BiometricHelper.canAuthenticate(context)) {
                        BiometricHelper.authenticate(
                            activity = activity,
                            title = "Unlock PaperTabs",
                            subtitle = "Verify your identity to open this note",
                            requireLockedKey = true,
                            onSuccess = { onOpenNote(item.note.id) },
                            onError = { msg -> PaperSonarController.show(message = msg, tone = SonarTone.WARNING) }
                        )
                    } else {
                        PaperSonarController.show(
                            message = "Set a device screen lock to open locked notes",
                            tone = SonarTone.WARNING
                        )
                    }
                } else {
                    onOpenNote(item.note.id)
                }
            },
            onDismiss = { showRemindersDialog = false }
        )
    }

    if (showExportMdWarning) {
        PaperAlertDialog(
            shape = RoundedCornerShape(24.dp),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { showExportMdWarning = false },
            containerColor = PaperPalette.BoardCanvas,
            title = { Text("Export Plaintext Markdown?", color = PaperPalette.PrimaryInk) },
            text = {
                Text(
                    "Your board contains locked notes. Exporting as a Markdown (.zip) archive saves all notes unencrypted in plain text. Verify your identity to continue.",
                    color = PaperPalette.MutedOliveTaupe,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                PaperButton(primary = true,
                    onClick = {
                        showExportMdWarning = false
                        val activity = context as? FragmentActivity
                        if (activity != null && BiometricHelper.canAuthenticate(context)) {
                            BiometricHelper.authenticate(
                                activity = activity,
                                title = "Export Markdown Archive",
                                subtitle = "Verify your identity to export locked notes as plain text",
                                onSuccess = {
                                    AppLockSession.beginBriefExit()
                                    exportMdZipLauncher.launch("PaperTabs-Markdown.zip")
                                },
                                onError = { msg -> PaperSonarController.show(message = msg, tone = SonarTone.WARNING) }
                            )
                        } else {
                            PaperSonarController.show(
                                message = "Set a device screen lock to export locked notes",
                                tone = SonarTone.WARNING
                            )
                        }
                    }
                ) {
                    Text("Verify & Export", color = PaperPalette.PrimaryInk, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                PaperButton(onClick = { showExportMdWarning = false }) {
                    Text("Cancel", color = PaperPalette.MutedOliveTaupe)
                }
            }
        )
    }

    if (showMoveToFolderDialog) {
        PaperAlertDialog(
            shape = RoundedCornerShape(24.dp),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { showMoveToFolderDialog = false },
            containerColor = PaperPalette.BoardCanvas,
            title = { Text("Move to Folder", color = PaperPalette.PrimaryInk) },
            text = {
                Column(
                modifier = Modifier.animateContentSize(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(PaperPalette.LineBoxFill)
                            .paperPress(pressScale = 0.96f) {
                                viewModel.bulkSetNoteFolder(selectedIds, null)
                                showMoveToFolderDialog = false
                                exitSelection()
                            }
                            .padding(12.dp)
                    ) {
                        Text("Unfiled (No Folder)", color = PaperPalette.PrimaryInk, fontSize = 14.sp)
                    }
                    uiState.folders.forEach { folder ->
                        val prefix = if (folder.parentId != null) "└ " else ""
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(PaperPalette.LineBoxFill)
                                .paperPress(pressScale = 0.96f) {
                                    viewModel.bulkSetNoteFolder(selectedIds, folder.id)
                                    showMoveToFolderDialog = false
                                    exitSelection()
                                }
                                .padding(12.dp)
                        ) {
                            Text("$prefix${folder.name}", color = PaperPalette.PrimaryInk, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                PaperButton(primary = true, onClick = { showMoveToFolderDialog = false }) {
                    Text("Cancel", color = PaperPalette.MutedOliveTaupe)
                }
            }
        )
    }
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

internal fun resolveBoardImportName(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                val name = cursor.getString(idx)
                if (!name.isNullOrBlank()) return name
            }
        }
    }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: ""
}

internal fun decodeSafePlainText(bytes: ByteArray): String? {
    if (bytes.any { it == 0.toByte() }) return null
    val decoded = runCatching {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }.getOrNull() ?: return null
    var controlCount = 0
    for (ch in decoded) {
        val code = ch.code
        if (code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t') {
            controlCount++
        }
    }
    if (controlCount > 0 && controlCount * 20 > decoded.length) return null
    return stripUnsafeTextChars(decoded)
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
            modifier = Modifier.size(28.dp).graphicsLayer { rotationZ = if (reducedMotion) 0f else spin }
        )
        Text(
            text = stringResource(R.string.opening_notes),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                color = PaperPalette.MutedOliveTaupe
            )
        )
    }
}

internal fun byTitle(hideLockedTitles: Boolean): Comparator<NoteWithLines> {
    fun isHidden(item: NoteWithLines) = hideLockedTitles && item.note.isLocked
    return compareByDescending<NoteWithLines> { it.note.isPinned }
        .thenBy(::isHidden)
        .thenBy { if (isHidden(it)) "" else it.note.title.lowercase() }
        .thenByDescending { if (isHidden(it)) it.note.updatedAt else 0L }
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
