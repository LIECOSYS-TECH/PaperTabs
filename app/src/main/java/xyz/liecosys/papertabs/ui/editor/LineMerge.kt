// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines

internal data class SavedLine(
    val id: Long,
    val text: String,
    val lineType: String,
    val isChecked: Boolean,
    val uuid: String? = null,
    val picture: String? = null,
    val isIndented: Boolean = false
)

internal data class SavedNote(
    val title: String,
    val colorHex: String,
    val lines: List<SavedLine>
) {
    val byId: Map<Long, SavedLine> = lines.associateBy { it.id }
}

internal fun NoteLineEntity.effectiveType(): String =
    if (isChecklist && lineType == NoteLineEntity.TYPE_TEXT) NoteLineEntity.TYPE_CHECKBOX else lineType

internal fun NoteWithLines.toSavedNote() = SavedNote(
    title = note.title,
    colorHex = note.colorHex,
    lines = sortedLines().map { SavedLine(it.id, it.text, it.effectiveType(), it.isChecked, it.uuid, it.picture, it.isIndented) }
)

internal fun <T> merged(mine: T, before: T, now: T): T = if (mine == before) now else mine

internal fun mergeLines(
    mine: List<EditableLine>,
    before: SavedNote,
    now: SavedNote,
    keyFor: (Long) -> Long
): List<EditableLine> {
    if (before.lines == now.lines) return mine
    val kept = mine.mapNotNullTo(ArrayList(mine.size + 4)) { line ->
        val old = before.byId[line.dbId] ?: return@mapNotNullTo line
        val new = now.byId[line.dbId]
        when {
            new != null -> line.copy(
                text = merged(line.text, old.text, new.text),
                lineType = merged(line.lineType, old.lineType, new.lineType),
                isChecked = merged(line.isChecked, old.isChecked, new.isChecked),
                uuid = new.uuid ?: line.uuid,
                picture = merged(line.picture, old.picture, new.picture),
                isIndented = merged(line.isIndented, old.isIndented, new.isIndented)
            )
            line.text == old.text && line.lineType == old.lineType && line.isChecked == old.isChecked && line.picture == old.picture &&
                line.isIndented == old.isIndented -> null
            else -> line.copy(dbId = 0L)
        }
    }
    now.lines.forEachIndexed { index, line ->
        if (line.id in before.byId || kept.any { it.dbId == line.id }) return@forEachIndexed
        val previous = now.lines.getOrNull(index - 1)?.id
        val at = kept.indexOfFirst { it.dbId == previous }.takeIf { it >= 0 }?.plus(1) ?: if (index == 0) 0 else kept.size
        kept.add(at, EditableLine(keyFor(line.id), line.id, line.text, line.lineType, line.isChecked, line.uuid, line.picture, line.isIndented))
    }
    val ids = now.lines.mapTo(HashSet()) { it.id }
    val shared = before.lines.filter { it.id in ids }.map { it.id }
    val order = now.lines.withIndex().associate { it.value.id to it.index }
    val isUntouched = kept.map { it.dbId }.filter { it in before.byId } == shared
    if (isUntouched && shared != shared.sortedBy { order[it] }) {
        val slots = kept.indices.filter { kept[it].dbId in order }
        slots.map { kept[it] }.sortedBy { order[it.dbId] }.forEachIndexed { at, line -> kept[slots[at]] = line }
    }
    return kept.ifEmpty { listOf(EditableLine(clientKey = keyFor(0L))) }
}
