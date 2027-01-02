// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import xyz.liecosys.papertabs.ui.board.LocalOpenNote
import xyz.liecosys.papertabs.ui.board.MainBoardScreen
import xyz.liecosys.papertabs.ui.components.LocalNavVisibilityScope
import xyz.liecosys.papertabs.ui.components.LocalSharedTransitionScope
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val WIDE_ENOUGH = 840
private const val TABLET = 600
private const val BOARD_SHARE = 0.38f
private val BoardWidths = 340.dp..440.dp
private val RowHeight = 36.dp

@Composable
internal fun boardHalfWidth(): Dp? {
    val window = LocalConfiguration.current
    if (window.screenWidthDp < WIDE_ENOUGH || window.smallestScreenWidthDp < TABLET) return null
    return (window.screenWidthDp * BOARD_SHARE).dp.coerceIn(BoardWidths)
}

private class PartOfTheWindow(private val whole: WindowInfo, private val width: Int) : WindowInfo by whole {
    override val containerSize: IntSize get() = IntSize(width, whole.containerSize.height)
}

@Composable
internal fun AsItsOwnWindow(width: Dp?, content: @Composable () -> Unit) {
    val whole = LocalConfiguration.current
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    val part = remember(whole, width) {
        if (width == null) whole else Configuration(whole).apply {
            screenWidthDp = width.value.toInt()
            smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
        }
    }
    val info = remember(window, density, width) {
        if (width == null) window else PartOfTheWindow(window, with(density) { width.roundToPx() })
    }
    CompositionLocalProvider(LocalConfiguration provides part, LocalWindowInfo provides info, content = content)
}

@Composable
internal fun AppPages.BoardHalf(width: Dp) {
    val entry by nav.currentBackStackEntryAsState()
    val rowHeight = with(LocalDensity.current) { RowHeight.toPx() }
    Box(
        Modifier
            .width(width)
            .fillMaxHeight()
            .clipToBounds()
            .consumeWindowInsets(screenInsets().only(WindowInsetsSides.End))
            .pointerInput(rowHeight) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDown() } ?: continue
                        touched = Rect(0f, down.position.y - rowHeight, 1f, down.position.y + rowHeight)
                    }
                }
            }
    ) {
        AsItsOwnWindow(width) {
            CompositionLocalProvider(
                LocalSharedTransitionScope provides null,
                LocalNavVisibilityScope provides null,
                LocalOpenNote provides entry?.arguments?.getLong("noteId")
            ) {
                MainBoardScreen(
                    viewModel = boardViewModel,
                    onOpenNote = ::openBeside,
                    onOpenSettings = { openBeside(ROUTE_SETTINGS) },
                    onBackUp = backup::open,
                    onOpenTrash = { openBeside(ROUTE_TRASH) },
                    onOpenDrawing = { arrivals.file = it }
                )
            }
        }
    }
}

@Composable
internal fun NoNoteOpen() {
    Box(Modifier.fillMaxSize().background(PaperPalette.CanvasWell), contentAlignment = Alignment.Center) {
        Text(
            stringResource(R.string.choose_a_note),
            style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe)
        )
    }
}
