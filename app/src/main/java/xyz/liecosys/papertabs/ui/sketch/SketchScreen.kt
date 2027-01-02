// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.Side
import xyz.liecosys.papertabs.data.sketch.SketchPicture
import xyz.liecosys.papertabs.data.sketch.SketchText
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.data.sketch.shownColor
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.SpokenField
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.brandTyping
import xyz.liecosys.papertabs.ui.components.paperBarSurface
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.pictures.UnsavedDialog
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val KEEP_TOOLS_MS = 1_000L
private const val UNDER_FINGER = 0.4f

@Composable
internal fun SketchScreen(
    session: SketchSession,
    from: () -> Rect?,
    clipboard: Clipboard,
    onSave: ((Boolean) -> Unit) -> Unit,
    onDiscard: () -> Unit,
    onDelete: () -> Unit,
    onShare: (StoredSketch, Bounds?, Boolean) -> Unit,
    onAddPhoto: () -> Unit,
    onCrop: (Photo) -> Unit = {},
    onClosed: () -> Unit
) {
    val page = rememberSketchPage(session, SketchExits(onSave, onDiscard, onDelete, onShare, onClosed))
    val density = LocalDensity.current.density
    val feel = rememberFeel()
    val keys = remember { FocusRequester() }
    page.StartsWithItsPicture()
    page.KeepsTheTools()
    LaunchedEffect(Unit) { page.progress.animateTo(1f, PaperMotion.open()) }
    BackHandler(enabled = !page.canShrink) { page.leave() }
    PredictiveBackHandler(enabled = page.canShrink) { swipe -> page.followBack { move -> swipe.collect { move(it) } } }
    LaunchedEffect(session.typing == null) { if (session.typing == null) runCatching { keys.requestFocus() } }
    if (page.isAsking) UnsavedDialog({ page.isAsking = false }, { page.discard() }) { page.saveAndClose() }

    CompositionLocalProvider(LocalClipboard provides clipboard) {
        Box(
            Modifier
                .fillMaxSize()
                .onKeyEvent { session.press(it, density, { page.leave() }) { page.sayFull() } }
                .focusRequester(keys)
                .focusTarget()
                .pointerInput(Unit) { detectTapGestures { } }
                .graphicsLayer { growFrom(from(), page.progress.value) }
                .background(PaperPalette.BoardCanvas)
        ) {
            SketchCanvas(
                session = session,
                onSnap = { feel(HapticFeedbackType.Confirm) },
                onFull = { page.sayFull() },
                onOpen = { opening, pour -> page.foundOpen(opening, pour) },
                onTick = { feel(HapticFeedbackType.SegmentFrequentTick) },
                onLocked = { page.say(R.string.this_is_locked) },
                onStylus = { page.foundStylus() },
                modifier = Modifier.fillMaxSize()
            )
            BoardReader(session)
            LostArrow(session)
            page.TopBars()
            page.BottomBars(onAddPhoto, onCrop, Modifier.align(Alignment.BottomCenter))
            BoardOffers(session) { page.sayFull() }
        }
        MoreSheet(page.showsMore, { page.showsMore = false }, session, onShare = { page.shareAll() }, onDelete = { page.delete() })
        SpotSheet(page.showsSpots, { page.showsSpots = false }, session) { page.say(R.string.spots_full) }
    }
}

private fun GraphicsLayerScope.growFrom(small: Rect?, p: Float) {
    if (size.width > 0f && size.height > 0f) {
        val left = small?.left ?: (size.width * 0.35f)
        val top = small?.top ?: (size.height * 0.86f)
        val width = small?.width ?: (size.width * 0.3f)
        val scale = width / size.width + (1f - width / size.width) * p
        scaleX = scale
        scaleY = scale
        transformOrigin = TransformOrigin(0f, 0f)
        val middle = small?.let { it.top + it.height / 2f - size.height * scale / 2f } ?: top
        translationX = left * (1f - p)
        translationY = middle * (1f - p)
    }
    alpha = (p * 3f).coerceIn(0f, 1f)
    clip = p < 0.999f
    shape = RoundedCornerShape((24.dp.toPx() * (1f - p)).coerceAtLeast(0f))
}

