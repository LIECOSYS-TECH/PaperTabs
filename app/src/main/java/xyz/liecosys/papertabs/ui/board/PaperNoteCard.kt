// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.ui.pictures.rememberPicture
import xyz.liecosys.papertabs.ui.theme.fadingColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import xyz.liecosys.papertabs.ui.components.rememberStrike
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.components.PartShape
import androidx.compose.ui.graphics.Shape
import kotlin.math.roundToInt
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.AnimatedVisibility
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.components.pressTint
import xyz.liecosys.papertabs.ui.components.pressDown
import androidx.compose.ui.res.pluralStringResource
import xyz.liecosys.papertabs.data.foldedContains
import xyz.liecosys.papertabs.data.foldForSearch
import xyz.liecosys.papertabs.data.numberLines
import xyz.liecosys.papertabs.ui.components.LineDirection
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.ZoneId
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.reminder.localTime
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.PageSource
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.TapeStrip
import xyz.liecosys.papertabs.ui.components.dateText
import xyz.liecosys.papertabs.ui.components.keepItsLayout
import xyz.liecosys.papertabs.ui.components.sharedCard
import xyz.liecosys.papertabs.ui.components.timeText
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

internal val TAPE_ABOVE = 7.dp
private const val CARD_PICTURE_SIDE = 480

internal fun restingTilt(noteId: Long): Float = when ((noteId % 4L).toInt()) {
    0 -> -1.2f
    1 -> -0.8f
    2 -> -1.4f
    else -> -1.0f
}

internal fun cardSource(noteId: Long, colorHex: String) =
    PageSource(PaperPalette.colorFromHex(colorHex), PaperTokens.CornerMedium, TAPE_ABOVE, restingTilt(noteId))

private val AtRest = RoundedCornerShape(PaperTokens.CornerMedium)

private class CardSize { var last: Size? = null }

@Stable
private class CardTurn(private val before: Size?, private val share: Animatable<Float, AnimationVector1D>, private val seen: CardSize) {
    fun shapeIn(size: Size, corner: Float): Shape =
        if (before == null || share.value >= 1f) AtRest else PartShape(Rect(Offset.Zero, sizeIn(size)), corner)

    val contentAlpha get() = ((share.value - 0.3f) / 0.7f).coerceIn(0f, 1f)

    fun sizeIn(size: Size): Size = if (before == null || share.value >= 1f) size else lerp(before, size, share.value)

    val middleShift: Float
        get() = seen.last?.let { (sizeIn(it).width - it.width) / 2f } ?: 0f

    fun keep(size: IntSize) {
        seen.last = size.toSize()
    }
}

