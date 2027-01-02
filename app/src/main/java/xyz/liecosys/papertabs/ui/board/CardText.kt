// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.foldForSearch
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.numberLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.searchWords
import xyz.liecosys.papertabs.ui.components.LineDirection
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.rememberStrike
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

internal class CardContent(noteWithLines: NoteWithLines, searchQuery: String, isGrid: Boolean) {
    val note = noteWithLines.note
    val isUnreadable = noteWithLines.hasDecryptError && !noteWithLines.isSealed
    val words = searchWords(searchQuery)
    private val sorted = noteWithLines.sortedLines()
    val lines = sorted.filter { it.lineType != NoteLineEntity.TYPE_PICTURE && it.text.isNotBlank() }
    val pictures = if (note.isLocked) emptyList() else sorted.filter {
        it.lineType == NoteLineEntity.TYPE_PICTURE && it.picture?.let(Picture::read)?.isVoice != true
    }
    val voices = if (note.isLocked) emptyList() else sorted.mapNotNull { it.picture?.let(Picture::read)?.takeIf(Picture::isVoice) }
    val boxes = lines.filter { it.lineType == NoteLineEntity.TYPE_CHECKBOX || it.isChecklist }
    val firstPicture = pictures.firstNotNullOfOrNull { line -> line.picture?.let(Picture::read) }
    val numbers = numberLines(lines)
    private val hits = if (words.isEmpty()) emptyList() else lines.indices.filter { at ->
        val text = foldForSearch(lines[at].text).folded
        words.any { it in text }
    }
    val from = hits.firstOrNull()?.takeIf { it > LINES_ALWAYS_SEEN } ?: 0
    val hitsBelow = hits.count { it >= from + if (isGrid) LINES_IN_GRID else PREVIEW_LINES }
    val notShown = lines.size - from - PREVIEW_LINES
    val shownBoxes = lines.drop(from).take(PREVIEW_LINES).filter { it.lineType == NoteLineEntity.TYPE_CHECKBOX || it.isChecklist }
}

@Composable
internal fun CardText(
    content: CardContent,
    title: String,
    isTitleHidden: Boolean,
    hasHandle: Boolean,
    isSelecting: Boolean,
    cut: CutOff,
    onTick: ((NoteLineEntity) -> Unit)?
) {
    val note = content.note
    val hasTitle = title.isNotEmpty()
    val hasTopRow = hasTitle || note.isPinned
    val besideHandle = if (hasTopRow || !hasHandle) Modifier else Modifier.padding(end = 28.dp)
    if (hasTopRow) {
        TitleRow(title, if (isTitleHidden) emptyList() else content.words, note.isPinned, hasHandle)
        if ((content.lines.isNotEmpty() || note.isLocked) && hasTitle) Spacer(modifier = Modifier.height(2.dp))
    }
    when {
        content.isUnreadable ->
                Text(
                    text = stringResource(R.string.widget_note_unreadable),
                    modifier = besideHandle,
                    style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.DeleteIconTint)
                )
        note.isLocked -> LockedRow(besideHandle, isSelecting)
        !hasTitle && content.lines.isEmpty() && content.pictures.isEmpty() && content.voices.isEmpty() ->
                Text(
                    text = stringResource(R.string.empty_note),
                    modifier = besideHandle,
                    style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.EmptyNoteInk)
                )
        else -> {
            val lineStyle = MaterialTheme.typography.bodyMedium.written()
            val boxTop = with(LocalDensity.current) { (lineStyle.lineHeight.toDp() - 15.dp) / 2 }.coerceAtLeast(0.dp)
        content.lines.drop(content.from).take(PREVIEW_LINES).forEachIndexed { index, line ->
            key(line.id) {
                Box(modifier = Modifier.fillMaxWidth().then(if (index == 0) besideHandle else Modifier)) {
                    LineDirection(line.text) {
                        Box(modifier = Modifier.fillMaxWidth().padding(start = if (line.isIndented) INDENT else 0.dp)) {
                            PreviewLine(line, "${content.numbers[content.from + index]}.", content.words, lineStyle, boxTop)
                            if (onTick != null && line in content.shownBoxes) TickStrip { onTick(line) }
                        }
                    }
                }
            }
        }
        if (content.notShown > 0 && content.hitsBelow == 0 && !cut.isCut) {
            Text(
                text = stringResource(R.string.widget_more_lines, content.notShown),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = PaperPalette.MutedOliveTaupe
                )
            )
        }
        }
    }
}

