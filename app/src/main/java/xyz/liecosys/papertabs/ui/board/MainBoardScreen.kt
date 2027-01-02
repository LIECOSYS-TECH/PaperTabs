// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min
import xyz.liecosys.papertabs.ui.components.BarHeight
import xyz.liecosys.papertabs.ui.components.NewUnderTheFinger
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
fun MainBoardScreen(
    viewModel: MainBoardViewModel,
    onOpenNote: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onBackUp: () -> Unit = {},
    onOpenTrash: () -> Unit = {},
    onOpenDrawing: (Uri) -> Unit = {}
) {
    val page = rememberBoardPage(viewModel, BoardExits(onOpenNote, onOpenSettings, onBackUp, onOpenTrash))
    val shown = page.rememberShown()
    page.follow(shown)
    val files = page.rememberFiles(onOpenDrawing)
    val drawerWidth = min(320, LocalConfiguration.current.screenWidthDp - 56).dp
    val drawerWidthPx = with(LocalDensity.current) { drawerWidth.toPx() }
    NewUnderTheFinger(Triple(page.isSelectionMode, page.isSearchActive, page.drawerState.targetValue))
    page.FollowsTheFolder(shown, drawerWidthPx)
    page.FollowsTheNotes(shown)
    page.TakesBackAndKeys(shown)
    page.BoardAndDrawer(shown, files, drawerWidth)
    page.BoardSheets(shown, files)
}

@Composable
private fun BoardPage.BoardAndDrawer(shown: BoardShown, files: BoardFiles, drawerWidth: Dp) {
    val isWideScreen = LocalConfiguration.current.smallestScreenWidthDp >= 600
    if (isWideScreen) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Start))
                    .width(248.dp)
                    .background(PaperPalette.BoardCanvas)
            ) {
                Drawer(shown, isWideScreen, files)
            }
            Board(shown, files, isWideScreen, Modifier.weight(1f).consumeWindowInsets(screenInsets().only(WindowInsetsSides.Start)))
        }
    } else {
        ModalNavigationDrawer(
            gesturesEnabled = !drawerState.isAnimationRunning,
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerState = drawerState,
                    drawerContainerColor = PaperPalette.BoardCanvas,
                    modifier = Modifier.width(drawerWidth)
                ) {
                    Drawer(shown, isWideScreen, files)
                }
            }
        ) {
            Board(shown, files, isWideScreen, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun BoardPage.Board(shown: BoardShown, files: BoardFiles, isWideScreen: Boolean, modifier: Modifier) = with(shown) {
    Box(modifier.background(PaperPalette.BoardCanvas)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        ) {
            BoardTop(shown, isWideScreen)
            BoardOffer(
                notes = uiState.notes,
                isQuiet = isSelectionMode || isSearchActive || filterType != BoardFilterType.ALL || filterColorHex != null,
                onBackUp = exits.onBackUp
            )
            if (
                !uiState.isLoaded ||
                (displayedNotes.isEmpty() && query.isNotEmpty() && hits.isStillLoading)
            ) OpeningNotes() else Cards(shown, files, roomBelow())
        }
        BoardBottom(shown, Modifier.align(Alignment.BottomCenter))
        BoardMenu(this@Board, shown)
    }
}

@Composable
private fun roomBelow(): Dp {
    val density = LocalDensity.current
    val navigationHeight = with(density) { screenInsets().getBottom(this).toDp() }
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val keyboardHeight by produceState(0, density) {
        snapshotFlow { ime.getBottom(density) to imeTarget.getBottom(density) }.collect { (now, target) -> if (now == target) value = now }
    }
    return maxOf(navigationHeight, with(density) { keyboardHeight.toDp() }) + BarHeight + 24.dp
}
