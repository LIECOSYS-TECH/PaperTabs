// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.reminder.localTime
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.PageSource
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.TapeStrip
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.dateText
import xyz.liecosys.papertabs.ui.components.keepItsLayout
import xyz.liecosys.papertabs.ui.components.opensWithKeys
import xyz.liecosys.papertabs.ui.components.pressDown
import xyz.liecosys.papertabs.ui.components.pressTint
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.components.sharedCard
import xyz.liecosys.papertabs.ui.components.timeText
import xyz.liecosys.papertabs.ui.pictures.rememberPicture
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor
import xyz.liecosys.papertabs.ui.voice.CardVoice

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

private const val PRESS_WAIT_MS = 100L

internal val LocalOpenNote = compositionLocalOf<Long?> { null }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PaperNoteCard(
    noteWithLines: NoteWithLines,
    isDragging: Boolean,
    isSelected: Boolean = false,
    carried: Int = 1,
    searchQuery: String = "",
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    ignoreLongPress: () -> Boolean = { false },
    dragHandle: Modifier? = null,
    isSelecting: Boolean = false,
    height: Dp? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onTick: ((NoteLineEntity) -> Unit)? = null,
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

    val content = remember(noteWithLines, searchQuery, height == null) { CardContent(noteWithLines, searchQuery, isGrid = height != null) }
    val hideLockedTitles by AppSettings.hideLockedTitles.collectAsStateWithLifecycle()
    val isTitleHidden = note.isLocked && hideLockedTitles
    val title = if (isTitleHidden) stringResource(R.string.private_note) else note.title.trim()

    val paper = PaperPalette.colorFromHex(note.colorHex)
    val cardColor = fadingColor(
        targetValue = paper,
        animationSpec = PaperMotion.fade(),
        label = "cardColor"
    )
    val isOpenBeside = LocalOpenNote.current == note.id
    val borderColor = fadingColor(
        targetValue = if (isSelected || isOpenBeside) PaperPalette.AccentTint else PaperPalette.edgeOf(PaperPalette.colorFromHex(note.colorHex)),
        animationSpec = PaperMotion.fade(),
        label = "cardBorder"
    )
    val borderWidth = animateDpAsState(
        targetValue = if (isSelected || isOpenBeside) 2.5.dp else 1.dp,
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
    val cardElevation = elevationOf(isDragging, isPressed)

    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    val tickable = if (onTick == null || note.isLocked || content.isUnreadable) emptyList() else content.shownBoxes
    val tickLabels = tickable.map { stringResource(if (it.isChecked) R.string.untick_named else R.string.tick_named, it.text) }
    val shared = sharedCard(NoteTransitionKeys.cardKey(note.id))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .then(shared.modifier)
            .then(if (isOpenBeside) Modifier.semantics { selected = true } else Modifier)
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
                .cardPaper(turn, cardColor, borderColor, borderWidth)
                .then(if (isReduced) Modifier.pressTint { pressed } else Modifier)
                .opensWithKeys { currentOnClick() }
                .pointerInput(onLongClick != null) {
                    showPresses(
                        scope = scope,
                        isPressed = { isPressed },
                        onPressed = { isPressed = it },
                        onTap = { currentOnClick() },
                        onHold = if (onLongClick == null) null else {
                            {
                                if (!currentIgnoreLongPress()) {
                                    feel(HapticFeedbackType.LongPress)
                                    currentOnLongClick?.invoke()
                                }
                            }
                        }
                    )
                }
                .semantics(mergeDescendants = true) {
                    if (isSelecting) selected = isSelected
                    customActions = listOfNotNull(
                        onMoveUp?.let { CustomAccessibilityAction(moveUp) { it(); true } },
                        onMoveDown?.let { CustomAccessibilityAction(moveDown) { it(); true } }
                    ) + tickable.mapIndexed { at, line ->
                        CustomAccessibilityAction(tickLabels[at]) { onTick?.invoke(line); true }
                    }
                    onClick { currentOnClick(); true }
                    if (onLongClick != null) onLongClick { currentOnLongClick?.invoke(); true }
                }
        ) {
            CardBody(content, title, isTitleHidden, dragHandle != null, isSelecting, height, paper, turn, onTick)
        }
        if (dragHandle != null) DragHandle(isDragging, Modifier.graphicsLayer { alpha = turn.contentAlpha }, dragHandle)
        TapeStrip(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    rotationZ = -tiltDegrees * 0.6f
                    translationX = turn.middleShift
                },
            word = if (note.isPinned) stringResource(R.string.tape_word) else null
        )
        SelectedBadge(isSelected, isDragging, carried)
    }
}

