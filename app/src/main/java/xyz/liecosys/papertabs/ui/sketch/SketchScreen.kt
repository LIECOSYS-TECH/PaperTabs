// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.SketchPicture
import xyz.liecosys.papertabs.data.sketch.SketchText
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Spot
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.SpokenField
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.brandTyping
import xyz.liecosys.papertabs.ui.components.paperBarSurface
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.pictures.UnsavedDialog
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@Composable
internal fun SketchScreen(
    session: SketchSession,
    from: () -> Rect?,
    clipboard: Clipboard,
    onSave: ((Boolean) -> Unit) -> Unit,
    onDiscard: () -> Unit,
    onDelete: () -> Unit,
    onShare: (StoredSketch) -> Unit,
    onAddPhoto: () -> Unit,
    onClosed: () -> Unit
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val closed by rememberUpdatedState(onClosed)
    var isClosing by remember { mutableStateOf(false) }
    var isAsking by remember { mutableStateOf(false) }
    var showsSpots by remember { mutableStateOf(false) }
    var showsMore by remember { mutableStateOf(false) }
    SideEffect { session.measure = { words, widest -> SketchText.measured(context, words, widest) } }
    LaunchedEffect(Unit) { progress.animateTo(1f, PaperMotion.open()) }
    val close: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            scope.launch {
                progress.animateTo(0f, PaperMotion.back())
                closed()
            }
        }
    }
    val save: () -> Unit = {
        session.finishTyping()
        when {
            session.isSaving || isClosing -> Unit
            !session.isChanged -> {
                onDiscard()
                close()
            }
            else -> onSave { worked ->
                if (worked) close() else {
                    feel(HapticFeedbackType.Reject)
                    PaperSonarController.show(resources.getString(R.string.board_save_failed), tone = SonarTone.DESTRUCTIVE)
                }
            }
        }
    }
    val leave: () -> Unit = {
        if (session.dropper != null) session.dropper = null else if (session.typing != null) session.finishTyping() else if (session.isChanged) isAsking = true else save()
    }
    val sayFull = { PaperSonarController.show(resources.getString(R.string.board_full)) }
    BackHandler(onBack = leave)
    if (isAsking) {
        UnsavedDialog({ isAsking = false }, {
            isAsking = false
            onDiscard()
            close()
        }) {
            isAsking = false
            save()
        }
    }

    CompositionLocalProvider(LocalClipboard provides clipboard) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { } }
                .graphicsLayer {
                    val p = progress.value
                    val small = from()
                    if (size.width > 0f && size.height > 0f) {
                        val left = small?.left ?: (size.width * 0.35f)
                        val top = small?.top ?: (size.height * 0.86f)
                        val width = small?.width ?: (size.width * 0.3f)
                        val scale = width / size.width + (1f - width / size.width) * p
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                        val middle = small?.let { it.top + it.height / 2f - size.height * scale / 2f } ?: top
                        translationX = left * (1f - p)
                        translationY = middle * (1f - p)
                    }
                    alpha = (p * 3f).coerceIn(0f, 1f)
                    clip = p < 0.999f
                    shape = RoundedCornerShape((24.dp.toPx() * (1f - p)).coerceAtLeast(0f))
                }
                .background(PaperPalette.BoardCanvas)
        ) {
            SketchCanvas(session, { feel(HapticFeedbackType.Confirm) }, { sayFull() }, { PaperSonarController.show(resources.getString(R.string.bucket_nothing), key = "bucket") }, Modifier.fillMaxSize())
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(screenInsets()).padding(8.dp)
                    .onSizeChanged { session.coveredTop = it.height.toDouble() + with(density) { 40.dp.toPx() } },
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val canChange = !session.isViewOnly
                Row(Modifier.paperBarSurface(RoundedCornerShape(50)).width(if (canChange) 132.dp else 48.dp).padding(horizontal = 2.dp)) {
                    SketchButton(PaperIcons.MorphCloseX, stringResource(if (canChange) R.string.cancel else R.string.close), onClick = leave)
                    if (canChange) {
                        SketchButton(PaperIcons.MorphUndoArrow, stringResource(R.string.undo), enabled = session.canUndo) { session.undo() }
                        SketchButton(PaperIcons.MorphRedoArrow, stringResource(R.string.redo), enabled = session.canRedo) { session.redo() }
                    }
                }
                Row(Modifier.paperBarSurface(RoundedCornerShape(50)).width(if (canChange) 132.dp else 90.dp).padding(horizontal = 2.dp)) {
                    SketchButton(PaperIcons.MorphSpot, stringResource(R.string.saved_spots)) { showsSpots = true }
                    SketchButton(PaperIcons.MorphMore, stringResource(R.string.more_options)) { showsMore = true }
                    if (canChange) SketchButton(PaperIcons.MorphCheck, stringResource(R.string.done), tint = PaperPalette.AccentTint, onClick = save)
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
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
                    PaperRoundButton(PaperIcons.MorphShowAll, stringResource(R.string.show_all), { session.showAll(density.density) }, Modifier.paperBarSurface(RoundedCornerShape(50)))
                }
                }
                AnimatedVisibility(
                    session.typing != null,
                    enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
                    exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
                ) { TypingBar(session) }
                AnimatedVisibility(
                    session.typing == null,
                    enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
                    exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
                ) {
                    Column(
                        Modifier.widthIn(max = 480.dp).fillMaxWidth()
                            .onSizeChanged { session.coveredBottom = it.height.toDouble() + with(density) { 40.dp.toPx() } }
                            .paperBarSurface(RoundedCornerShape(26.dp)).padding(horizontal = 6.dp)
                    ) {
                        if (session.isViewOnly) {
                            Text(
                                stringResource(R.string.drawing_newer_parts), modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk
                            )
                            return@Column
                        }
                        SketchOptions(session) { sayFull() }
                        Row(Modifier.fillMaxWidth()) {
                            fun tool(next: SketchTool): () -> Unit = { session.use(next) }
                            SketchButton(PaperIcons.MorphEdit, stringResource(R.string.pen), session.tool == SketchTool.Pen, isTool = true, onClick = tool(SketchTool.Pen))
                            SketchButton(PaperIcons.MorphHighlighter, stringResource(R.string.highlighter), session.tool == SketchTool.Highlighter, isTool = true, onClick = tool(SketchTool.Highlighter))
                            SketchButton(PaperIcons.MorphBucket, stringResource(R.string.bucket), session.tool == SketchTool.Bucket, isTool = true, onClick = tool(SketchTool.Bucket))
                            SketchButton(PaperIcons.MorphEraser, stringResource(R.string.eraser), session.tool == SketchTool.Rubber, isTool = true, onClick = tool(SketchTool.Rubber))
                            SketchButton(PaperIcons.MorphPointer, stringResource(R.string.choose_tool), session.tool == SketchTool.Pick, isTool = true, onClick = tool(SketchTool.Pick))
                            SketchButton(PaperIcons.MorphLetter, stringResource(R.string.type_tool), session.tool == SketchTool.Type, isTool = true, onClick = tool(SketchTool.Type))
                            SketchButton(PaperIcons.MorphPicture, stringResource(R.string.add_photo_to_board), onClick = onAddPhoto)
                        }
                    }
                }
            }
        }
        MoreSheet(showsMore, { showsMore = false }, session, onShare = {
            session.finishTyping()
            onShare(session.shared)
        }, onDelete = {
            onDelete()
            close()
        })
        SpotSheet(showsSpots, { showsSpots = false }, session)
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
    Row(
        Modifier.widthIn(max = 480.dp).fillMaxWidth().paperBarSurface(RoundedCornerShape(26.dp)).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f).heightIn(min = 40.dp).padding(vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
            if (value.text.isEmpty()) Text(label, color = PaperPalette.MutedOliveTaupe, style = MaterialTheme.typography.bodyMedium)
            PaperKeyboard {
                BasicTextField(
                    value = value,
                    onValueChange = {
                        val next = if (it.text.length > MOST_TEXT) value else it
                        value = next
                        typing.text = next.text
                    },
                    visualTransformation = brandTyping(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.PrimaryInk),
                    cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    decorationBox = { SpokenField(label, it) }
                )
            }
        }
        PaperRoundButton(PaperIcons.MorphCheck, stringResource(R.string.done_writing), { session.finishTyping() }, tint = PaperPalette.AccentTint)
    }
}

