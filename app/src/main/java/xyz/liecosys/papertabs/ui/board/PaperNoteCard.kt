// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.R
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.heightIn
import xyz.liecosys.papertabs.ui.components.paperBorder
import android.text.format.DateUtils
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.TapeStrip
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.components.sharedContainer
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys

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
    showDragHandle: Boolean = false,
    modifier: Modifier = Modifier
) {
    val note = noteWithLines.note
    val view = LocalView.current
    var isPressed by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentIgnoreLongPress by rememberUpdatedState(ignoreLongPress)

    val visibleLines = remember(noteWithLines) {
        noteWithLines.sortedLines().filter { it.text.isNotBlank() }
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
    val isEmptyNote = !hasTitle && visibleLines.isEmpty()

    val cardColor by animateColorAsState(
        targetValue = PaperPalette.colorFromHex(note.colorHex),
        animationSpec = tween(durationMillis = 200),
        label = "cardColor"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) PaperPalette.ChecklistActiveTint else PaperPalette.CardBorder,
        animationSpec = tween(durationMillis = 160),
        label = "cardBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 2.5.dp else 1.dp,
        animationSpec = tween(durationMillis = 160),
        label = "cardBorderWidth"
    )
    val cardShape = RoundedCornerShape(16.dp)

    val restingTiltDegrees = when ((note.id % 4L).toInt()) {
        0 -> -1.2f
        1 -> -0.8f
        2 -> -1.4f
        else -> -1.0f
    }
    val tiltDegrees by animateFloatAsState(
        targetValue = if (isDragging || isSelected || isPressed) 0f else restingTiltDegrees,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "cardTilt"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !isDragging) 0.965f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pressScale"
    )
    val cardElevation by animateDpAsState(
        targetValue = when {
            isDragging -> 12.dp
            isPressed -> 1.dp
            else -> 3.dp
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cardElevation"
    )

    val highlightBg = PaperPalette.SearchHighlightBg

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .graphicsLayer {
                rotationZ = tiltDegrees
                scaleX = pressScale
                scaleY = pressScale
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 7.dp)
                .sharedContainer(NoteTransitionKeys.cardKey(note.id), 20.dp)
                .shadow(
                    elevation = cardElevation,
                    shape = cardShape,
                    clip = false
                )
                .clip(cardShape)
                .background(cardColor)
                .paperBorder(
                    width = borderWidth,
                    color = borderColor,
                    shape = cardShape
                )
                .pointerInput(onLongClick != null) {
                    detectTapGestures(
                        onPress = {
                            isPressed = true
                            try {
                                tryAwaitRelease()
                            } finally {
                                isPressed = false
                            }
                        },
                        onTap = {
                            if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            currentOnClick()
                        },
                        onLongPress = if (onLongClick != null) {
                            {
                                if (!currentIgnoreLongPress()) {
                                    if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    currentOnLongClick?.invoke()
                                }
                            }
                        } else null
                    )
                }
                .semantics {
                    onClick { currentOnClick(); true }
                    if (onLongClick != null) onLongClick { currentOnLongClick?.invoke(); true }
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .clipToBounds()
                    .padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 12.dp)
            ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (hasTitle || note.isPinned || note.isLocked || showDragHandle) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = if (showDragHandle) 28.dp else 0.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (hasTitle) {
                            Text(
                                text = highlightMatches(title, if (isTitleHidden) "" else searchQuery, highlightBg),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                ),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        if (note.isLocked) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = PaperIcons.LockClosed,
                                contentDescription = "Locked",
                                tint = PaperPalette.MutedOliveTaupe,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(14.dp)
                            )
                        }
                        if (note.isPinned) {
                            Spacer(modifier = Modifier.width(4.dp))
                            MorphIcon(
                                icon = PaperIcons.MorphPinOn,
                                contentDescription = "Pinned",
                                tint = PaperPalette.MutedOliveTaupe,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(14.dp)
                            )
                        }
                    }
                    if ((visibleLines.isNotEmpty() || note.isLocked) && hasTitle) {
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                }

                if (noteWithLines.hasDecryptError && !noteWithLines.isSealed) {
                    Text(
                        text = "Could not decrypt note",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontStyle = FontStyle.Italic,
                            color = PaperPalette.DeleteIconTint
                        )
                    )
                } else if (note.isLocked) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(PaperPalette.LineBoxFill)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = PaperIcons.LockClosed,
                            contentDescription = null,
                            tint = PaperPalette.MutedOliveTaupe,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Locked · Tap to unlock",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                fontStyle = FontStyle.Italic,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                    }
                } else if (isEmptyNote) {
                    Text(
                        text = "Empty note",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            fontStyle = FontStyle.Italic,
                            color = PaperPalette.EmptyNoteInk
                        )
                    )
                } else {
                    val previewLines = visibleLines.take(8)
                    var numberCounter = 0
                    previewLines.forEach { line ->
                        val effectiveType = if (line.isChecklist && line.lineType == NoteLineEntity.TYPE_TEXT) {
                            NoteLineEntity.TYPE_CHECKBOX
                        } else {
                            line.lineType
                        }
                        if (effectiveType == NoteLineEntity.TYPE_NUMBER) {
                            numberCounter += 1
                        } else {
                            numberCounter = 0
                        }

                        when (effectiveType) {
                            NoteLineEntity.TYPE_CHECKBOX -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    PaperCheckbox(
                                        checked = line.isChecked,
                                        onCheckedChange = null,
                                        boxSize = 15.dp,
                                        modifier = Modifier.padding(top = 3.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = highlightMatches(line.text, searchQuery, highlightBg),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 15.sp,
                                            color = if (line.isChecked) {
                                                PaperPalette.CheckedTextInk
                                            } else {
                                                PaperPalette.PrimaryInk
                                            },
                                            textDecoration = if (line.isChecked) {
                                                TextDecoration.LineThrough
                                            } else {
                                                TextDecoration.None
                                            }
                                        ),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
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
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PaperPalette.PrimaryInk
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = highlightMatches(line.text, searchQuery, highlightBg),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 15.sp,
                                            color = PaperPalette.PrimaryInk
                                        ),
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
                                        text = "$numberCounter.",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = PaperPalette.MutedOliveTaupe
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = highlightMatches(line.text, searchQuery, highlightBg),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 15.sp,
                                            color = PaperPalette.PrimaryInk
                                        ),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = highlightMatches(line.text, searchQuery, highlightBg),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.sp,
                                        color = PaperPalette.PrimaryInk
                                    ),
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (visibleLines.size > 8) {
                        Text(
                            text = "+${visibleLines.size - 8} more",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                    }

                    val reminderAt = note.reminderAt
                    val destructAt = note.destructAt
                    if (checklistLines.isNotEmpty() || reminderAt != null || destructAt != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (checklistLines.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(PaperPalette.LineBoxFill)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "$checkedCount/${checklistLines.size} done",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (checkedCount == checklistLines.size) {
                                                PaperPalette.ChecklistActiveTint
                                            } else {
                                                PaperPalette.MutedOliveTaupe
                                            }
                                        )
                                    )
                                }
                            }
                            if (reminderAt != null) {
                                val isOverdue = reminderAt <= System.currentTimeMillis()
                                val shortReminder = remember(reminderAt) {
                                    formatShortReminder(reminderAt)
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isOverdue) PaperPalette.DeleteIconBg
                                            else PaperPalette.ChecklistActiveBg
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = PaperIcons.Bell,
                                        contentDescription = null,
                                        tint = if (isOverdue) PaperPalette.DeleteIconTint else PaperPalette.ChecklistActiveTint,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = if (isOverdue) "Overdue · $shortReminder" else shortReminder,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (isOverdue) PaperPalette.DeleteIconTint else PaperPalette.ChecklistActiveTint
                                        )
                                    )
                                }
                            }
                            if (destructAt != null) {
                                val shortDestruct = remember(destructAt) {
                                    formatShortReminder(destructAt)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(PaperPalette.DeleteIconBg)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "⏳ $shortDestruct",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = PaperPalette.DeleteIconTint
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        if (showDragHandle) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp)
                    .size(width = 48.dp, height = 44.dp)
                    .clip(RoundedCornerShape(topEnd = 16.dp, bottomStart = 14.dp)),
                contentAlignment = Alignment.TopEnd
            ) {
                Icon(
                    imageVector = PaperIcons.DragEquals,
                    contentDescription = "Drag to reorder",
                    tint = if (isDragging) PaperPalette.PrimaryInk else PaperPalette.MutedOliveTaupe.copy(alpha = 0.72f),
                    modifier = Modifier
                        .padding(top = 12.dp, end = 10.dp)
                        .size(16.dp)
                )
            }
        }

        TapeStrip(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    rotationZ = -tiltDegrees * 0.6f
                }
        )
    }
}

private fun highlightMatches(
    text: String,
    query: String,
    highlightBg: Color
): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        val lowerText = text.lowercase(Locale.getDefault())
        val lowerQuery = query.lowercase(Locale.getDefault())
        var startIndex = 0
        while (startIndex < lowerText.length) {
            val matchIndex = lowerText.indexOf(lowerQuery, startIndex)
            if (matchIndex < 0) break
            addStyle(
                style = SpanStyle(
                    background = highlightBg,
                    fontWeight = FontWeight.SemiBold
                ),
                start = matchIndex,
                end = matchIndex + lowerQuery.length
            )
            startIndex = matchIndex + lowerQuery.length
        }
    }
}

private fun formatShortReminder(timestampMs: Long): String {
    val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
    val dateFmt = SimpleDateFormat("MMM d", Locale.getDefault())
    return if (DateUtils.isToday(timestampMs)) {
        timeFmt.format(Date(timestampMs))
    } else {
        dateFmt.format(Date(timestampMs))
    }
}