private suspend fun PointerInputScope.showPresses(
    scope: CoroutineScope,
    isPressed: () -> Boolean,
    onPressed: (Boolean) -> Unit,
    onTap: () -> Unit,
    onHold: (() -> Unit)?
) = detectTapGestures(
    onPress = {
        val showing = scope.launch {
            delay(PRESS_WAIT_MS)
            onPressed(true)
        }
        var isTap = false
        try {
            isTap = tryAwaitRelease() && !isPressed()
        } finally {
            showing.cancel()
            onPressed(isTap)
        }
        if (isTap) scope.launch {
            delay(PRESS_WAIT_MS)
            onPressed(false)
        }
    },
    onTap = { onTap() },
    onLongPress = onHold?.let { hold -> { hold() } }
)

@Composable
private fun CardFoot(content: CardContent, hidesTimes: Boolean) {
    val hitsBelow = content.hitsBelow
    if (hitsBelow > 0) {
        Text(
            text = pluralStringResource(R.plurals.more_matches, hitsBelow, hitsBelow),
            style = MaterialTheme.typography.labelSmall.copy(color = PaperPalette.MutedOliveTaupe),
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    val showsPictures by AppSettings.boardPictures.collectAsStateWithLifecycle()
    if (showsPictures) content.firstPicture?.let { CardPicture(it) }
    content.voices.firstOrNull()?.let { CardVoice(it, content.note.id) }
    CardBadges(
        pictures = content.pictures.size,
        note = content.note,
        done = content.boxes.count { it.isChecked },
        boxes = content.boxes.size,
        hidesTimes = hidesTimes,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun BoxScope.DragHandle(isDragging: Boolean, fade: Modifier, handle: Modifier) {
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 7.dp)
            .size(width = 48.dp, height = 44.dp)
            .then(fade)
            .clip(RoundedCornerShape(topEnd = PaperTokens.CornerMedium, bottomStart = PaperTokens.CornerMedium))
            .then(handle),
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

@Composable
private fun SelectedBadge(isSelected: Boolean, isDragging: Boolean, carried: Int) {
    val sticksOut by animateDpAsState(if (isDragging || carried > 1) 0.dp else 6.dp, PaperMotion.press(), label = "badgePlace")
    val badge by animateFloatAsState(if (isSelected) 1f else 0f, PaperMotion.press(), label = "badge")
    if (badge > 0.01f) {
        Box(
            modifier = Modifier
                .offset(x = -sticksOut, y = 1.dp)
                .height(22.dp)
                .widthIn(min = 22.dp)
                .graphicsLayer {
                    scaleX = badge
                    scaleY = badge
                }
                .background(PaperPalette.AccentTint, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (isDragging && carried > 1) Text(
                text = "$carried",
                style = MaterialTheme.typography.labelMedium.copy(color = PaperPalette.CheckboxTick),
                modifier = Modifier.padding(horizontal = 6.dp)
            ) else MorphIcon(
                icon = if (isSelected) PaperIcons.MorphTickCheck else PaperIcons.MorphTickDash,
                contentDescription = null,
                tint = PaperPalette.CheckboxTick,
                modifier = Modifier.size(PaperTokens.IconSmall)
            )
        }
    }
}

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

private fun Modifier.cardPaper(turn: CardTurn, fill: State<Color>, edge: State<Color>, line: State<Dp>) =
    drawBehind {
        val now = turn.sizeIn(size)
        val stroke = line.value.toPx().roundToInt().coerceAtLeast(1).toFloat()
        drawRect(fill.value, size = now)
        drawRoundRect(
            color = edge.value,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(now.width - stroke, now.height - stroke),
            cornerRadius = CornerRadius(PaperTokens.CornerMedium.toPx() - stroke / 2f),
            style = Stroke(stroke)
        )
    }

@Composable
private fun elevationOf(isDragging: Boolean, isPressed: Boolean): State<Dp> {
    return animateDpAsState(
        targetValue = when {
            isDragging -> 12.dp
            isPressed -> 1.dp
            else -> 3.dp
        },
        animationSpec = PaperMotion.move(),
        label = "cardElevation"
    )
}

@Composable
private fun CardBody(
    content: CardContent,
    title: String,
    isTitleHidden: Boolean,
    hasHandle: Boolean,
    isSelecting: Boolean,
    height: Dp?,
    paper: Color,
    turn: CardTurn,
    onTick: ((NoteLineEntity) -> Unit)?
) {
    Column(
        modifier = Modifier
            .then(if (height != null) Modifier.height(height) else Modifier)
            .graphicsLayer { alpha = turn.contentAlpha }
            .keepItsLayout()
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 13.dp)
    ) {
        val cut = remember { CutOff() }
        Column(
            modifier = Modifier.then(
                if (height != null) Modifier.weight(1f) else Modifier
            ).fillMaxWidth().fadeWhenCut(252.dp, paper, cut),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) { CardText(content, title, isTitleHidden, hasHandle, isSelecting, cut, onTick) }
        CardFoot(content, isTitleHidden)
    }
}
