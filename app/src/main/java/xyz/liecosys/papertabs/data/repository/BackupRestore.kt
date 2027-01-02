// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import androidx.room.withTransaction
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.newUuid
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.security.BackupFolder
import xyz.liecosys.papertabs.data.security.BackupJson
import xyz.liecosys.papertabs.data.security.BackupNote
import xyz.liecosys.papertabs.data.security.BackupPayload
import xyz.liecosys.papertabs.data.security.LockedKeyException
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.ui.board.RestoreChoice
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

private const val QUERY_CHUNK = 500

data class ImportResult(
    val imported: Int,
    val lockedLeftOut: Int = 0,
    val alreadyHere: Int = 0,
    val expired: Int = 0,
    val folders: Int = 0,
    val settings: Boolean = false
)

private data class LineKey(val text: String, val type: String, val isChecked: Boolean)

private data class NoteKey(val title: String, val createdAt: Long, val lines: List<LineKey>)

private class NotesHere(val whole: Set<NoteKey>, val sealed: Set<Pair<String, Long>>, val uuids: Set<String>)

private fun textOrPicture(text: String, picture: String?) = picture?.let { Picture.read(it)?.blob } ?: text

private suspend fun NoteRepository.notesHere(): NotesHere {
    val (sealed, whole) = getAllNotesOnce().partition { it.hasDecryptError }
    return NotesHere(
        whole.mapTo(HashSet()) { item ->
            NoteKey(
                item.note.title,
                item.note.createdAt,
                item.sortedLines().map { LineKey(textOrPicture(it.text, it.picture), it.lineType, it.isChecked) }
            )
        },
        sealed.mapTo(HashSet()) { it.note.title to it.note.createdAt },
        (sealed.filterNot { it.isDamaged } + whole).mapNotNullTo(HashSet()) { it.note.uuid }
    )
}

private fun NotesHere.has(note: BackupNote): Boolean {
    if (note.uuid != null && note.uuid in uuids) return true
    val lines = note.lines
        .flatMap { line -> LongText.split(textOrPicture(line.text, line.picture)).map { LineKey(it, line.lineType, line.isChecked) } }
        .ifEmpty { listOf(LineKey("", NoteLineEntity.TYPE_TEXT, false)) }
    return NoteKey(note.title, note.createdAt, lines) in whole || (note.title to note.createdAt) in sealed
}

suspend fun NoteRepository.countMissing(payload: BackupPayload): Int = withContext(Dispatchers.Default) {
    val here = notesHere()
    payload.notes.count { !here.has(it) }
}

suspend fun NoteRepository.importBackupPayload(
    payload: BackupPayload,
    choice: RestoreChoice = RestoreChoice(),
    onProgress: (Int, Int) -> Unit = { _, _ -> }
): ImportResult = withContext(Dispatchers.Default) {
    val startedAt = System.currentTimeMillis()
    val here = if (choice.onlyMissing) notesHere() else null
    val (gone, running) = payload.notes.partition { (it.destructAt ?: Long.MAX_VALUE) <= startedAt }
    val wanted = running.filter { here?.has(it) != true }
    val lockedCount = wanted.count { it.isLocked }
    if (lockedCount > 0 && !choice.skipLocked && !LockedNoteVault.isUnsealed()) throw LockedKeyException()
    val restore = BackupRestore(getAllFoldersOnce(), choice)
    val imported = database.withTransaction {
        takeUuids(restore, wanted)
        restoreFolders(restore, payload.folders)
        restoreNotes(restore, wanted, onProgress)
    }
    restore.reminders.forEach { id -> noteDao.getNote(id)?.let { reminders.wake(it) } }
    restore.timers.forEach { (id, at, notify) -> NoteReminderScheduler.scheduleDestruct(appContext, id, at, notify) }
    payload.settings?.takeIf { choice.withSettings }?.let { settings ->
        withContext(Dispatchers.Main) { AppSettings.takeFromBackup(appContext, settings) }
    }
    PaperNoteWidgetUpdater.request(appContext)
    ImportResult(
        imported = imported,
        lockedLeftOut = if (choice.skipLocked) lockedCount else 0,
        alreadyHere = running.size - wanted.size,
        expired = gone.size,
        folders = restore.newFolders,
        settings = payload.settings != null && choice.withSettings
    )
}

private suspend fun NoteRepository.takeUuids(restore: BackupRestore, wanted: List<BackupNote>) {
    wanted.mapNotNull { it.uuid }.chunked(QUERY_CHUNK).forEach { restore.taken += noteDao.getNoteUuidsAmong(it) }
    wanted.flatMap { note -> note.lines.mapNotNull { it.uuid } }.chunked(QUERY_CHUNK).forEach {
        restore.taken += noteDao.getLineUuidsAmong(it)
    }
}

