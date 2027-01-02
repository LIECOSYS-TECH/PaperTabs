// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.newUuid
import xyz.liecosys.papertabs.data.nextCopyTitle
import xyz.liecosys.papertabs.data.security.DecryptResult
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.widget.EditorWidgetRefresh
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

suspend fun NoteRepository.createNewNote(folderId: Long? = null, colorHex: String? = null, asChecklist: Boolean = false): Long =
    withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val newNote = NoteEntity(
            title = "",
            colorHex = colorHex ?: AppSettings.defaultNoteColor.value,
            createdAt = now,
            updatedAt = now
        )
        val initialLine = NoteLineEntity(
            noteId = 0L,
            text = "",
            isChecklist = asChecklist,
            isChecked = false,
            lineOrder = 0,
            lineType = if (asChecklist) NoteLineEntity.TYPE_CHECKBOX else NoteLineEntity.TYPE_TEXT
        )
        val newId = database.withTransaction {
            noteDao.insertNoteWithLines(
                newNote.copy(sortOrder = noteDao.getFirstSortOrder(), folderId = existingFolder(folderId)),
                listOf(initialLine)
            )
        }
        PaperNoteWidgetUpdater.request(appContext)
        newId
    }

data class QuickCaptureLineInput(
    val text: String,
    val lineType: String,
    val isChecked: Boolean = false,
    val picture: String? = null,
    val isIndented: Boolean = false
)

suspend fun NoteRepository.createNoteFromQuickCaptureLines(
    title: String,
    lines: List<QuickCaptureLineInput>,
    colorHex: String,
    folderId: Long? = null
): Long = importNotes(listOf(NewNote(title.trim(), lines, colorHex)), folderId).single()

suspend fun NoteRepository.addLines(noteId: Long, title: String, lines: List<QuickCaptureLineInput>): Boolean = withContext(Dispatchers.Default) {
    val heading = title.trim().takeIf { it.isNotEmpty() }?.let { QuickCaptureLineInput(it, NoteLineEntity.TYPE_TEXT) }
    val written = (listOfNotNull(heading) + lines).filter { it.text.isNotBlank() }
    val isAdded = database.withTransaction {
        if (noteDao.isNoteLocked(noteId) != false || noteDao.getNote(noteId)?.deletedAt != null) return@withTransaction false
        val stored = noteDao.getLinesForNote(noteId).sortedBy { it.lineOrder }
        val kept = if (stored.lastOrNull()?.text?.isEmpty() == true) stored.dropLast(1) else stored
        if (kept.size + written.size > TextLimits.LINES) return@withTransaction false
        val added = splitLongLines(written.map { line ->
            val isBox = line.lineType == NoteLineEntity.TYPE_CHECKBOX
            NoteLineEntity(
                noteId = noteId,
                text = line.text,
                isChecklist = isBox,
                isChecked = isBox && line.isChecked,
                lineOrder = 0,
                lineType = line.lineType,
                isIndented = line.isIndented
            )
        }).map { it.copy(text = encryptLine(noteId, it, locked = false)) }
        noteDao.saveNoteWithLines(
            noteId = noteId,
            encryptedTitle = noteDao.getNoteTitle(noteId) ?: "",
            colorHex = noteDao.getNote(noteId)?.colorHex ?: AppSettings.defaultNoteColor.value,
            updatedAt = System.currentTimeMillis(),
            lines = (kept + added).mapIndexed { index, line -> line.copy(lineOrder = index) },
            stored = stored
        )
        true
    }
    if (isAdded) EditorWidgetRefresh.noteSaved(appContext, noteId)
    isAdded
}

suspend fun NoteRepository.importNotes(notes: List<NewNote>, folderId: Long?): List<Long> = withContext(Dispatchers.Default) {
    if (notes.isEmpty()) return@withContext emptyList()
    val ids = database.withTransaction {
        val folder = existingFolder(folderId)
        val firstOrder = noteDao.getFirstSortOrder() - notes.size + 1
        notes.mapIndexed { index, note -> insertWritten(note, existingFolder(note.folderId) ?: folder, firstOrder + index) }
    }
    PaperNoteWidgetUpdater.request(appContext)
    ids
}