private const val MOST_TEXT = 2_000

@Composable
private fun MoreSheet(isOpen: Boolean, onClose: () -> Unit, session: SketchSession, onShare: () -> Unit, onDelete: () -> Unit) {
    PaperMenuSheet(isOpen, onClose) {
        if (!session.isViewOnly) BoardLook(session, onClose)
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
    Text(stringResource(R.string.paper_look), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(Paper.Dots to R.string.paper_dots, Paper.Plain to R.string.paper_plain, Paper.Lines to R.string.paper_lines, Paper.Squares to R.string.paper_squares)
            .forEach { (paper, name) -> PaperChip(stringResource(name), session.sketch.paper == paper, { session.usePaper(paper) }) }
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.board_color), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        PaperChip(stringResource(R.string.board_color_paper), session.sketch.board == 0, { session.useBoard(0) })
    }
    Row(Modifier.padding(horizontal = 6.dp)) { InkRow(session, session.sketch.board, isDark = false, onDropper = onClose) { session.useBoard(it) } }
    Text(stringResource(R.string.board_drawing), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    val options by FontStyleStore.boardOptions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    BoardOption.entries.forEach { option ->
        PaperSwitchRow(
            title = stringResource(option.title),
            about = stringResource(option.about),
            checked = option.key in options,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            onCheckedChange = { isOn -> FontStyleStore.setBoardOptions(context, if (isOn) options + option.key else options - option.key) }
        )
    }
}

private val SpotWidth = 56.dp
private val SpotHeight = 72.dp

@Composable
private fun SpotSheet(isOpen: Boolean, onClose: () -> Unit, session: SketchSession) {
    PaperMenuSheet(isOpen, onClose) {
        Text(stringResource(R.string.saved_spots), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        if (!session.isViewOnly) PaperMenuRow(stringResource(R.string.keep_spot), PaperIcons.MorphPlus, onClick = { session.keepSpot() })
        session.sketch.spots.forEach { spot ->
            val name = stringResource(R.string.spot_name, spot.number)
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperTapSurface(
                    onClick = {
                        onClose()
                        session.fly(spot)
                    },
                    shape = RoundedCornerShape(PaperTokens.CornerSmall),
                    outer = Modifier.weight(1f),
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        SpotPicture(session, spot)
                        Text(name, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                if (!session.isViewOnly) PaperRoundButton(PaperIcons.MorphTrashIdle, stringResource(R.string.delete_spot, spot.number), { session.forgetSpot(spot) }, tint = PaperPalette.DeleteIconTint)
            }
        }
    }
}

@Composable
private fun SpotPicture(session: SketchSession, spot: Spot) {
    val context = LocalContext.current
    val isDark = PaperPalette.isDarkMode
    val density = LocalDensity.current
    val sketch = session.sketch
    val picture by produceState<android.graphics.Bitmap?>(null, spot, sketch, isDark) {
        val width = with(density) { SpotWidth.roundToPx() }
        val height = with(density) { SpotHeight.roundToPx() }
        val view = SketchView(spot.x, spot.y, spot.scale * minOf(width / session.width.coerceAtLeast(1.0), height / session.height.coerceAtLeast(1.0)))
        value = withContext(Dispatchers.Default) { SketchPicture.drawn(context, sketch, view, width, height, isDark) }
    }
    Box(Modifier.size(SpotWidth, SpotHeight).clip(RoundedCornerShape(PaperTokens.CornerSmall)).background(PaperPalette.CanvasWell)
        .border(1.dp, PaperPalette.SheetEdge, RoundedCornerShape(PaperTokens.CornerSmall))) {
        picture?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize()) }
    }
}
