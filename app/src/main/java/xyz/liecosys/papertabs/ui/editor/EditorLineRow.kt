// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.ui.components.DragBin
import xyz.liecosys.papertabs.ui.components.LineDirection
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.SpokenField
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.awaitHold
import xyz.liecosys.papertabs.ui.components.binnable
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.rememberStrike
import xyz.liecosys.papertabs.ui.pictures.rememberPicture
import xyz.liecosys.papertabs.ui.sketch.drawingProblem
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

internal val HandleWidth = 40.dp
internal val BoxInset = 10.dp
private val MarkSlot = 24.dp
private val IndentStep = 24.dp
private val LineShape = RoundedCornerShape(PaperTokens.CornerMedium)

@Composable
internal fun LazyItemScope.EditorLineRow(
    line: EditableLine,
    number: Int,
    place: String,
    isOnlyLine: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    isDragging: Boolean,
    focusAt: Int?,
    controller: EditorLinesController
) {
    val key = line.clientKey
    val field = remember(key) { LineField(line.text) }
    remember(field, line.text) { line.text.also(field::follow) }
    val shown = field.value
    SideEffect { field.onDrawn(shown, line.text) }
    DisposableEffect(key) {
        controller.fields[key] = field
        onDispose { if (controller.fields[key] === field) controller.fields.remove(key) }
    }
    val container = LocalPinnableContainer.current
    val isLifted = isDragging || controller.droppedKey == key
    if (controller.focusedKey == key || isLifted) {
        DisposableEffect(container) {
            val pinned = container?.pin()
            onDispose { pinned?.release() }
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (isDragging) 1.015f else 1f,
        animationSpec = PaperMotion.move(),
        label = "lineScale"
    )

    val isSketch = remember(line.picture) { line.isSketch }
    val isVoice = remember(line.picture) { line.picture?.let(Picture::read)?.isVoice == true }
    val spans = rememberSpans(line.text)
    val actions = lineActions(line, spans, isVoice, isSketch, canMoveUp = !isFirst, canMoveDown = !isLast, controller)
    val binId = remember(key) { "line:$key" }
    val lift by animateDpAsState(if (isDragging) 6.dp else 0.dp, PaperMotion.move(), label = "lineLift")
    val arrival = remember { Animatable(if (line.dbId == 0L && focusAt == null) 0f else 1f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, PaperMotion.fade()) }
    Box(
        modifier = Modifier
            .then(if (isLifted) Modifier else Modifier.animateItem(null, PaperMotion.list(), PaperMotion.fade()))
            .zIndex(if (isLifted) 1f else 0f)
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = arrival.value
                if (isLifted) translationY = controller.dragOffset(key)
            }
            .binnable(binId)
    ) {
        LineDirection(line.text) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HandleWidth, end = PageMargin)
                    .shadow(lift, LineShape)
                    .clip(LineShape)
                    .background(if (isLifted) PaperPalette.SurfaceCard else PaperPalette.NoteWell)
                    .drawBehind {
                        if (controller.flashingKey == key) drawRect(PaperPalette.AccentTint.copy(alpha = controller.flash.value))
                    }
                    .padding(horizontal = BoxInset, vertical = 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                val step by animateDpAsState(if (line.isIndented) IndentStep else 0.dp, PaperMotion.move(), label = "lineIndent")
                Spacer(Modifier.width(step.coerceAtLeast(0.dp)))
                LineMark(line, number, onToggle = { controller.toggleChecked(key) })
                val voice = remember(line.picture) { line.picture?.let(Picture::read)?.takeIf { it.isVoice } }
                if (voice != null) {
                    controller.voiceTile(voice, key, Modifier.weight(1f).then(actions))
                } else if (line.picture != null) {
                    PictureTile(line.picture, key, controller, Modifier.weight(1f).then(actions))
                } else {
                    LineText(line, field, spans, place, isOnlyLine, controller, actions, Modifier.weight(1f).alignByBaseline())
                }
                if (line.picture == null) line.uuid?.let { controller.momentChip(it) }
            }
            LineHandle(key, binId, isVisible = !isOnlyLine || line.isPicture, isDragging, controller) {
                when {
                    isVoice -> R.string.reorder_voice
                    isSketch -> R.string.reorder_drawing
                    line.isPicture -> R.string.reorder_picture
                    else -> R.string.reorder_line
                }
            }
        }
        LaunchedEffect(focusAt) {
            if (focusAt != null) controller.landFocus(key, field)
        }
    }
}

