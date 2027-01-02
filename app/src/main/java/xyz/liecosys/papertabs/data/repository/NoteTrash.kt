// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import androidx.room.withTransaction
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

private const val DAY_MS = 24L * 60L * 60L * 1000L

private suspend fun NoteRepository.lockedOnesWaiting(noteIds: List<Long>): List<Long> {
    val waiting = VoiceInbox.notes(appContext) + setOfNotNull(VoiceRecorder.live.value?.noteId)
    return noteIds.filter { it in waiting && noteDao.isNoteLocked(it) == true }
}

suspend fun NoteRepository.bulkMoveToTrash(noteIds: List<Long>) {
    if (noteIds.isEmpty()) return
    val now = System.currentTimeMillis()
    allOrNone(noteIds) { noteDao.bulkSoftDelete(it, now) }
    noteIds.forEach(::silence)
    PaperNoteWidgetUpdater.request(appContext)
}

suspend fun NoteRepository.moveToTrash(noteId: Long) {
    noteDao.softDeleteNoteById(noteId, System.currentTimeMillis())
    silence(noteId)
    PaperNoteWidgetUpdater.request(appContext)
}

suspend fun NoteRepository.restoreFromTrash(noteId: Long): String? {
    val gone = noteDao.getNote(noteId)?.let(::goneFolderOf)
    val same = gone?.let { folderCalled(it) }
    database.withTransaction {
        noteDao.restoreFromTrash(noteId)
        if (same != null) noteDao.fileUnfiled(listOf(noteId), same)
    }
    noteDao.getNote(noteId)?.let { restored ->
        reminders.wake(restored)
        val destructAt = restored.destructAt
        if (destructAt != null && destructAt > System.currentTimeMillis()) {
            NoteReminderScheduler.scheduleDestruct(appContext, noteId, destructAt, restored.destructNotifyMinutes)
        }
    }
    PaperNoteWidgetUpdater.request(appContext)
    return gone.takeIf { same == null }
}

private suspend fun NoteRepository.folderCalled(path: String): Long? {
    fun FolderEntity.isCalled(name: String) = this.name.trim().equals(name.trim(), ignoreCase = true)
    val all = getAllFoldersOnce()
    val named = all.filter { it.isCalled(path.folderName()) }
    val outer = path.outerFolder()
    return (
        named.firstOrNull { folder ->
            all.firstOrNull { it.id == folder.parentId }.let { if (outer == null) it == null else it?.isCalled(outer) == true }
        } ?: named.firstOrNull()
    )?.id
}

suspend fun NoteRepository.putBackInto(path: String, noteIds: List<Long>) {
    val folderId = folderCalled(path) ?: createFolder(path.folderName(), path.outerFolder()?.let { outer ->
        getAllFoldersOnce().firstOrNull {
            it.parentId == null && it.name.trim().equals(outer.trim(), ignoreCase = true)
        }?.id ?: createFolder(outer)
    })
    noteIds.chunked(500).forEach { noteDao.fileUnfiled(it, folderId) }
}

suspend fun NoteRepository.permanentlyDelete(noteId: Long) {
    silenceForGood(noteId)
    val blobs = noteDao.getPictureBlobsOf(listOf(noteId))
    val waiting = lockedOnesWaiting(listOf(noteId))
    noteDao.permanentlyDeleteById(noteId)
    forgetDeletedText()
    forgetPictures(blobs + waiting.flatMap(::dropWhatWaits))
    PaperNoteWidgetUpdater.request(appContext)
}

suspend fun NoteRepository.emptyTrash() = deleteForever(noteDao.getTrashedIds())

suspend fun NoteRepository.deleteForever(noteIds: List<Long>) {
    deleteTrashed(noteIds)
    PaperNoteWidgetUpdater.request(appContext)
}

suspend fun NoteRepository.purgeExpiredTrash(retentionDays: Long = 30L) =
    deleteTrashed(noteDao.getTrashedIds(System.currentTimeMillis() - retentionDays * DAY_MS))

private suspend fun NoteRepository.deleteTrashed(noteIds: List<Long>) {
    if (noteIds.isEmpty()) return
    val blobs = noteDao.getPictureBlobsOf(noteIds)
    val waiting = lockedOnesWaiting(noteIds)
    noteIds.chunked(500).forEach { ids ->
        ids.forEach(::silenceForGood)
        noteDao.deleteTrashed(ids)
    }
    forgetDeletedText()
    forgetPictures(blobs + waiting.flatMap(::dropWhatWaits))
}
