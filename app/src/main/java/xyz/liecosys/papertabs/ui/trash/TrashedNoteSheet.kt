// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.trash

import android.content.ClipboardManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.numberLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.ui.components.CopiedTextCleaner
import xyz.liecosys.papertabs.ui.components.LineDirection
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperSheet
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.putText
import xyz.liecosys.papertabs.ui.components.rememberStrike
import xyz.liecosys.papertabs.ui.editor.LinkCard
import xyz.liecosys.papertabs.ui.editor.SmartSpan
import xyz.liecosys.papertabs.ui.editor.marked
import xyz.liecosys.papertabs.ui.editor.rememberSpans
import xyz.liecosys.papertabs.ui.editor.tapOnSpan
import xyz.liecosys.papertabs.ui.pictures.rememberPicture
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

private const val TRASHED_PICTURE_SIDE = 720

@Composable
internal fun TrashedNoteSheet(
    item: NoteWithLines,
    leaves: String,
    folder: String?,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    if (item.note.isLocked) {
        DisposableEffect(Unit) {
            AppLockSession.lockedNoteOpened()
            onDispose { AppLockSession.lockedNoteClosed() }
        }
    }
    val lines = remember(item) { item.sortedLines() }
    var tapped by remember { mutableStateOf<SmartSpan?>(null) }
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    tapped?.let { span ->
        LinkCard(
            span = span,
            noteTitle = item.note.title,
            onCopy = { text ->
                val target = if (item.note.isLocked) {
                    SensitiveClipboard(clipboard, context.getSystemService(ClipboardManager::class.java)) {
                        CopiedTextCleaner.schedule(context.applicationContext)
                    }
                } else {
                    clipboard
                }
                scope.launch { target.putText(context, text) }
            },
            onDismiss = { tapped = null }
        )
    }
    val numbers = remember(lines) { numberLines(lines) }
    PaperSheet(onDismissRequest = onDismiss, containerColor = PaperPalette.colorFromHex(item.note.colorHex)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = PaperTokens.Space2)) {
            Text(
                text = item.note.title.trim().ifEmpty { stringResource(R.string.untitled_note) },
                style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.PrimaryInk).written(),
                maxLines = 3,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = listOfNotNull(folder?.let { stringResource(R.string.was_in_folder, it) }, leaves).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe),
                modifier = Modifier.padding(top = PaperTokens.Space1)
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = PaperTokens.Space2),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (lines.none { it.text.isNotBlank() || it.picture != null }) {
                item {
                    Text(
                        stringResource(R.string.empty_note),
                        style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.EmptyNoteInk)
                    )
                }
            } else {
                itemsIndexed(lines, key = { _, line -> line.id }) { index, line -> TrashedLine(line, numbers[index]) { tapped = it } }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = PaperTokens.Space3),
            horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space2, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(PaperTokens.Space2)
        ) {
            PaperButton(destructive = true, onClick = onDelete) {
                Text(stringResource(R.string.delete_forever))
            }
            PaperButton(primary = true, onClick = onRestore) { Text(stringResource(R.string.restore)) }
        }
    }
}

@Composable
private fun TrashedLine(line: NoteLineEntity, number: Int, onTap: (SmartSpan) -> Unit) {
    if (line.lineType == NoteLineEntity.TYPE_PICTURE) {
        line.picture?.let(Picture::read)?.let { picture ->
            val voice = picture.voice
            if (voice == null) TrashedPicture(picture) else Text(
                "\u266A " + stringResource(R.string.voice_note) + " " + lengthText(voice.durationMs)
            )
        }
        return
    }
    val spans = rememberSpans(line.text)
    val tint = PaperPalette.AccentTint
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val isTask = line.isChecklist || line.lineType == NoteLineEntity.TYPE_CHECKBOX
    val strike = rememberStrike(isTask && line.isChecked)
    LineDirection(line.text) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (line.isIndented) 20.dp else 0.dp)
                .semantics(mergeDescendants = true) { if (line.lineType == NoteLineEntity.TYPE_HEADING) heading() },
            horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space2),
            verticalAlignment = if (isTask) Alignment.CenterVertically else Alignment.Top
        ) {
            when {
                isTask -> PaperCheckbox(checked = line.isChecked, onCheckedChange = null)
                line.lineType == NoteLineEntity.TYPE_BULLET -> Text("•", style = MaterialTheme.typography.bodyMedium.written())
                line.lineType == NoteLineEntity.TYPE_NUMBER -> Text(
                    text = "$number.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe).written()
                )
            }
            Text(
                text = remember(line.text, spans, tint) { AnnotatedString(line.text).marked(spans, emptyList(), null, tint) },
                style = if (line.lineType == NoteLineEntity.TYPE_HEADING) MaterialTheme.typography.titleMedium.written() else {
                    MaterialTheme.typography.bodyMedium.copy(color = strike.color).written()
                },
                onTextLayout = {
                    layout = it
                    strike.onLayout(it)
                },
                modifier = Modifier.weight(1f).tapOnSpan(spans, { layout }, onTap = onTap).then(strike.line)
            )
        }
    }
}

@Composable
private fun TrashedPicture(picture: Picture) {
    val store = (LocalContext.current.applicationContext as PaperTabsApp).repository.pictures
    val bitmap = rememberPicture(store, picture, TRASHED_PICTURE_SIDE).bitmap ?: return
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = stringResource(if (picture.isSketch) R.string.drawing_board else R.string.picture),
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(PaperTokens.CornerSmall))
    )
}
