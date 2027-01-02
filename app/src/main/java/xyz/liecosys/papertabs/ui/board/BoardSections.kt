// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines

private const val PINNED = "pinned"
private const val OTHERS = "others"

internal val NoteEntity.section: String
    get() = if (isPinned) PINNED else folderId?.let { "folder-$it" } ?: OTHERS

internal class BoardSection(val key: String, val folder: FolderEntity?, val notes: List<NoteWithLines>, val hasLabel: Boolean, val folderName: String? = folder?.name)

internal fun sectionsOf(notes: List<NoteWithLines>, folders: List<FolderEntity>, openFolderId: Long? = null): List<BoardSection> {
    val rows = folderRows(folders).map { it.folder }
    val known = rows.mapTo(HashSet()) { it.id }
    val groups = notes.groupBy { item -> item.note.section.takeIf { item.note.isPinned || item.note.folderId in known } ?: OTHERS }
    val places = listOf(PINNED to null) + rows.map { "folder-${it.id}" to it } + (OTHERS to null)
    val filled = places.filter { (key, _) -> key in groups }
    val home = openFolderId?.let { "folder-$it" } ?: OTHERS
    return filled.map { (key, folder) -> BoardSection(key, folder, groups.getValue(key), filled.size > 1 || key != home, folder?.nameAmong(rows)) }
}

internal fun FolderEntity.nameAmong(folders: List<FolderEntity>): String {
    val parent = folders.firstOrNull { it.id == parentId } ?: return name
    val isTwice = folders.any { it.id != id && it.name.trim().equals(name.trim(), ignoreCase = true) }
    return if (isTwice) "${parent.name} / $name" else name
}

internal fun List<BoardSection>.placeOf(index: Int): Int {
    var before = 0
    var labels = 0
    for (section in this) {
        if (section.hasLabel) labels++
        before += section.notes.size
        if (index < before) break
    }
    return index + labels
}

@Composable
internal fun BoardSection.label(): String = folderName ?: stringResource(if (key == PINNED) R.string.pinned else R.string.unfiled)