@Composable
private fun lineActions(
    line: EditableLine,
    spans: List<SmartSpan>,
    isVoice: Boolean,
    isSketch: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    controller: EditorLinesController
): Modifier {
    val key = line.clientKey
    val openPicture = stringResource(if (isSketch) R.string.open_drawing else R.string.open_picture)
    val openWords = spans.map { stringResource(R.string.open_named, it.text) }
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    val lineType = stringResource(R.string.line_type)
    val moveIn = stringResource(R.string.move_in)
    val moveOut = stringResource(R.string.move_out)
    val deleteLine = stringResource(R.string.delete_line)
    return Modifier.semantics {
        if (line.isHeading) heading()
        customActions = buildList {
            if (line.isPicture && !isVoice) add(CustomAccessibilityAction(openPicture) { controller.view(key); true })
            spans.forEachIndexed { at, span ->
                add(CustomAccessibilityAction(openWords[at]) { controller.tapped = TappedSpan(span, key); true })
            }
            if (canMoveUp) add(CustomAccessibilityAction(moveUp) { controller.move(key, -1); true })
            if (canMoveDown) add(CustomAccessibilityAction(moveDown) { controller.move(key, 1); true })
            if (line.isIndented) add(CustomAccessibilityAction(moveOut) { controller.setIndented(key, false); true })
            if (controller.canMoveIn(key)) add(CustomAccessibilityAction(moveIn) { controller.setIndented(key, true); true })
            if (!line.isPicture) add(CustomAccessibilityAction(lineType) { controller.openMenu(key); true })
            add(CustomAccessibilityAction(deleteLine) { controller.delete(key); true })
        }
    }
}

@Composable
private fun LineText(
    line: EditableLine,
    field: LineField,
    spans: List<SmartSpan>,
    place: String,
    isOnlyLine: Boolean,
    controller: EditorLinesController,
    actions: Modifier,
    modifier: Modifier
) {
    val key = line.clientKey
    val matches by remember(key) { derivedStateOf { controller.find.matches.filter { it.key == key } } }
    val activeMatch by remember(key) { derivedStateOf { controller.find.current?.takeIf { it.key == key } } }
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(activeMatch, controller.find.moves) {
        val match = activeMatch ?: return@LaunchedEffect
        withFrameNanos { }
        val drawn = field.layout ?: return@LaunchedEffect
        if (match.end <= drawn.layoutInput.text.length) reveal.bringIntoView(drawn.getBoundingBox(match.start))
    }
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        if (isOnlyLine && line.text.isEmpty()) {
            Text(
                text = stringResource(R.string.write_a_note),
                style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.TitlePlaceholderInk).written()
            )
        }
        val strike = rememberStrike(line.isChecklist && line.isChecked)
        PaperKeyboard(onBackspaceAtStart = { controller.backspaceAtStart(key, field) }) {
            BasicTextField(
                value = field.value,
                readOnly = !controller.isReady,
                visualTransformation = noteTyping(spans, matches, activeMatch),
                onValueChange = { controller.type(key, field, it) },
                onTextLayout = {
                    field.layout = it
                    strike.onLayout(it)
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                textStyle = (if (line.isHeading) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium.copy(color = strike.color))
                    .written(),
                cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(strike.line)
                    .then(actions)
                    .bringIntoViewRequester(reveal)
                    .tapOnSpan(spans, { field.layout }, { controller.isTyping && controller.focusedKey == key }) {
                        controller.tapped = TappedSpan(it, key)
                    }
                    .focusRequester(field.focus)
                    .onFocusChanged {
                        if (it.isFocused) {
                            controller.focusedKey = key
                        } else if (controller.focusedKey == key) {
                            controller.focusedKey = null
                        }
                    }
                    .onPreviewKeyEvent { controller.onKey(line, field, it) },
                decorationBox = { SpokenField(place, it) }
            )
        }
    }
}

