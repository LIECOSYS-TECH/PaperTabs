// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines

internal class FolderChoice(val folderId: Long?)

internal data class NotePatch(
    val pinned: Boolean? = null,
    val color: String? = null,
    val folder: FolderChoice? = null,
    val hidden: Boolean = false,
    val hiddenInTrash: Boolean = false,
    val ticks: Map<Long, Boolean> = emptyMap()
) {
    fun on(note: NoteEntity): NoteEntity = note.copy(
        isPinned = pinned ?: note.isPinned,
        colorHex = color ?: note.colorHex,
        folderId = if (folder != null) folder.folderId else note.folderId
    )

    fun on(lines: List<NoteLineEntity>): List<NoteLineEntity> =
        if (ticks.isEmpty()) lines else lines.map { line -> ticks[line.id]?.let { line.copy(isChecked = it) } ?: line }

    fun isIn(item: NoteWithLines): Boolean = !hidden && on(item.note) == item.note && on(item.lines) == item.lines
}

internal data class FolderPatch(val place: Int? = null, val hidden: Boolean = false)

internal class BoardChange(
    val notes: Map<Long, NotePatch> = emptyMap(),
    val folders: Map<Long, FolderPatch> = emptyMap()
) {
    val token = nextToken.incrementAndGet()

    fun isShownIn(stored: StoredBoard): Boolean {
        val live = stored.notes.associateBy { it.note.id }
        val trashed = stored.trashed.mapTo(HashSet()) { it.note.id }
        return notes.all { (id, patch) ->
            live[id]?.let { patch.isIn(it) } ?: true && !(patch.hiddenInTrash && id in trashed)
        } && stored.folders.all { folder ->
            val patch = folders[folder.id] ?: return@all true
            !patch.hidden && (patch.place == null || patch.place == folder.sortOrder)
        }
    }

    private companion object {
        val nextToken = AtomicLong()
    }
}

internal data class StoredBoard(
    val notes: List<NoteWithLines> = emptyList(),
    val trashed: List<NoteWithLines> = emptyList(),
    val folders: List<FolderEntity> = emptyList()
)

internal class BoardChanges {
    val pending = MutableStateFlow<List<BoardChange>>(emptyList())
    val stored = MutableStateFlow(StoredBoard())

    fun add(change: BoardChange) = pending.update { it + change }

    fun remove(change: BoardChange) = pending.update { list -> list.filter { it.token != change.token } }

    suspend fun awaitStored(isThere: (StoredBoard) -> Boolean) {
        withTimeoutOrNull(STORED_WITHIN_MS) { stored.first(isThere) }
    }

    fun shownNotes(base: List<NoteWithLines>, changes: List<BoardChange>): List<NoteWithLines> {
        if (changes.all { it.notes.isEmpty() }) return base
        return base.mapNotNull { item ->
            val patches = changes.mapNotNull { it.notes[item.note.id] }
            when {
                patches.isEmpty() -> item
                patches.any { it.hidden } -> null
                else -> item.copy(
                    note = patches.fold(item.note) { note, patch -> patch.on(note) },
                    lines = patches.fold(item.lines) { lines, patch -> patch.on(lines) }
                ).also {
                    it.hasDecryptError = item.hasDecryptError
                    it.isSealed = item.isSealed
                    it.isDamaged = item.isDamaged
                    it.isPreview = item.isPreview
                }
            }
        }
    }

    fun shownTrash(base: List<NoteWithLines>, changes: List<BoardChange>): List<NoteWithLines> =
        base.filterNot { item -> changes.any { it.notes[item.note.id]?.hiddenInTrash == true } }

    fun shownFolders(base: List<FolderEntity>, changes: List<BoardChange>): List<FolderEntity> {
        if (changes.all { it.folders.isEmpty() }) return base
        return base.mapNotNull { folder ->
            val patches = changes.mapNotNull { it.folders[folder.id] }
            if (patches.any { it.hidden }) null else folder.copy(
                sortOrder = patches.lastOrNull { it.place != null }?.place ?: folder.sortOrder
            )
        }.sortedWith(compareBy({ it.sortOrder }, { it.createdAt }))
    }

    private companion object {
        const val STORED_WITHIN_MS = 2_000L
    }
}
