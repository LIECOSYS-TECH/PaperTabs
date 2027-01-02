// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.cleanLine
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteInFolder
import xyz.liecosys.papertabs.data.local.newUuid
import xyz.liecosys.papertabs.data.security.DecryptResult
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

internal suspend fun NoteRepository.existingFolder(folderId: Long?): Long? = folderId?.takeIf { noteDao.getFolderById(it) != null }

private fun NoteRepository.decryptFolder(folder: FolderEntity): FolderEntity {
    return when (val res = vault.decryptChecked(folder.name, "folder:${folder.id}:name")) {
        is DecryptResult.Success -> folder.copy(name = res.text)
        is DecryptResult.Failure -> folder.copy(name = text(R.string.folder))
    }
}

fun NoteRepository.observeAllFolders(): Flow<List<FolderEntity>> =
    noteDao.observeAllFolders()
        .map { list -> list.map(::decryptFolder) }
        .flowOn(Dispatchers.Default)

suspend fun NoteRepository.getAllFoldersOnce(): List<FolderEntity> = withContext(Dispatchers.Default) {
    noteDao.getAllFoldersOnce().map(::decryptFolder)
}

suspend fun NoteRepository.createFolder(name: String, parentId: Long? = null): Long = withContext(Dispatchers.Default) {
    val cleanName = cleanLine(name, TextLimits.FOLDER).trim().ifBlank { text(R.string.new_folder) }
    val resolvedParentId = if (parentId != null) {
        val parent = noteDao.getFolderById(parentId)

        if (parent != null && parent.parentId != null) parent.parentId else parent?.id
    } else {
        null
    }
    val newId = database.withTransaction {
        val order = noteDao.getNextFolderSortOrder()
        val insertedId = noteDao.insertFolder(
            FolderEntity(
                name = "",
                parentId = resolvedParentId,
                sortOrder = order,
                createdAt = System.currentTimeMillis(),
                uuid = newUuid()
            )
        )
        val encryptedName = vault.encrypt(cleanName, "folder:$insertedId:name")
        noteDao.updateFolderName(insertedId, encryptedName)
        insertedId
    }
    newId
}

suspend fun NoteRepository.renameFolder(folderId: Long, newName: String) = withContext(Dispatchers.Default) {
    val cleanName = cleanLine(newName, TextLimits.FOLDER).trim()
    if (cleanName.isBlank()) return@withContext
    val encryptedName = vault.encrypt(cleanName, "folder:$folderId:name")
    noteDao.updateFolderName(folderId, encryptedName)
}

suspend fun NoteRepository.setFolderOrder(folderIds: List<Long>) = database.withTransaction {
    folderIds.forEachIndexed { index, id -> noteDao.setFolderOrder(id, index) }
}

private suspend fun NoteRepository.collectFolderSubtreeIds(rootId: Long): List<Long> {
    val all = noteDao.getAllFoldersOnce()
    val result = mutableListOf(rootId)
    val queue = ArrayDeque<Long>()
    queue.add(rootId)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        all.filter { it.parentId == current }.forEach { child ->
            if (child.id !in result) {
                result.add(child.id)
                queue.add(child.id)
            }
        }
    }
    return result
}

class DeletedFolder internal constructor(
    internal val folders: List<FolderEntity>,
    internal val notes: List<NoteInFolder>,
    internal val trashed: List<Long>
)

suspend fun NoteRepository.deleteFolder(folderId: Long, notesGo: NotesGo): DeletedFolder = withContext(Dispatchers.IO) {
    val deleted = database.withTransaction {
        val ids = collectFolderSubtreeIds(folderId)
        val folders = noteDao.getAllFoldersOnce().filter { it.id in ids }
        val notes = ids.chunked(500).flatMap { noteDao.getNotesInFolders(it) }
        val target = if (notesGo == NotesGo.ToParent) folders.firstOrNull { it.id == folderId }?.parentId else null
        val trashed = if (notesGo == NotesGo.ToTrash) {
            ids.chunked(500).flatMap { noteDao.getActiveNoteIdsInFolders(it) }
        } else {
            emptyList()
        }
        val now = System.currentTimeMillis()
        trashed.chunked(500).forEach { noteDao.bulkSoftDelete(it, now) }
        if (target == null) rememberFolders(folders, notes)
        ids.chunked(500).forEach { chunk ->
            noteDao.moveNotesToFolder(chunk, target)
            noteDao.deleteFoldersByIds(chunk)
        }
        DeletedFolder(folders, notes, trashed)
    }
    deleted.trashed.forEach(::silence)
    PaperNoteWidgetUpdater.request(appContext)
    deleted
}

private suspend fun NoteRepository.rememberFolders(folders: List<FolderEntity>, notes: List<NoteInFolder>) {
    val names = folders.associate { folder ->
        folder.id to (vault.decryptChecked(folder.name, "folder:${folder.id}:name") as? DecryptResult.Success)?.text
    }
    val outerNames = getAllFoldersOnce().associate { it.id to it.name }
    val inTrash = notes.map { it.id }.chunked(500).flatMapTo(HashSet()) { noteDao.getTrashedAmong(it) }
    notes.filter { it.id in inTrash }.forEach { note ->
        val own = names[note.folderId]?.ifBlank { null } ?: return@forEach
        val outer = folders.firstOrNull { it.id == note.folderId }?.parentId?.let { names[it] ?: outerNames[it] }?.ifBlank { null }
        val name = if (outer == null) own else "$outer\n$own"
        noteDao.setTrashedFolderName(note.id, vault.encrypt(name, "note:${note.id}:folder"))
    }
}

suspend fun NoteRepository.restoreFolder(deleted: DeletedFolder) = withContext(Dispatchers.IO) {
    database.withTransaction {
        deleted.folders.forEach { noteDao.insertFolder(it) }
        deleted.notes.groupBy { it.folderId }.forEach { (folderId, notes) ->
            notes.map { it.id }.chunked(500).forEach { noteDao.bulkSetNoteFolder(it, folderId) }
        }
        deleted.notes.forEach { noteDao.setTrashedFolderName(it.id, null) }
    }
    deleted.trashed.forEach { restoreFromTrash(it) }
}

suspend fun NoteRepository.setNoteFolder(noteId: Long, folderId: Long?) = bulkSetNoteFolder(listOf(noteId), folderId)

suspend fun NoteRepository.bulkSetNoteFolder(noteIds: List<Long>, folderId: Long?) = withContext(Dispatchers.IO) {
    if (noteIds.isEmpty()) return@withContext
    database.withTransaction {
        check(folderId == existingFolder(folderId)) { "The folder is gone." }
        noteIds.chunked(500).forEach { noteDao.bulkSetNoteFolder(it, folderId) }
    }
}