private suspend fun NoteRepository.insertWritten(note: NewNote, folderId: Long?, sortOrder: Int): Long {
    val now = System.currentTimeMillis()
    val edited = note.updatedAt.takeIf { it > 0L } ?: now
    val color = note.colorHex ?: AppSettings.defaultNoteColor.value
    val id = noteDao.insertNoteWithLines(
        NoteEntity(
            title = "",
            colorHex = color,
            sortOrder = sortOrder,
            folderId = folderId,
            isPinned = note.isPinned,
            createdAt = note.createdAt.takeIf { it > 0L } ?: now,
            updatedAt = edited
        ),
        emptyList()
    )
    val lines = note.lines.ifEmpty { listOf(QuickCaptureLineInput("", NoteLineEntity.TYPE_TEXT)) }.mapIndexed { index, line ->
        val isBox = line.lineType == NoteLineEntity.TYPE_CHECKBOX
        NoteLineEntity(
            noteId = id,
            text = line.text,
            isChecklist = isBox,
            isChecked = isBox && line.isChecked,
            lineOrder = index,
            lineType = line.lineType,
            picture = line.picture,
            isIndented = line.isIndented
        )
    }
    noteDao.saveNoteWithLines(
        noteId = id,
        encryptedTitle = vault.encrypt(note.title, "note:$id:title"),
        colorHex = color,
        updatedAt = edited,
        lines = splitLongLines(lines).map { it.copy(text = encryptLine(id, it, locked = false)) },
        stored = emptyList()
    )
    return id
}

private suspend fun NoteRepository.titlesInUse(): Set<String> = noteDao.getTitles().mapNotNullTo(HashSet()) { note ->
    (decryptCached(note.title, "note:${note.id}:title") as? DecryptResult.Success)?.text
}

class Duplicate(val noteId: Long, val hasTimer: Boolean, val leftReminder: Boolean)

suspend fun NoteRepository.duplicateNote(noteId: Long): Duplicate? = withContext(Dispatchers.Default) {
    val source = getNoteWithLines(noteId) ?: return@withContext null
    if (source.hasDecryptError) return@withContext null
    val now = System.currentTimeMillis()
    val newNote = NoteEntity(
        title = "",
        colorHex = source.note.colorHex,
        isPinned = false,
        isLocked = source.note.isLocked,
        folderId = source.note.folderId,
        destructAt = source.note.destructAt,
        destructNotifyMinutes = source.note.destructNotifyMinutes,
        createdAt = now,
        updatedAt = now
    )
    val newId = database.withTransaction {
        val order = noteDao.getNote(noteId)?.sortOrder ?: source.note.sortOrder
        noteDao.makeRoomAfter(order)
        noteDao.insertNoteWithLines(newNote.copy(sortOrder = order + 1), emptyList())
    }
    val copied = source.sortedLines().map { it to newUuid() }
    val renamed = copied.mapNotNull { (line, uuid) -> line.uuid?.let { it to uuid } }.toMap()
    val copyTitle = if (source.note.title.isBlank()) "" else nextCopyTitle(source.note.title, titlesInUse(), text(R.string.copy_word))
    runCatching {
        saveNote(
            noteId = newId,
            title = copyTitle,
            colorHex = source.note.colorHex,
            lines = copied.map { (line, uuid) ->
                line.copy(id = 0L, noteId = newId, uuid = uuid, picture = line.picture?.withMoments(renamed))
            }
        )
    }.onFailure {
        withContext(NonCancellable) { noteDao.permanentlyDeleteById(newId) }
        throw it
    }
    newNote.destructAt?.let {
        NoteReminderScheduler.scheduleDestruct(appContext, newId, it, newNote.destructNotifyMinutes)
    }
    Duplicate(newId, hasTimer = newNote.destructAt != null, leftReminder = source.note.reminderAt != null)
}
