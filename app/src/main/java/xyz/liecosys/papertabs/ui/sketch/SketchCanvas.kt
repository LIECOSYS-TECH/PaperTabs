// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.Opening
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.shownColor
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
internal fun boardIsDark(session: SketchSession) = PaperPalette.isDarkMode && session.sketch.board == 0

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SketchCanvas(
    session: SketchSession,
    onSnap: () -> Unit,
    onFull: () -> Unit,
    onOpen: (Opening?, Pour) -> Unit,
    onTick: () -> Unit = {},
    onLocked: () -> Unit = {},
    onStylus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val calls by rememberUpdatedState(BoardCalls(onSnap, onFull, onOpen, onTick, onLocked, onStylus))
    val density = LocalDensity.current.density
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var decoded by remember { mutableIntStateOf(0) }
    val painter = remember(session, context) {
        SketchPainter(context) { work ->
            scope.launch {
                withContext(Dispatchers.Default) { work() }
                decoded++
            }
        }
    }
    val films = remember(session, context) { SketchFilms(context, session) }
    val isReduced = rememberReducedMotion()
    val morph = remember { Animatable(1f) }
    BoardMotion(session, films, morph, isReduced) { calls }
    val isDark = boardIsDark(session)
    val board = session.sketch.board
    val accent = PaperPalette.AccentTint
    val paperColor = if (board == 0) PaperPalette.BoardCanvas else Color(board)
    SideEffect { session.seenBoard = if (isDark) shownColor(paperColor.toArgb(), true) else paperColor.toArgb() }
    val description = pluralStringResource(R.plurals.drawing_holds, session.sketch.items.size, session.sketch.items.size)

    val darkNow by rememberUpdatedState(isDark)
    SideEffect { session.colorAt = { x, y -> films.colorAt(x, y, paperColor.toArgb()) } }
    LaunchedEffect(films) { films.run { darkNow } }
    LaunchedEffect(films) { snapshotFlow { films.shown?.revision }.collect { if (it != null) session.filmed(it) } }

    val fate = remember { Fate() }
    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { session.resize(it.width.toDouble(), it.height.toDouble(), density) }
            .semantics { contentDescription = description }
            .motionEventSpy {
                fate.isTakenAway = it.actionMasked == MotionEvent.ACTION_CANCEL || it.flags and MotionEvent.FLAG_CANCELED != 0
            }
            .pointerInput(session) { followFingers(session, fate, isReduced) { calls } }
    ) {
        BoardPaper(session, films, density, Modifier.matchParentSize())
        Canvas(Modifier.matchParentSize()) {
            decoded
            drawInk(session, films, painter, isDark)
        }
        Canvas(Modifier.matchParentSize()) { drawMoving(session, films, painter, isDark, accent, paperColor, morph.value) }
        BucketSigns(session, isReduced, Modifier.matchParentSize())
        Magnifier(session, Modifier.matchParentSize())
    }
}

@Composable
private fun BoardPaper(session: SketchSession, films: SketchFilms, density: Float, modifier: Modifier) {
    val plainInk = PaperPalette.PrimaryInk
    val plainPaper = PaperPalette.BoardCanvas
    Canvas(modifier) {
        val view = session.view ?: return@Canvas
        val crossing = session.crossing
        fun paper(board: Int, paper: Paper) {
            val ink = if (board == 0) plainInk else tickOn(Color(board))
            drawRect(if (board == 0) plainPaper else Color(board))
            if (crossing != null) drawPaper(paper, crossing.view, ink, density, 1f - crossing.share.value)
            drawPaper(paper, view, ink, density, crossing?.share?.value ?: 1f)
        }
        val spreading = session.spreading?.takeIf { it.old.board != session.sketch.board || it.old.paper != session.sketch.paper }
        if (spreading != null) paper(spreading.old.board, spreading.old.paper)
        if (spreading == null) paper(session.sketch.board, session.sketch.paper)
        else if ((films.shown?.revision ?: -1L) >= spreading.revision) {
            clipPath(
                circleOf(spreading, view, size.width.toDouble(), size.height.toDouble()).asComposePath()
            ) { paper(session.sketch.board, session.sketch.paper) }
        }
    }
}
