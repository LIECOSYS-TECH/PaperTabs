// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.BoxCount
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.data.pictures.PictureLine
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.data.settings.AppSettings

const val WIDGET_MAX_LINES = 30
internal const val WIDGET_MAX_NOTES = 12

internal sealed interface WidgetView {
    data class Shown(val item: NoteWithLines, val hiddenLines: Int) : WidgetView
    data object AppLocked : WidgetView
    data object NoteLocked : WidgetView
    data object InTrash : WidgetView
    data object Gone : WidgetView
    data object Unreadable : WidgetView
    data object NoNotes : WidgetView
}

internal data class StoredBoard(
    val notes: List<NoteEntity>,
    val firstLines: List<NoteLineEntity>,
    val boxes: List<BoxCount>,
    val total: Int
)

internal data class BoardRow(val note: NoteEntity, val line: NoteLineEntity?, val boxes: BoxCount?, val rest: List<NoteLineEntity> = emptyList())
internal data class WidgetBoard(val rows: List<BoardRow> = emptyList(), val total: Int = 0, val folder: String? = null)

private typealias Decrypt = (text: String, aad: String) -> String

private fun decryptWith(context: Context): Decrypt = NoteCryptoVault.getInstance(context)::decrypt

internal fun pinnedView(stored: NoteWithLines?, decrypt: Decrypt): WidgetView = when {
    stored == null || stored.note.hasExpired() -> WidgetView.Gone
    stored.note.deletedAt != null -> WidgetView.InTrash
    stored.note.isLocked -> WidgetView.NoteLocked
    stored.isDamaged -> WidgetView.Unreadable
    else -> readNote(stored, decrypt)
}

private fun readNote(stored: NoteWithLines, decrypt: Decrypt): WidgetView = runCatching {
    val noteId = stored.note.id
    val (lines, hidden) = firstWrittenLines(stored.sortedLines(), WIDGET_MAX_LINES) { decrypt(it, "note:$noteId:line") }
    WidgetView.Shown(
        stored.copy(note = stored.note.copy(title = decrypt(stored.note.title, "note:$noteId:title")), lines = lines),
        hidden
    )
}.getOrDefault(WidgetView.Unreadable)