@Composable
private fun BoxScope.LineHandle(
    key: Long,
    binId: String,
    isVisible: Boolean,
    isDragging: Boolean,
    controller: EditorLinesController,
    label: () -> Int
) {
    val handle = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val canDrag by rememberUpdatedState(isVisible)
    Box(
        modifier = Modifier
            .matchParentSize()
            .wrapContentWidth(Alignment.Start)
            .width(HandleWidth)
            .onGloballyPositioned { handle[0] = it }
            .pointerInput(key) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    awaitHold(down) ?: return@awaitEachGesture
                    if (!canDrag) return@awaitEachGesture
                    controller.startDrag(key)
                    DragBin.lift(binId)
                    var finished = false
                    val speed = VelocityTracker()
                    var way = 0f
                    try {
                        finished = verticalDrag(down.id) { change ->
                            val by = change.positionChange().y
                            way += by
                            speed.addPosition(change.uptimeMillis, Offset(0f, way))
                            controller.dragBy(by)
                            handle[0]?.takeIf { it.isAttached }?.let { DragBin.move(it.localToRoot(change.position)) }
                            change.consume()
                        }
                    } finally {
                        val isBinned = DragBin.drop(finished) { controller.deleteDropped(key) }
                        controller.endDrag(cancelled = !finished || isBinned, speed = speed.calculateVelocity().y)
                    }
                }
            }
    ) {
        if (!isVisible) return@Box
        Box(
            modifier = Modifier.padding(start = 6.dp, top = 8.dp).fillMaxWidth().height(firstRow()),
            contentAlignment = Alignment.Center
        ) {
            MorphIcon(
                icon = PaperIcons.MorphDrag,
                contentDescription = stringResource(label()),
                tint = if (isDragging) PaperPalette.PrimaryInk else PaperPalette.MutedOliveTaupe,
                modifier = Modifier.size(PaperTokens.IconMedium)
            )
        }
    }
}

@Composable
private fun PictureTile(written: String, key: Long, controller: EditorLinesController, modifier: Modifier) {
    val picture = remember(written) { Picture.read(written) }
    if (picture == null) {
        Text(stringResource(R.string.picture_unreadable), modifier = modifier)
        return
    }
    val side = LocalWindowInfo.current.containerSize.width
    val loaded = rememberPicture(controller.store, picture, side)
    val description = stringResource(if (picture.isSketch) R.string.drawing_board else R.string.picture)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .heightIn(max = 360.dp)
                .aspectRatio(picture.shownWidth.toFloat() / picture.shownHeight)
                .onGloballyPositioned { controller.pictureBounds[key] = it.boundsInRoot() }
                .paperPress { controller.view(key) }
                .clip(LineShape)
                .background(PaperPalette.NoteWell)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center
        ) {
            val bitmap = loaded.bitmap
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize())
            } else if (loaded.isMissing) {
                Text(
                    stringResource(loaded.problem?.let { drawingProblem(it, R.string.board_unreadable) } ?: R.string.picture_unreadable),
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun firstRow(): Dp {
    val density = LocalDensity.current
    val style = MaterialTheme.typography.bodyMedium
    return remember(density, style) { with(density) { style.lineHeight.toDp() } }
}

@Composable
private fun RowScope.LineMark(line: EditableLine, number: Int, onToggle: () -> Unit) {
    Crossfade(
        targetState = line.lineType,
        animationSpec = PaperMotion.fade(),
        label = "lineMark",
        modifier = Modifier.alignBy(FirstBaseline).layout { measurable, constraints ->
            val mark = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
            val width = mark.width
            layout(width, mark.height) { mark.placeRelative(width - mark.width, 0) }
        }
    ) { lineType ->
        when (lineType) {
            NoteLineEntity.TYPE_CHECKBOX -> Box(Modifier.width(MarkSlot).height(firstRow()), contentAlignment = Alignment.CenterStart) {
                PaperCheckbox(
                    checked = line.isChecked,
                    onCheckedChange = onToggle,
                    modifier = Modifier.offset(x = (-3).dp),
                    boxSize = 18.dp,
                    label = line.text.ifBlank { stringResource(R.string.empty_line) }
                )
            }
            NoteLineEntity.TYPE_BULLET -> MarkText("•", MaterialTheme.typography.titleSmall)
            NoteLineEntity.TYPE_NUMBER -> MarkText(
                "$number.",
                MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe)
            )
        }
    }
}

@Composable
private fun MarkText(text: String, style: TextStyle) = Text(
    text = text,
    style = style.written(),
    maxLines = 1,
    softWrap = false,
    textAlign = TextAlign.End,
    modifier = Modifier.widthIn(min = MarkSlot).padding(end = 6.dp)
)