@Composable
private fun rememberCardTurn(isRow: Boolean): CardTurn {
    val seen = remember { CardSize() }
    val share = remember(isRow) { Animatable(if (seen.last == null) 1f else 0f) }
    LaunchedEffect(share) { share.animateTo(1f, PaperMotion.list()) }
    return remember(isRow) { CardTurn(seen.last, share, seen) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PaperNoteCard(
    noteWithLines: NoteWithLines,
    isDragging: Boolean,
    isSelected: Boolean = false,
    searchQuery: String = "",
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    ignoreLongPress: () -> Boolean = { false },
    dragHandle: Modifier? = null,
    isSelecting: Boolean = false,
    height: Dp? = null,
    onHandleHold: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val note = noteWithLines.note
    val feel = rememberFeel()
    var isPressed by remember { mutableStateOf(false) }
    val isReduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentIgnoreLongPress by rememberUpdatedState(ignoreLongPress)

    val visibleLines = remember(noteWithLines) {
        noteWithLines.sortedLines().filter { it.lineType != NoteLineEntity.TYPE_PICTURE && it.text.isNotBlank() }
    }
    val pictures = remember(noteWithLines) {
        if (noteWithLines.note.isLocked) emptyList() else noteWithLines.sortedLines().filter { it.lineType == NoteLineEntity.TYPE_PICTURE }
    }
    val checklistLines = remember(visibleLines) {
        visibleLines.filter { it.lineType == NoteLineEntity.TYPE_CHECKBOX || it.isChecklist }
    }
    val checkedCount = remember(checklistLines) {
        checklistLines.count { it.isChecked }
    }
    val hideLockedTitles by FontStyleStore.hideLockedTitles.collectAsStateWithLifecycle()
    val isTitleHidden = note.isLocked && hideLockedTitles
    val title = if (isTitleHidden) stringResource(R.string.private_note) else note.title.trim()
    val hasTitle = title.isNotEmpty()
    val query = remember(searchQuery) { foldForSearch(searchQuery).folded }
    val hits = remember(visibleLines, query) { if (query.isEmpty()) emptyList() else visibleLines.indices.filter { visibleLines[it].text.foldedContains(query) } }
    val from = hits.firstOrNull()?.takeIf { it > LINES_ALWAYS_SEEN } ?: 0
    val hitsBelow = hits.count { it >= from + if (height == null) PREVIEW_LINES else LINES_IN_GRID }
    val isEmptyNote = !hasTitle && visibleLines.isEmpty() && pictures.isEmpty()
    val hasTopRow = hasTitle || note.isPinned
    val besideHandle = if (hasTopRow || dragHandle == null) Modifier else Modifier.padding(end = 28.dp)

    val paper = PaperPalette.colorFromHex(note.colorHex)
    val cardColor = fadingColor(
        targetValue = paper,
        animationSpec = PaperMotion.fade(),
        label = "cardColor"
    )
    val borderColor = fadingColor(
        targetValue = if (isSelected) PaperPalette.AccentTint else PaperPalette.edgeOf(PaperPalette.colorFromHex(note.colorHex)),
        animationSpec = PaperMotion.fade(),
        label = "cardBorder"
    )
    val borderWidth = animateDpAsState(
        targetValue = if (isSelected) 2.5.dp else 1.dp,
        animationSpec = PaperMotion.fade(),
        label = "cardBorderWidth"
    )
    val turn = rememberCardTurn(isRow = height == null)

    val restingTiltDegrees = restingTilt(note.id)
    val tiltDegrees by animateFloatAsState(
        targetValue = if (isDragging || isSelected || (isPressed && !isReduced)) 0f else restingTiltDegrees,
        animationSpec = PaperMotion.move(),
        label = "cardTilt"
    )
    val pressed by animateFloatAsState(if (isPressed && !isDragging) 1f else 0f, PaperMotion.press(), label = "cardPress")
    val cardElevation = animateDpAsState(
        targetValue = when {
            isDragging -> 12.dp
            isPressed -> 1.dp
            else -> 3.dp
        },
        animationSpec = PaperMotion.move(),
        label = "cardElevation"
    )

    val highlightBg = PaperPalette.SearchHighlightBg
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    val lockedNote = stringResource(R.string.locked_note)
    val shared = sharedCard(NoteTransitionKeys.cardKey(note.id))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .then(shared.modifier)
            .graphicsLayer {
                rotationZ = tiltDegrees * shared.rest.value
                if (!isReduced) pressDown(pressed)
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(top = TAPE_ABOVE)
                .onSizeChanged(turn::keep)
                .graphicsLayer {
                    shadowElevation = cardElevation.value.toPx()
                    shape = turn.shapeIn(size, PaperTokens.CornerMedium.toPx())
                    clip = true
                }
                .drawBehind {
                    val now = turn.sizeIn(size)
                    val line = borderWidth.value.toPx().roundToInt().coerceAtLeast(1).toFloat()
                    drawRect(cardColor.value, size = now)
                    drawRoundRect(
                        color = borderColor.value,
                        topLeft = Offset(line / 2f, line / 2f),
                        size = Size(now.width - line, now.height - line),
                        cornerRadius = CornerRadius(PaperTokens.CornerMedium.toPx() - line / 2f),
                        style = Stroke(line)
                    )
                }
                .then(if (isReduced) Modifier.pressTint { pressed } else Modifier)
                .pointerInput(onLongClick != null) {
                    detectTapGestures(
                        onPress = {
                            val showing = scope.launch {
                                delay(PRESS_WAIT_MS)
                                isPressed = true
                            }
                            var isTap = false
                            try {
                                isTap = tryAwaitRelease() && !isPressed
                            } finally {
                                showing.cancel()
                                isPressed = isTap
                            }
                            if (isTap) scope.launch {
                                delay(PRESS_WAIT_MS)
                                isPressed = false
                            }
                        },
                        onTap = {
                            currentOnClick()
                        },
                        onLongPress = if (onLongClick != null) {
                            {
                                if (!currentIgnoreLongPress()) {
                                    feel(HapticFeedbackType.LongPress)
                                    currentOnLongClick?.invoke()
                                }
                            }
                        } else null
                    )
                }
                .semantics(mergeDescendants = true) {
                    if (isSelecting) selected = isSelected
                    customActions = listOfNotNull(
                        onMoveUp?.let { CustomAccessibilityAction(moveUp) { it(); true } },
                        onMoveDown?.let { CustomAccessibilityAction(moveDown) { it(); true } }
                    )
                    onClick { currentOnClick(); true }
                    if (onLongClick != null) onLongClick { currentOnLongClick?.invoke(); true }
                }
        ) {
            Column(modifier = Modifier.then(if (height != null) Modifier.height(height) else Modifier).graphicsLayer { alpha = turn.contentAlpha }.keepItsLayout().fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 13.dp)) {
            val cut = remember { CutOff() }
            Column(
                modifier = Modifier.then(if (height != null) Modifier.weight(1f) else Modifier).fillMaxWidth().fadeWhenCut(252.dp, paper, cut),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (hasTopRow) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = if (dragHandle != null) 28.dp else 0.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (hasTitle) {
                            Text(
                                text = highlightMatches(title, if (isTitleHidden) "" else query, highlightBg),
                                style = MaterialTheme.typography.titleMedium.written(),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        AnimatedVisibility(
                            visible = note.isPinned,
                            enter = scaleIn(PaperMotion.press()) + fadeIn(PaperMotion.fade()),
                            exit = scaleOut(PaperMotion.press()) + fadeOut(PaperMotion.fade())
                        ) {
                            MorphIcon(
                                icon = PaperIcons.MorphPinOn,
                                contentDescription = stringResource(R.string.pinned),
                                tint = PaperPalette.MutedOliveTaupe,
                                modifier = Modifier
                                    .padding(start = 4.dp, top = 2.dp)
                                    .size(PaperTokens.IconSmall)
                            )
                        }
                    }
                    if ((visibleLines.isNotEmpty() || note.isLocked) && hasTitle) {
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                }

                if (noteWithLines.hasDecryptError && !noteWithLines.isSealed) {
                    Text(
                        text = stringResource(R.string.widget_note_unreadable),
                        modifier = besideHandle,
                        style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.DeleteIconTint)
                    )
                } else if (note.isLocked) {
                    Row(
                        modifier = besideHandle
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
                            .background(PaperPalette.NoteWell)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MorphIcon(
                            icon = PaperIcons.MorphLockClosed,
                            contentDescription = null,
                            tint = PaperPalette.MutedOliveTaupe,
                            modifier = Modifier.size(PaperTokens.IconSmall)
                        )
                        Text(
                            text = stringResource(R.string.widget_locked),
                            modifier = if (isSelecting) Modifier.semantics { contentDescription = lockedNote } else Modifier,
                            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
                        )
                    }
                } else if (isEmptyNote) {
                    Text(
                        text = stringResource(R.string.empty_note),
                        modifier = besideHandle,
                        style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.EmptyNoteInk)
                    )
                } else {
                    val previewLines = visibleLines.drop(from).take(PREVIEW_LINES)
                    val lineStyle = MaterialTheme.typography.bodyMedium.written()
                    val boxTop = with(LocalDensity.current) { (lineStyle.lineHeight.toDp() - 15.dp) / 2 }.coerceAtLeast(0.dp)
                    val numbers = remember(visibleLines) { numberLines(visibleLines) }
                    previewLines.forEachIndexed { index, line ->
                        val room = if (index == 0) besideHandle else Modifier
                        val effectiveType = if (line.isChecklist && line.lineType == NoteLineEntity.TYPE_TEXT) {
                            NoteLineEntity.TYPE_CHECKBOX
                        } else {
                            line.lineType
                        }
                        key(line.id) {
                            Box(modifier = Modifier.fillMaxWidth().then(room)) {
                            LineDirection(line.text) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                            when (effectiveType) {
                                NoteLineEntity.TYPE_CHECKBOX -> {
                                    val strike = rememberStrike(line.isChecked)
                                    val spoken = stringResource(if (line.isChecked) R.string.line_checked else R.string.line_not_checked, line.text)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        PaperCheckbox(
                                            checked = line.isChecked,
                                            onCheckedChange = null,
                                            boxSize = 15.dp,
                                            modifier = Modifier.padding(top = boxTop)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = highlightMatches(line.text, query, highlightBg),
                                            style = lineStyle.copy(color = strike.color),
                                            onTextLayout = strike.onLayout,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = strike.line.semantics { contentDescription = spoken }
                                        )
                                    }
                                }
                                NoteLineEntity.TYPE_BULLET -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.titleSmall.written(),
                                            modifier = Modifier.alignByBaseline()
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = highlightMatches(line.text, query, highlightBg),
                                            style = lineStyle,
                                            modifier = Modifier.alignByBaseline(),
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                NoteLineEntity.TYPE_NUMBER -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "${numbers[from + index]}.",
                                            style = lineStyle.copy(color = PaperPalette.MutedOliveTaupe),
                                            modifier = Modifier.alignByBaseline()
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = highlightMatches(line.text, query, highlightBg),
                                            style = lineStyle,
                                            modifier = Modifier.alignByBaseline(),
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                else -> {
                                    Text(
                                        text = highlightMatches(line.text, query, highlightBg),
                                        style = lineStyle,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            }
                            }
                            }
                        }
                    }

                    val notShown = visibleLines.size - from - PREVIEW_LINES
                    if (notShown > 0 && hitsBelow == 0 && !cut.isCut) {
                        Text(
                            text = stringResource(R.string.widget_more_lines, notShown),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                    }
                }
            }
            if (hitsBelow > 0) {
                Text(
                    text = pluralStringResource(R.plurals.more_matches, hitsBelow, hitsBelow),
                    style = MaterialTheme.typography.labelSmall.copy(color = PaperPalette.MutedOliveTaupe),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            val showsPictures by FontStyleStore.boardPictures.collectAsStateWithLifecycle()
            if (showsPictures) {
                pictures.firstNotNullOfOrNull { line -> line.picture?.let(Picture::read) }?.let { CardPicture(it) }
            }
            CardBadges(
                pictures = pictures.size,
                note = note,
                done = checkedCount,
                boxes = checklistLines.size,
                hidesTimes = isTitleHidden,
                modifier = Modifier.padding(top = 6.dp)
            )
            }
        }

        if (dragHandle != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp)
                    .size(width = 48.dp, height = 44.dp)
                    .graphicsLayer { alpha = turn.contentAlpha }
                    .clip(RoundedCornerShape(topEnd = PaperTokens.CornerMedium, bottomStart = PaperTokens.CornerMedium))
                    .then(dragHandle),
                contentAlignment = Alignment.TopEnd
            ) {
                MorphIcon(
                    icon = PaperIcons.MorphDrag,
                    contentDescription = stringResource(R.string.drag_to_reorder),
                    tint = if (isDragging) PaperPalette.PrimaryInk else PaperPalette.MutedOliveTaupe.copy(alpha = 0.72f),
                    modifier = Modifier
                        .semantics { hideFromAccessibility() }
                        .padding(top = 12.dp, end = 10.dp)
                        .size(16.dp)
                )
            }
        }

        if (dragHandle == null && onHandleHold != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp)
                    .size(width = 48.dp, height = 44.dp)
                    .pointerInput(onHandleHold) {
                        detectTapGestures(onTap = { currentOnClick() }, onLongPress = { onHandleHold() })
                    }
            )
        }

        TapeStrip(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    rotationZ = -tiltDegrees * 0.6f
                    translationX = turn.middleShift
                },
            word = if (note.isPinned) stringResource(R.string.tape_word) else null
        )

        val badge by animateFloatAsState(if (isSelected) 1f else 0f, PaperMotion.press(), label = "badge")
        if (badge > 0.01f) {
            Box(
                modifier = Modifier
                    .offset(x = (-6).dp, y = 1.dp)
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = badge
                        scaleY = badge
                    }
                    .background(PaperPalette.AccentTint, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                MorphIcon(
                    icon = if (isSelected) PaperIcons.MorphTickCheck else PaperIcons.MorphTickDash,
                    contentDescription = null,
                    tint = PaperPalette.CheckboxTick,
                    modifier = Modifier.size(PaperTokens.IconSmall)
                )
            }
        }
    }
}

