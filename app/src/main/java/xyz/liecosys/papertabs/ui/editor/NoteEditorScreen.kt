// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.repository.Duplicate
import xyz.liecosys.papertabs.ui.components.LocalAlwaysPrivateKeyboard
import xyz.liecosys.papertabs.ui.components.LocalNavVisibilityScope
import xyz.liecosys.papertabs.ui.components.NewUnderTheFinger
import xyz.liecosys.papertabs.ui.components.PagePhoto
import xyz.liecosys.papertabs.ui.components.TopPillRoom
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.components.rememberPagePhoto
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.fadingColor

@Composable
fun NoteEditorScreen(
    viewModel: NoteEditorViewModel,
    onNavigateBack: () -> Unit,
    onBackUp: () -> Unit,
    onDuplicated: (Duplicate) -> Unit,
    onDeleted: (NoteLeft.Trashed) -> Unit,
    onClosed: (NoteClosed) -> Unit = {},
    onStay: () -> Unit = {},
    onLeaver: (() -> Unit, Boolean) -> Unit = { _, _ -> }
) {
    val page = rememberNotePage(viewModel, NoteExits(onNavigateBack, onBackUp, onDuplicated, onDeleted, onStay))
    DisposableEffect(page) {
        val leave = page::handleBack
        onLeaver(leave, true)
        onDispose { onLeaver(leave, false) }
    }
    val photo = rememberPagePhoto()
    val picture = remember(photo) { PagePicture(photo) }
    page.ClosesWithItsNote(picture, onClosed)
    page.StartsTyping()
    page.SavesWhenLeft()
    page.FindsWords()
    page.KnowsTheKeyboard()
    page.TakesVoice()
    page.AsksToNotify()
    page.DoneItemsMenu()
    page.TakesBack()
    NewUnderTheFinger(page.showsColors)
    val folders by viewModel.folders.collectAsStateWithLifecycle(emptyList())
    val clipboard = page.rememberNoteClipboard()
    page.Paper(photo, picture, folders, clipboard)
    page.Sheets(folders, clipboard)
}

@Composable
private fun NotePage.TakesBack() {
    val isStaying = LocalNavVisibilityScope.current?.transition?.targetState != EnterExitState.PostExit
    val isBlank by remember(fullState) { derivedStateOf { fullState.value.isBlank } }
    BackHandler(enabled = isStaying && (uiState.isLocked || isBlank || uiState.saveError != null), onBack = { handleBack() })
    val find = linesController.find
    BackHandler(enabled = isStaying && find.isOpen && !find.isFromSearch, onBack = find::close)
}

@Composable
private fun NotePage.Paper(photo: PagePhoto, picture: PagePicture, folders: List<FolderEntity>, clipboard: Clipboard) {
    val burn = LocalPageBurn.current
    val backgroundColor by fadingColor(
        targetValue = PaperPalette.colorFromHex(uiState.colorHex),
        animationSpec = PaperMotion.fade(),
        label = "noteBackgroundColor"
    )
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val windowWidth = with(density) { windowSize.width.toDp() }
    val ime = WindowInsets.imeAnimationTarget
    var toolbarHeight by remember { mutableStateOf(0.dp) }
    val isLow = with(density) { windowSize.height.toDp() } < LOW_WINDOW && ime.getBottom(density) > 0

    val acceptsDrop = canUse && uiState.isLoaded
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(picture.modifier({ uiState.closed == NoteClosed.SelfDestructed }, burn))
            .then(photo.modifier)
            .spreadingColor(PaperPalette.colorFromHex(uiState.colorHex), uiState.isLoaded)
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event -> acceptsDrop && event.mimeTypes().any { it.startsWith("image/") } },
                target = rememberDropTarget()
            )
    ) {
        PageColumn(isLow, folders, clipboard, windowWidth >= LOCK_IN_TOOLBAR) { toolbarHeight = it }
        AnimatedVisibility(
            visible = isLow && (uiState.saveNeedsUnlock || uiState.saveError != null),
            enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
            exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade()),
            modifier = Modifier.windowInsetsPadding(
                screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            ).paperPageWidth()
        ) {
            Box(Modifier.background(backgroundColor)) { TopRow() }
        }
        LineMenu(this@Paper, toolbarHeight)
        MoreMenu(this@Paper, clipboard, showsLock = windowWidth < LOCK_IN_TOOLBAR)
        OpenPicture()
        OpenBoard(clipboard)
    }
}

@Composable
private fun NotePage.PageColumn(
    isLow: Boolean,
    folders: List<FolderEntity>,
    clipboard: Clipboard,
    showsLock: Boolean,
    onBarHeight: (Dp) -> Unit
) {
    val isCovered = canUse && (linesController.viewing != null || viewModel.sketching != null)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isCovered) Modifier.clearAndSetSemantics {} else Modifier)
            .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .paperPageWidth()
    ) {
        val find = linesController.find
        AnimatedVisibility(!isLow || find.isOpen) {
            Box {
                TopRow()
                FindOverTheTopRow(Modifier.matchParentSize().wrapContentWidth(Alignment.End))
            }
        }

        TopPillRoom(isUnderTopRow = !isLow || find.isOpen)
        Column(modifier = Modifier.weight(1f)) {
            if (uiState.requiresUnlock) {
                LockedNotePanel(onUnlock = { unlockThen { viewModel.reveal() } })
            } else if (uiState.closed != null) {
                Spacer(modifier = Modifier.fillMaxSize())
            } else if (uiState.decryptionError || uiState.notFoundError) {
                NoteProblem(this@PageColumn)
            } else {
                CompositionLocalProvider(LocalClipboard provides clipboard, LocalAlwaysPrivateKeyboard provides uiState.isLocked) {
                    EditorLines(fullState, linesController, header = { TitleAndFolder(folders) }, footer = { BelowTheLines() })
                }
            }
        }
        if (canUse) BottomBar(showsLock, onBarHeight)
    }
}
