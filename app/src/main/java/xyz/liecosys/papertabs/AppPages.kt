// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.unveilIn
import androidx.compose.animation.veilOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.repository.Duplicate
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.ui.board.MainBoardScreen
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.board.addButtonSource
import xyz.liecosys.papertabs.ui.board.cardSource
import xyz.liecosys.papertabs.ui.board.trashFromEditor
import xyz.liecosys.papertabs.ui.components.LocalIsCurrentPage
import xyz.liecosys.papertabs.ui.components.LocalNavVisibilityScope
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.PageOrigin
import xyz.liecosys.papertabs.ui.components.PageOriginSaver
import xyz.liecosys.papertabs.ui.components.PageSource
import xyz.liecosys.papertabs.ui.components.PaperFolds
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSheetRegistry
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SharedPage
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.components.swipeSpec
import xyz.liecosys.papertabs.ui.editor.NoteClosed
import xyz.liecosys.papertabs.ui.editor.NoteEditorScreen
import xyz.liecosys.papertabs.ui.editor.NoteEditorViewModel
import xyz.liecosys.papertabs.ui.editor.keep
import xyz.liecosys.papertabs.ui.editor.lastEdit
import xyz.liecosys.papertabs.ui.settings.SettingsScreen
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.trash.TrashScreen

private val BehindPage = Color.Black.copy(alpha = 0.2f)
internal const val ROUTE_BOARD = "board"
internal const val ROUTE_SETTINGS = "settings"
internal const val ROUTE_TRASH = "trash"
private const val ROUTE_EDITOR = "editor/{noteId}"

internal fun pageOf(entry: NavBackStackEntry): String? = when (val route = entry.destination.route) {
    ROUTE_SETTINGS, ROUTE_TRASH -> route
    ROUTE_BOARD, null -> null
    else -> entry.arguments?.getLong("noteId")?.takeIf { it > 0L }?.let { "editor/$it" }
}

internal class AppPages(
    val activity: MainActivity,
    val repository: NoteRepository,
    val nav: NavHostController,
    val boardViewModel: MainBoardViewModel,
    val arrivals: Arrivals,
    val backup: BackupOpener
) {
    var isBeside by mutableStateOf(false)
    var touched: Rect? = null
    var leaveNote: (() -> Unit)? = null
    private var waiting: String? = null

    fun openBeside(noteId: Long) {
        if (nav.currentBackStackEntry?.arguments?.getLong("noteId") == noteId) return
        NoteTransitionKeys.opensFromRow(noteId, touched)
        openBeside("editor/$noteId")
    }

    fun openBeside(route: String) {
        waiting = route
        val leave = leaveNote
        if (leave == null) goOn() else leave()
    }

    fun staysHere() {
        waiting = null
    }

    fun goOn() {
        val route = waiting ?: return
        waiting = null
        nav.navigate(route) {
            popUpTo(ROUTE_BOARD)
            launchSingleTop = true
        }
    }

    fun show(route: String) = nav.navigate(route) { launchSingleTop = true }

    fun showNote(noteId: Long) = show("editor/$noteId")

    fun openNote(noteId: Long) {
        arrivals.noteId = noteId
    }

    fun openFolder(folderId: Long) {
        boardViewModel.folderToOpen.value = folderId
        nav.popBackStack(ROUTE_BOARD, inclusive = false)
    }

    fun isCurrent(entry: NavBackStackEntry) = nav.currentBackStackEntry?.id == entry.id

    fun leave(entry: NavBackStackEntry) {
        if (isCurrent(entry)) nav.popBackStack()
    }

    fun go(entry: NavBackStackEntry, route: String) {
        if (isCurrent(entry)) show(route)
    }
}

@Composable
private fun AnimatedVisibilityScope.OnPage(pages: AppPages, entry: NavBackStackEntry, content: @Composable () -> Unit) =
    CompositionLocalProvider(
        LocalNavVisibilityScope provides this,
        LocalIsCurrentPage provides { pages.isCurrent(entry) },
        content = content
    )

@Composable
internal fun AppPages.PageHost() {
    val half = boardHalfWidth()
    SideEffect { isBeside = half != null }
    LaunchedEffect(nav) { nav.currentBackStackEntryFlow.collect { goOn() } }
    Row(Modifier.fillMaxSize()) {
        if (half != null) BoardHalf(half)
        val width = LocalConfiguration.current.screenWidthDp.dp
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds()
                .then(if (half == null) Modifier else Modifier.consumeWindowInsets(screenInsets().only(WindowInsetsSides.Start)))
        ) { AsItsOwnWindow(half?.let { width - it }) { OnePage(isHalf = half != null) } }
    }
}

