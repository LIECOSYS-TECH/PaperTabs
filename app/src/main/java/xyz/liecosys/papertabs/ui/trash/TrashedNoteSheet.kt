// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.trash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.numberLines
import xyz.liecosys.papertabs.ui.components.LineDirection
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperSheet
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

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
            if (lines.none { it.text.isNotBlank() }) {
                item {
                    Text(stringResource(R.string.empty_note), style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.EmptyNoteInk))
                }
            } else {
                itemsIndexed(lines, key = { _, line -> line.id }) { index, line -> TrashedLine(line, numbers[index]) }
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
private fun TrashedLine(line: NoteLineEntity, number: Int) {
    val isTask = line.isChecklist || line.lineType == NoteLineEntity.TYPE_CHECKBOX
    val isDone = isTask && line.isChecked
    LineDirection(line.text) {
        Row(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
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
                text = line.text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = if (isDone) PaperPalette.CheckedTextInk else PaperPalette.PrimaryInk,
                    textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None
                ).written(),
                modifier = Modifier.weight(1f)
            )
        }
    }
}