@Composable
private fun SketchPage.StartsWithItsPicture() {
    val context = LocalContext.current
    val isDarkTheme = PaperPalette.isDarkMode
    remember(session) {
        val picture = session.origin?.let(Picture::read)
        val seen = picture?.let { PictureBitmaps.lookOf(it, isDarkTheme) }
        if (seen != null) {
            val frame = SketchPicture.framed(session.sketch)
            val view = SketchView(frame.centerX, frame.centerY, minOf(seen.width / frame.width, seen.height / frame.height))
            session.firstLook = Kept(
                Film(seen, view, seen.width, seen.height),
                session.sketch.items,
                Look(session.sketch.board, isDarkTheme && session.sketch.board == 0, 0, 0),
                0,
                true
            )
        }
        session
    }
    SideEffect { session.measure = { words, widest -> SketchText.measured(context, words, widest) } }
    SideEffect { session.say = { say(it) } }
}

@Composable
private fun SketchPage.KeepsTheTools() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { snapshotFlow { SketchTools.written() }.drop(1).collectLatest {
        delay(KEEP_TOOLS_MS)
        SketchTools.keep(context)
    } }
    DisposableEffect(Unit) { onDispose { SketchTools.keep(context) } }
}

@Composable
private fun SketchPage.TopBars() {
    val room = with(LocalDensity.current) { 40.dp.toPx() }
    val canChange = !session.isViewOnly
    val topSeen by animateFloatAsState(if (session.under == 1) UNDER_FINGER else 1f, PaperMotion.fade(), label = "topSeen")
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = topSeen }.windowInsetsPadding(screenInsets()).padding(8.dp)
            .onSizeChanged { session.coveredTop = it.height.toDouble() + room },
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.paperBarSurface(RoundedCornerShape(50)).width(if (canChange) 132.dp else 48.dp).padding(horizontal = 2.dp)) {
                SketchButton(
                    PaperIcons.MorphCloseX,
                    stringResource(if (canChange) R.string.cancel else R.string.close),
                    onClick = { leave() }
                )
                if (canChange) {
                    SketchButton(
                        PaperIcons.MorphUndoArrow,
                        stringResource(R.string.undo),
                        enabled = session.canUndo || session.isBusy,
                        repeats = { session.undo() }
                    ) { step(isRedo = false) }
                    SketchButton(
                        PaperIcons.MorphRedoArrow,
                        stringResource(R.string.redo),
                        enabled = session.canRedo,
                        repeats = { session.redo() }
                    ) { step(isRedo = true) }
                }
            }
            UndoWord(session, Modifier.padding(start = 8.dp))
        }
        Row(Modifier.paperBarSurface(RoundedCornerShape(50)).width(if (canChange) 132.dp else 90.dp).padding(horizontal = 2.dp)) {
            SketchButton(PaperIcons.MorphSpot, stringResource(R.string.saved_spots)) { showsSpots = true }
            SketchButton(PaperIcons.MorphMore, stringResource(R.string.more_options)) { showsMore = true }
            if (canChange) {
                SketchButton(PaperIcons.MorphCheck, stringResource(R.string.done), tint = PaperPalette.AccentTint, onClick = { save() })
            }
        }
    }
}