private suspend fun NoteRepository.restoreFolders(restore: BackupRestore, folders: List<BackupFolder>) {
    var nextOrder = noteDao.getNextFolderSortOrder()
    BackupJson.normalizeFolders(folders).forEach { folder ->
        val parent = folder.parentId?.let { restore.folderIds[it] }
        val name = folder.name.trim().ifBlank { text(R.string.folder) }
        restore.folderIds[folder.id] = restore.folderHere(folder.uuid, name, parent) ?: insertFolder(
            FolderEntity(
                name = "",
                parentId = parent,
                sortOrder = nextOrder++,
                createdAt = folder.createdAt,
                uuid = restore.freeUuid(folder.uuid)
            ),
            name
        ).also { restore.newFolders++ }
    }
}

internal suspend fun NoteRepository.insertFolder(folder: FolderEntity, name: String): Long = noteDao.insertFolder(folder).also { id ->
    noteDao.updateFolderName(id, vault.encrypt(name, "folder:$id:name"))
}

private suspend fun NoteRepository.restoreNotes(restore: BackupRestore, wanted: List<BackupNote>, onProgress: (Int, Int) -> Unit): Int {
    val firstOrder = noteDao.getFirstSortOrder() - wanted.size + 1
    val now = System.currentTimeMillis()
    var count = 0
    wanted.forEachIndexed { index, note ->
        onProgress(index + 1, wanted.size)
        val isLeftOut = note.isLocked && restore.choice.skipLocked || note.destructAt != null && note.destructAt <= now
        if (!isLeftOut) restoreNote(restore, note, firstOrder + count++)
    }
    return count
}

private suspend fun NoteRepository.restoreNote(restore: BackupRestore, note: BackupNote, sortOrder: Int) {
    val row = NoteEntity(
        title = "",
        colorHex = note.colorHex,
        sortOrder = sortOrder,
        isPinned = note.isPinned,
        isLocked = note.isLocked,
        folderId = note.folderId?.let { restore.folderIds[it] },
        reminderAt = note.reminderAt,
        reminderRepeat = note.reminderRepeat.takeIf { note.reminderAt != null },
        reminderLocalTime = note.reminderLocalTime,
        reminderZone = ZoneId.systemDefault().id.takeIf { note.reminderLocalTime != null },
        destructAt = note.destructAt,
        destructNotifyMinutes = note.destructNotifyMinutes.takeIf { note.destructAt != null },
        createdAt = note.createdAt,
        updatedAt = note.updatedAt,
        placedAt = note.placedAt,
        uuid = restore.freeUuid(note.uuid)
    )
    val id = noteDao.insertNoteWithLines(row, emptyList())
    noteDao.saveNoteWithLines(
        noteId = id,
        encryptedTitle = vault.encrypt(note.title, "note:$id:title"),
        colorHex = note.colorHex,
        updatedAt = note.updatedAt,
        lines = splitLongLines(restoredLines(restore, note, id)).map { it.copy(text = encryptLine(id, it, note.isLocked)) },
        stored = emptyList()
    )
    if (note.reminderAt != null) restore.reminders += id
    if (note.destructAt != null) restore.timers += Triple(id, note.destructAt, note.destructNotifyMinutes)
}

private fun NoteRepository.restoredLines(restore: BackupRestore, note: BackupNote, noteId: Long): List<NoteLineEntity> {
    if (note.lines.isEmpty()) {
        return listOf(NoteLineEntity(noteId = noteId, text = "", isChecklist = false, isChecked = false, lineOrder = 0))
    }
    val uuids = note.lines.map { restore.freeUuid(it.uuid) }
    val renamed = note.lines.zip(uuids).mapNotNull { (line, uuid) -> line.uuid?.takeIf { it != uuid }?.let { it to uuid } }.toMap()
    return note.lines.mapIndexed { index, line ->
        NoteLineEntity(
            noteId = noteId,
            text = line.text,
            isChecklist = line.isChecklist || line.lineType == NoteLineEntity.TYPE_CHECKBOX,
            isChecked = line.isChecked,
            lineOrder = index,
            lineType = line.lineType,
            uuid = uuids[index],
            picture = line.picture?.withMoments(renamed),
            isIndented = line.isIndented
        )
    }
}

private class BackupRestore(folders: List<FolderEntity>, val choice: RestoreChoice) {
    private val known = if (choice.onlyMissing) folders else emptyList()
    private val byPlace = known.associate { (it.name to it.parentId) to it.id }
    private val byUuid = known.filter { it.uuid != null }.associate { it.uuid to it.id }
    val taken = folders.mapNotNullTo(HashSet()) { it.uuid }
    val folderIds = mutableMapOf<Long, Long>()
    val reminders = mutableListOf<Long>()
    val timers = mutableListOf<Triple<Long, Long, Int?>>()
    var newFolders = 0

    fun freeUuid(wished: String?) = wished?.takeIf(taken::add) ?: newUuid()

    fun folderHere(uuid: String?, name: String, parentId: Long?) = uuid?.let(byUuid::get) ?: byPlace[name to parentId]
}