@Composable
private fun highlightMatches(text: String, query: String, highlightBg: Color): AnnotatedString {
    val ink = PaperPalette.SearchHighlightInk
    return remember(text, query, highlightBg, ink) { markMatches(text, query, highlightBg, ink) }
}

private fun markMatches(
    text: String,
    query: String,
    highlightBg: Color,
    ink: Color
): AnnotatedString {
    if (query.isEmpty()) return AnnotatedString(text)
    val style = SpanStyle(background = highlightBg, color = ink, fontWeight = FontWeight.SemiBold)
    return buildAnnotatedString {
        append(text)
        foldForSearch(text).ranges(query).forEach { addStyle(style, it.first, it.last + 1) }
    }
}

private const val PREVIEW_LINES = 8
private const val PRESS_WAIT_MS = 100L
private const val LINES_IN_GRID = 4
private const val LINES_ALWAYS_SEEN = 3

internal fun formatShortReminder(context: Context, at: Long): String = if (DateUtils.isToday(at)) {
    timeText(context, at)
} else {
    val isThisYear = localTime(at, ZoneId.systemDefault()).year == LocalDate.now().year
    val year = if (isThisYear) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR
    dateText(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL or year)
}

@Composable
private fun CardPicture(picture: Picture) {
    val store = (LocalContext.current.applicationContext as PaperTabsApp).repository.pictures
    val loaded = rememberPicture(store, picture, CARD_PICTURE_SIDE)
    val bitmap = loaded.bitmap ?: return
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = stringResource(if (picture.isSketch) R.string.drawing_board else R.string.picture),
        contentScale = ContentScale.Crop,
        modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(96.dp).clip(RoundedCornerShape(PaperTokens.CornerSmall))
    )
}