@Composable
private fun SketchPage.BottomBars(onAddPhoto: () -> Unit, onCrop: (Photo) -> Unit, modifier: Modifier) {
    val density = LocalDensity.current
    val bottomSeen by animateFloatAsState(if (session.under == 2) UNDER_FINGER else 1f, PaperMotion.fade(), label = "bottomSeen")
    Column(
        modifier.fillMaxWidth().graphicsLayer { alpha = bottomSeen }
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.align(Alignment.End).padding(bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                session.typing == null,
                enter = scaleIn(PaperMotion.menu()) + fadeIn(PaperMotion.fade()),
                exit = scaleOut(PaperMotion.menuBack()) + fadeOut(PaperMotion.fade())
            ) { ZoomPill(session) }
            AnimatedVisibility(
                session.sketch.items.isNotEmpty() && session.typing == null,
                modifier = Modifier.padding(start = 8.dp),
                enter = scaleIn(PaperMotion.menu()) + fadeIn(PaperMotion.fade()),
                exit = scaleOut(PaperMotion.menuBack()) + fadeOut(PaperMotion.fade())
            ) {
                PaperRoundButton(
                    PaperIcons.MorphShowAll,
                    stringResource(R.string.show_all),
                    { session.showAll(density.density) },
                    Modifier.paperBarSurface(RoundedCornerShape(50))
                )
            }
        }
        AnimatedVisibility(
            session.typing != null,
            enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
            exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
        ) { TypingBar(session) }
        AnimatedVisibility(
            session.typing == null && !session.isDragging,
            enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
            exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
        ) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .onSizeChanged {
                        if (!session.isDragging) session.coveredBottom = it.height.toDouble() + with(density) { 40.dp.toPx() }
                    }
                    .paperBarSurface(RoundedCornerShape(26.dp)).padding(horizontal = 6.dp)
            ) {
                if (session.isViewOnly) {
                    Text(
                        stringResource(R.string.drawing_newer_parts), modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk
                    )
                    return@Column
                }
                SketchOptions(session, { sayFull() }, onCrop) { sharePicked() }
                ToolRow(session, onAddPhoto)
            }
        }
    }
}

@Composable
private fun ToolRow(session: SketchSession, onAddPhoto: () -> Unit) {
    val tools = listOf(
        Triple(SketchTool.Pen, PaperIcons.MorphEdit, R.string.pen),
        Triple(SketchTool.Highlighter, PaperIcons.MorphHighlighter, R.string.highlighter),
        Triple(SketchTool.Bucket, PaperIcons.MorphBucket, R.string.bucket),
        Triple(SketchTool.Rubber, PaperIcons.MorphEraser, R.string.eraser),
        Triple(SketchTool.Pick, PaperIcons.MorphPointer, R.string.choose_tool),
        Triple(SketchTool.Type, PaperIcons.MorphLetter, R.string.type_tool)
    )
    Row(Modifier.fillMaxWidth()) {
        tools.forEach { (tool, icon, label) ->
            val isOn = session.tool == tool
            SketchButton(
                icon,
                stringResource(label),
                isOn,
                isTool = true,
                onClick = { if (isOn && tool == SketchTool.Rubber) session.useBefore() else session.use(tool) }
            )
        }
        SketchButton(PaperIcons.MorphPicture, stringResource(R.string.add_photo_to_board), onClick = onAddPhoto)
    }
}