fun firstWrittenLines(
    stored: List<NoteLineEntity>,
    maxLines: Int,
    decrypt: (String) -> String
): Pair<List<NoteLineEntity>, Int> {
    val lines = ArrayList<NoteLineEntity>(maxLines)
    stored.forEachIndexed { index, line ->
        if (lines.size == maxLines) {
            return lines to stored.subList(index, stored.size).count { it.text.isNotEmpty() }
        }
        val text = decrypt(PictureLine.body(line.text))
        if (text.isNotBlank()) {
            lines += if (PictureLine.blobOf(line.text) == null) {
                line.copy(text = text)
            } else {
                line.copy(text = "", lineType = NoteLineEntity.TYPE_PICTURE, picture = text)
            }
        }
    }
    return lines to 0
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun widgetNoteFlow(
    context: Context,
    appWidgetId: Int,
    dao: NoteDao = PaperTabsDatabase.getInstance(context).noteDao(),
    decrypt: Decrypt = decryptWith(context)
): Flow<WidgetView> {
    val chosen = PaperNoteWidgetPrefs.observeSelectedNoteId(context, appWidgetId)
    return AppSettings.appLockEnabled.flatMapLatest {
        chosen.flatMapLatest { noteId ->
            when {
                WidgetLock.isLockedFor(context, appWidgetId) -> flowOf(WidgetView.AppLocked)
                noteId > 0L -> dao.observeNoteWithLines(noteId).distinctUntilChanged().map { pinnedView(it, decrypt) }
                WidgetLock.isLocked(context) -> flowOf(WidgetView.AppLocked)
                else -> dao.observeMostRecentNoteWithLines().distinctUntilChanged().map { stored ->
                    stored?.takeUnless { it.note.hasExpired() }?.let { readNote(it, decrypt) } ?: WidgetView.NoNotes
                }
            }.catch { emit(WidgetView.Unreadable) }
        }
    }.flowOn(Dispatchers.IO)
}

internal suspend fun loadStoredBoard(
    dao: NoteDao,
    limit: Int,
    byEdit: Boolean = AppSettings.boardSort.value != AppSettings.SORT_MANUAL,
    folders: Set<Long>? = null
): StoredBoard {
    val notes = dao.getFirstOpenNotes(limit, byEdit, folders = folders)
    val ids = notes.map { it.id }
    return StoredBoard(
        notes = notes.map { it.copy(updatedAt = 0L, placedAt = null) },
        firstLines = dao.getFirstLines(ids),
        boxes = dao.countBoxes(ids),
        total = dao.countOpenNotes(folders = folders)
    )
}

internal fun readBoard(stored: StoredBoard, decrypt: Decrypt): WidgetBoard {
    val lines = stored.firstLines.groupBy { it.noteId }
    val boxes = stored.boxes.associateBy { it.noteId }
    val rows = stored.notes.mapNotNull { note ->
        runCatching {
            BoardRow(
                note = note.copy(title = decrypt(note.title, "note:${note.id}:title")),
                line = lines[note.id]?.firstNotNullOfOrNull { line ->
                    if (PictureLine.blobOf(line.text) != null) return@firstNotNullOfOrNull null
                    decrypt(line.text, "note:${note.id}:line").takeIf { it.isNotBlank() }?.let { line.copy(text = it) }
                } ?: lines[note.id]?.firstOrNull { PictureLine.blobOf(it.text) != null }
                    ?.copy(text = "", lineType = NoteLineEntity.TYPE_PICTURE),
                boxes = boxes[note.id]
            )
        }.getOrNull()
    }
    return WidgetBoard(rows, stored.total)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun widgetBoardFlow(
    context: Context,
    database: PaperTabsDatabase = PaperTabsDatabase.getInstance(context),
    decrypt: Decrypt = decryptWith(context),
    folder: Flow<FolderEntity?> = flowOf(null)
): Flow<WidgetBoard> = combine(AppSettings.appLockEnabled, folder, ::Pair).flatMapLatest { (isLocked, shown) ->
    if (isLocked) {
        flowOf(WidgetBoard())
    } else {
        combine(database.invalidationTracker.createFlow("notes", "note_lines", "folders"), AppSettings.boardSort) { _, sort ->
            val inside = shown?.let { open -> database.noteDao().getAllFoldersOnce().filter { it.parentId == open.id }.map { it.id } + open.id }
            loadStoredBoard(database.noteDao(), WIDGET_MAX_NOTES, byEdit = sort != AppSettings.SORT_MANUAL, folders = inside?.toSet())
        }
            .distinctUntilChanged()
            .map { readBoard(it, decrypt).copy(folder = shown?.name) }
            .catch { emit(WidgetBoard()) }
    }
}.flowOn(Dispatchers.IO)

internal suspend fun loadWidgetChoices(context: Context): List<BoardRow> {
    val dao = PaperTabsDatabase.getInstance(context).noteDao()
    val decrypt = decryptWith(context)
    val rows = readBoard(loadStoredBoard(dao, limit = -1), decrypt).rows
    val lines = dao.getAllUnlockedNotesWithLinesIncludingTrash().associate { it.note.id to it.lines }
    return rows.map { row ->
        row.copy(rest = lines[row.note.id].orEmpty().mapNotNull { line ->
            val text = runCatching { decrypt(PictureLine.body(line.text), "note:${row.note.id}:line") }.getOrNull() ?: return@mapNotNull null
            if (PictureLine.blobOf(line.text) == null) line.copy(text = text) else line.copy(text = "", picture = text)
        })
    }
}

suspend fun awaitVault(context: Context) {
    (context.applicationContext as? PaperTabsApp)?.awaitVault()
}