@Composable
private fun TitleRow(title: String, words: List<String>, isPinned: Boolean, hasHandle: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = if (hasHandle) 28.dp else 0.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (title.isNotEmpty()) {
            Text(
                text = highlightMatches(title, words),
                style = MaterialTheme.typography.titleMedium.written(),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        AnimatedVisibility(
            visible = isPinned,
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
}

@Composable
private fun LockedRow(modifier: Modifier, isSelecting: Boolean) {
    val lockedNote = stringResource(R.string.locked_note)
    Row(
        modifier = modifier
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
}

@Composable
private fun BoxScope.TickStrip(onTick: () -> Unit) {
    val tick by rememberUpdatedState(onTick)
    Box(
        Modifier
            .matchParentSize()
            .wrapContentWidth(Alignment.Start)
            .layout { measurable, constraints ->
                val before = STRIP_BEFORE.roundToPx()
                val strip = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                layout((strip.width - before).coerceAtLeast(0), strip.height) { strip.placeRelative(-before, 0) }
            }
            .width(STRIP_WIDTH)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!size.toSize().toRect().contains(down.position)) return@awaitEachGesture
                    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                        ?: return@awaitEachGesture
                    up.consume()
                    tick()
                }
            }
    )
}

@Composable
private fun PreviewLine(line: NoteLineEntity, number: String, words: List<String>, style: TextStyle, boxTop: Dp) {
    val text = highlightMatches(line.text, words)
    val isBox = line.lineType == NoteLineEntity.TYPE_CHECKBOX || (line.isChecklist && line.lineType == NoteLineEntity.TYPE_TEXT)
    when {
        isBox -> {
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
                    text = text,
                    style = style.copy(color = strike.color),
                    onTextLayout = strike.onLayout,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = strike.line.semantics { contentDescription = spoken }
                )
            }
        }
        line.lineType == NoteLineEntity.TYPE_BULLET -> MarkedLine(
            "\u2022",
            MaterialTheme.typography.titleSmall.written(),
            gap = 6.dp,
            text,
            style
        )
        line.lineType == NoteLineEntity.TYPE_NUMBER -> MarkedLine(
            number,
            style.copy(color = PaperPalette.MutedOliveTaupe),
            gap = 5.dp,
            text,
            style
        )
        line.lineType == NoteLineEntity.TYPE_HEADING -> Text(
            text = text,
            style = style.copy(fontWeight = FontWeight.Bold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() }
        )
        else -> Text(text = text, style = style, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MarkedLine(mark: String, markStyle: TextStyle, gap: Dp, text: AnnotatedString, style: TextStyle) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(text = mark, style = markStyle, modifier = Modifier.alignByBaseline())
        Spacer(modifier = Modifier.width(gap))
        Text(text = text, style = style, modifier = Modifier.alignByBaseline(), maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun highlightMatches(text: String, words: List<String>): AnnotatedString {
    val highlightBg = PaperPalette.SearchHighlightBg
    val ink = PaperPalette.SearchHighlightInk
    return remember(text, words, highlightBg, ink) { markMatches(text, words, highlightBg, ink) }
}

private fun markMatches(
    text: String,
    words: List<String>,
    highlightBg: Color,
    ink: Color
): AnnotatedString {
    if (words.isEmpty()) return AnnotatedString(text)
    val style = SpanStyle(background = highlightBg, color = ink, fontWeight = FontWeight.SemiBold)
    return buildAnnotatedString {
        append(text)
        foldForSearch(text).ranges(words).forEach { addStyle(style, it.first, it.last + 1) }
    }
}

private val INDENT = 18.dp
private val STRIP_BEFORE = 14.dp
private val STRIP_WIDTH = 44.dp
private const val PREVIEW_LINES = 8
private const val LINES_IN_GRID = 4
private const val LINES_ALWAYS_SEEN = 3