@Composable
private fun TypingBar(session: SketchSession) {
    var last by remember { mutableStateOf<Typing?>(null) }
    session.typing?.let { last = it }
    val typing = last ?: return
    val density = LocalDensity.current.density
    val focus = remember { FocusRequester() }
    var value by remember(typing) { mutableStateOf(TextFieldValue(typing.text, TextRange(typing.text.length))) }
    LaunchedEffect(typing) {
        session.lookAtTyping(density)
        runCatching { focus.requestFocus() }
    }
    val label = stringResource(R.string.type_here)
    LaunchedEffect(typing.text) { if (value.text != typing.text) value = TextFieldValue(typing.text, TextRange(typing.text.length)) }
    val resources = LocalResources.current
    val isDark = boardIsDark(session)
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().paperBarSurface(RoundedCornerShape(26.dp))) {
        InkRow(session, typing.color, isDark) {
            typing.color = it
            if (typing.id == null) SketchTools.textColor = it
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val scale = session.view?.scale ?: density.toDouble()
            Box(Modifier.weight(1f)) {
                SizeRow(
                    (typing.size * scale / density).toFloat().coerceIn(
                        SketchTools.SMALLEST_TEXT,
                        SketchTools.LARGEST_TEXT
                    ), SketchTools.SMALLEST_TEXT, SketchTools.LARGEST_TEXT,
                    stringResource(R.string.text_size), Color(shownColor(typing.color, isDark))
                ) {
                    typing.size = it * density / scale
                    if (typing.id == null) SketchTools.text = it
                }
            }
            Row(Modifier.width(96.dp)) {
                SketchButton(PaperIcons.MorphBold, stringResource(R.string.text_bold), typing.isBold, isTool = true) {
                    typing.isBold = !typing.isBold
                    if (typing.id == null) SketchTools.isBold = typing.isBold
                }
                val side = if (typing.isLabel && typing.side == Side.Start) Side.Middle else typing.side
                val (icon, name) = when (side) {
                    Side.Start -> PaperIcons.MorphSideLeft to R.string.side_left
                    Side.Middle -> PaperIcons.MorphSideMiddle to R.string.side_middle
                    Side.End -> PaperIcons.MorphSideRight to R.string.side_right
                }
                SketchButton(icon, stringResource(R.string.text_side), state = stringResource(name)) {
                    typing.side = if (typing.isLabel) (
                        if (side == Side.Middle) Side.End else Side.Middle
                    ) else Side.entries[(side.ordinal + 1) % Side.entries.size]
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f).heightIn(min = 40.dp).padding(vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) Text(label, color = PaperPalette.MutedOliveTaupe, style = MaterialTheme.typography.bodyMedium)
                PaperKeyboard {
                    BasicTextField(
                        value = value,
                        visualTransformation = brandTyping(),
                        onValueChange = {
                            val next = if (it.text.length <= MOST_TEXT) it else TextFieldValue(
                                it.text.take(MOST_TEXT).let { text -> if (text.last().isHighSurrogate()) text.dropLast(1) else text },
                                TextRange(MOST_TEXT)
                            )
                            if (next !== it) PaperSonarController.show(resources.getString(R.string.text_too_long), key = "board")
                            value = next
                            typing.write(next.text)
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.PrimaryInk),
                        cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        decorationBox = { SpokenField(label, it) }
                    )
                }
            }
            PaperRoundButton(
                PaperIcons.MorphCheck,
                stringResource(R.string.done_writing),
                { session.finishTyping() },
                tint = PaperPalette.AccentTint
            )
        }
    }
}

private const val MOST_TEXT = 2_000

@Composable
private fun MoreSheet(isOpen: Boolean, onClose: () -> Unit, session: SketchSession, onShare: () -> Unit, onDelete: () -> Unit) {
    PaperMenuSheet(isOpen, onClose) {
        if (!session.isViewOnly) {
            var corner by remember { mutableStateOf(Offset.Zero) }
            Column(Modifier.onGloballyPositioned { corner = it.positionInWindow() }.pointerInput(session) {
                awaitEachGesture {
                    val at = corner + awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
                    session.chipAt = at.x to at.y
                }
            }) { BoardLook(session, onClose) }
        }
        PaperMenuRow(stringResource(R.string.share_drawing), PaperIcons.MorphShare, enabled = !session.sketch.isEmpty, onClick = {
            onClose()
            onShare()
        })
        PaperMenuRow(stringResource(R.string.delete_drawing), PaperIcons.MorphTrashIdle, tint = PaperPalette.DeleteIconTint, onClick = {
            onClose()
            onDelete()
        })
    }
}

@Composable
private fun BoardLook(session: SketchSession, onClose: () -> Unit) {
    Text(
        stringResource(R.string.paper_look),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            Paper.Dots to R.string.paper_dots,
            Paper.Plain to R.string.paper_plain,
            Paper.Lines to R.string.paper_lines,
            Paper.Squares to R.string.paper_squares
        )
            .forEach { (paper, name) -> PaperChip(stringResource(name), session.sketch.paper == paper, { session.usePaper(paper) }) }
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.board_color), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        PaperChip(stringResource(R.string.board_color_paper), session.sketch.board == 0, { session.useBoard(0) })
    }
    Row(Modifier.padding(horizontal = 6.dp)) {
        InkRow(session, session.sketch.board, isDark = false, onDropper = onClose) { session.useBoard(it) }
    }
    Text(
        stringResource(R.string.board_drawing),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
    val options by AppSettings.boardOptions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    BoardOption.entries.forEach { option ->
        PaperSwitchRow(
            title = stringResource(option.title),
            about = stringResource(option.about),
            checked = option.key in options,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            onCheckedChange = { isOn -> AppSettings.boardOptions.set(context, if (isOn) options + option.key else options - option.key) }
        )
    }
}