@Composable
private fun AppPages.OnePage(isHalf: Boolean) {
    val isBoardBeside by rememberUpdatedState(isHalf)
    NavHost(
        navController = nav,
        startDestination = ROUTE_BOARD,
        enterTransition = { EnterTransition.None },
        exitTransition = { veilOut(targetColor = BehindPage) },
        popEnterTransition = { unveilIn(initialColor = BehindPage) },
        popExitTransition = { ExitTransition.None },
        predictivePopEnterTransition = { unveilIn(swipeSpec(), initialColor = BehindPage) },
        predictivePopExitTransition = { ExitTransition.None }
    ) {
        composable(ROUTE_BOARD) { entry ->
            OnPage(this@OnePage, entry) {
                if (isBoardBeside) NoNoteOpen() else MainBoardScreen(
                    viewModel = boardViewModel,
                    onOpenNote = { go(entry, "editor/$it") },
                    onOpenSettings = { go(entry, ROUTE_SETTINGS) },
                    onBackUp = backup::open,
                    onOpenTrash = { go(entry, ROUTE_TRASH) },
                    onOpenDrawing = { arrivals.file = it }
                )
            }
        }
        composable(ROUTE_SETTINGS) { entry ->
            OnPage(this@OnePage, entry) {
                SharedPage("settings", PaperPalette.BoardCanvas, PageSource(PaperPalette.AddButtonFill, 20.dp)) {
                    SettingsScreen(
                        boardViewModel,
                        onNavigateBack = { leave(entry) },
                        onOpenTrash = { go(entry, ROUTE_TRASH) },
                        onOpenNote = ::openNote,
                        onOpenFolder = ::openFolder
                    )
                }
            }
        }
        composable(ROUTE_TRASH) { entry ->
            OnPage(this@OnePage, entry) {
                SharedPage("trash", PaperPalette.BoardCanvas, PageSource(PaperPalette.CanvasWell, PaperTokens.CornerSmall)) {
                    TrashScreen(boardViewModel, onNavigateBack = { leave(entry) }, onOpenNote = ::openNote)
                }
            }
        }
        composable(ROUTE_EDITOR, arguments = listOf(navArgument("noteId") { type = NavType.LongType })) { entry ->
            val noteId = entry.arguments?.getLong("noteId") ?: return@composable
            NotePage(this@OnePage, entry, noteId)
        }
    }
}

@Composable
private fun AnimatedVisibilityScope.NotePage(pages: AppPages, entry: NavBackStackEntry, noteId: Long) {
    val boardViewModel = pages.boardViewModel
    val editorViewModel: NoteEditorViewModel = viewModel(
        key = "editor_$noteId",
        factory = NoteEditorViewModel.Factory(noteId, pages.repository) {
            boardViewModel.uiState.value.notes.firstOrNull { it.note.id == noteId }
        }
    )

    remember(editorViewModel) { boardViewModel.takeFound(noteId)?.also { editorViewModel.wordsToFind = it } }

    var origin by rememberSaveable(noteId, stateSaver = PageOriginSaver) { mutableStateOf(NoteTransitionKeys.take(noteId)) }
    val isStaying = transition.targetState != EnterExitState.PostExit
    LaunchedEffect(isStaying) {
        if (isStaying) {
            boardViewModel.noteIsOpen()
            return@LaunchedEffect
        }
        editorViewModel.keep()
        boardViewModel.noteWasLeft(noteId, editorViewModel.lastEdit())
    }
    LaunchedEffect(noteId) {
        snapshotFlow { transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible }.first { it }
        editorViewModel.uiState.first { !it.isBlank }
        origin = PageOrigin(NoteTransitionKeys.cardKey(noteId))
    }
    OnPage(pages, entry) {
        val pageColor by remember(editorViewModel) { editorViewModel.uiState.map { it.colorHex }.distinctUntilChanged() }
            .collectAsStateWithLifecycle(remember(editorViewModel) { editorViewModel.uiState.value.colorHex })
        val source = when (origin.key) {
            NoteTransitionKeys.ADD_BUTTON -> addButtonSource()
            NoteTransitionKeys.cardKey(noteId) -> cardSource(noteId, pageColor)
            else -> PageSource(PaperPalette.NoteWell, PaperTokens.Touch / 2)
        }
        var isTrashed by remember { mutableStateOf(false) }
        SharedPage(origin.key, PaperPalette.colorFromHex(pageColor), source, origin.from, { PaperFolds.message.takeIf { isTrashed && !pages.isBeside } }) {
            NoteEditorScreen(
                viewModel = editorViewModel,
                onNavigateBack = {
                    boardViewModel.noteWasLeft(noteId, editorViewModel.lastEdit())
                    pages.leave(entry)
                },
                onBackUp = pages.backup::open,
                onDuplicated = { pages.duplicated(noteId, it) },
                onDeleted = { left ->
                    if (VoicePlayer.now.value?.noteId == noteId) VoicePlayer.stop()
                    isTrashed = true
                    boardViewModel.trashFromEditor(left)
                    pages.leave(entry)
                },
                onClosed = { pages.closed(noteId, it) },
                onStay = pages::staysHere,
                onLeaver = { leave, isHere -> if (isHere) pages.leaveNote = leave else if (pages.leaveNote === leave) pages.leaveNote = null }
            )
        }
    }
}

private fun AppPages.duplicated(noteId: Long, copy: Duplicate) {
    val copyId = copy.noteId
    PaperSonarController.show(
        message = activity.getString(
            when {
                copy.hasTimer && copy.leftReminder -> R.string.copied_with_timer_only
                copy.hasTimer -> R.string.copied_with_timer
                copy.leftReminder -> R.string.copied_without_reminder
                else -> R.string.note_duplicated
            }
        ),
        tone = SonarTone.SUCCESS,
        icon = PaperIcons.Duplicate
    )
    boardViewModel.showWhenReady(copyId)
    NoteTransitionKeys.opensFrom(copyId, NoteTransitionKeys.copyKey(noteId))
    nav.navigate("editor/$copyId") {
        popUpTo("editor/$noteId") { inclusive = true }
    }
}

private fun AppPages.closed(noteId: Long, reason: NoteClosed) {
    when (reason) {
        NoteClosed.SelfDestructed -> PaperSonarController.show(
            message = activity.getString(R.string.note_self_destructed),
            tone = SonarTone.DESTRUCTIVE
        )
        NoteClosed.InTrash -> PaperSonarController.show(
            message = activity.getString(R.string.note_in_trash),
            actionLabel = activity.getString(R.string.open_trash),
            onAction = { show(ROUTE_TRASH) }
        )
    }
    PaperSheetRegistry.closeForLock()
    nav.popBackStack("editor/$noteId", inclusive = true)
}
