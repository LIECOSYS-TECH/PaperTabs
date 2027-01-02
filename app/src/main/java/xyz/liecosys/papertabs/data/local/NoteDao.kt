// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import java.util.UUID
import kotlinx.coroutines.flow.Flow

internal fun newUuid(): String = UUID.randomUUID().toString()

internal fun knownUuid(raw: String): String? =
    raw.lowercase().takeIf { it.length == 36 && runCatching { UUID.fromString(it).toString() == it }.getOrDefault(false) }

data class BoxCount(val noteId: Long, val total: Int, val ticked: Int)

data class NoteTitle(val id: Long, val title: String)

data class NotePlace(val id: Long, val sortOrder: Int)

data class EditPlace(val id: Long, val place: Long)

data class NoteInFolder(
    val id: Long,
    val folderId: Long
)

data class OversizedLine(
    val id: Long,
    val noteId: Long,
    val length: Int
)

interface NoteDao {
    fun observeAllNotesWithLines(): Flow<List<NoteWithLines>>

    suspend fun getAllNotesWithLinesOnce(nowMs: Long = System.currentTimeMillis()): List<NoteWithLines>

    suspend fun getFirstOpenNotes(
        limit: Int,
        byEdit: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        folders: Set<Long>? = null
    ): List<NoteEntity>

    suspend fun countOpenNotes(nowMs: Long = System.currentTimeMillis(), folders: Set<Long>? = null): Int

    suspend fun getFirstLines(noteIds: List<Long>): List<NoteLineEntity>

    suspend fun countBoxes(noteIds: List<Long>): List<BoxCount>

    fun observeTrashedNotesWithLines(): Flow<List<NoteWithLines>>

    fun observeNoteWithLines(noteId: Long): Flow<NoteWithLines?>

    fun observeMostRecentNoteWithLines(nowMs: Long = System.currentTimeMillis()): Flow<NoteWithLines?>

    suspend fun getNoteWithLines(noteId: Long, nowMs: Long = System.currentTimeMillis()): NoteWithLines?

    suspend fun getLockedNotesWithLinesOnce(): List<NoteWithLines>

    suspend fun getAllUnlockedNotesWithLinesIncludingTrash(): List<NoteWithLines>

    suspend fun getMostRecentNoteWithLines(nowMs: Long = System.currentTimeMillis()): NoteWithLines?

    suspend fun getNotesWithReminder(): List<NoteEntity>

    suspend fun getUpcomingDestructNotes(nowMs: Long): List<NoteEntity>

    suspend fun getExpiredDestructNotes(nowMs: Long): List<NoteEntity>

    fun observeNote(noteId: Long): Flow<NoteEntity?>

    suspend fun getNote(noteId: Long): NoteEntity?

    suspend fun deleteIfExpired(noteId: Long, nowMs: Long): Int

    suspend fun getFirstSortOrder(): Int

    suspend fun makeRoomAfter(sortOrder: Int)

    suspend fun deleteBlankNotes(beforeMs: Long): Int

    suspend fun forgetMissingFolders()

    suspend fun getNotesInFolders(folderIds: List<Long>): List<NoteInFolder>

    suspend fun getActiveNoteCountOnce(nowMs: Long = System.currentTimeMillis()): Int

    suspend fun getTrashedNoteCountOnce(nowMs: Long = System.currentTimeMillis()): Int

    suspend fun fillMissingUuids()

    suspend fun getNoteUuidsAmong(uuids: List<String>): List<String>

    suspend fun getLineUuidsAmong(uuids: List<String>): List<String>

    suspend fun saveVaultCanary(canary: VaultCanaryEntity)

    suspend fun getVaultCanary(): String?

    suspend fun hasAnyLockedNotesOrTrash(): Boolean

    suspend fun isNoteLocked(noteId: Long): Boolean?

    suspend fun getAllNoteIdsOnce(): List<Long>

    suspend fun updateSortOrders(orders: List<Pair<Long, Int>>)

    suspend fun insertNote(note: NoteEntity): Long

    suspend fun setPinned(noteId: Long, isPinned: Boolean)

    suspend fun setLocked(noteId: Long, isLocked: Boolean)

    suspend fun setReminder(
        noteId: Long,
        reminderAt: Long?,
        repeat: String?,
        localTime: String?,
        zone: String?,
        shownAt: Long? = null,
        snoozeUntil: Long? = null
    )

    suspend fun setReminderMoment(noteId: Long, reminderAt: Long)

    suspend fun moveReminder(noteId: Long, reminderAt: Long, localTime: String, zone: String)

    suspend fun setReminderShown(noteId: Long, shownAt: Long)

    suspend fun setSnooze(noteId: Long, snoozeUntil: Long?, shownAt: Long?)

    suspend fun setDestruct(noteId: Long, destructAt: Long?, notifyMinutes: Int?)

    suspend fun bulkSetPinned(noteIds: List<Long>, isPinned: Boolean)

    suspend fun bulkUpdateColor(noteIds: List<Long>, colorHex: String)

    suspend fun bulkSoftDelete(noteIds: List<Long>, deletedAt: Long)

    suspend fun softDeleteNoteById(noteId: Long, deletedAt: Long)

    suspend fun restoreFromTrash(noteId: Long)

    suspend fun setTrashedFolderName(noteId: Long, encryptedName: String?)

    suspend fun getTrashedAmong(noteIds: List<Long>): List<Long>

    suspend fun permanentlyDeleteById(noteId: Long)

    suspend fun getTrashedIds(beforeMs: Long = Long.MAX_VALUE): List<Long>

    suspend fun deleteTrashed(noteIds: List<Long>)

    suspend fun getTitles(): List<NoteTitle>

    suspend fun getEditPlaces(noteIds: List<Long>): List<EditPlace>

    suspend fun setPlacedAt(noteId: Long, placedAt: Long)

    suspend fun getSortOrders(noteIds: List<Long>): List<NotePlace>

    suspend fun getUpdatedAt(noteId: Long): Long?

    suspend fun touchNoteUpdated(noteId: Long, updatedAt: Long)

    suspend fun setLineChecked(
        noteId: Long,
        lineId: Long,
        isChecked: Boolean,
        sorts: Boolean,
        updatedAt: Long,
        keepsPlace: Boolean
    ): Boolean

    suspend fun insertLines(lines: List<NoteLineEntity>): List<Long>

    suspend fun insertNoteWithLines(
        note: NoteEntity,
        lines: List<NoteLineEntity>
    ): Long

    suspend fun getLinesForNote(noteId: Long): List<NoteLineEntity>

    suspend fun getNoteTitle(noteId: Long): String?

    suspend fun getOversizedLines(maxLength: Int): List<OversizedLine>

    suspend fun getLineTextPiece(lineId: Long, from: Int, count: Int): String?

    suspend fun getLineWithoutText(lineId: Long): NoteLineEntity?

    suspend fun replaceLineWithParts(line: NoteLineEntity, texts: List<String>)

    suspend fun saveNoteWithLines(
        noteId: Long,
        encryptedTitle: String,
        colorHex: String,
        updatedAt: Long,
        lines: List<NoteLineEntity>,
        stored: List<NoteLineEntity>
    ): List<Long>

    suspend fun getLatestDraft(exceptId: Int): QuickCaptureDraftEntity?

    suspend fun hasDraft(exceptId: Int): Boolean

    suspend fun getNextDraftId(): Int

    suspend fun saveDraft(draft: QuickCaptureDraftEntity)

    suspend fun deleteDraft(draftId: Int)

    fun observeAllFolders(): Flow<List<FolderEntity>>

    suspend fun getAllFoldersOnce(): List<FolderEntity>

    suspend fun getFolderById(folderId: Long): FolderEntity?

    suspend fun getNextFolderSortOrder(): Int

    suspend fun insertFolder(folder: FolderEntity): Long

    suspend fun updateFolderName(folderId: Long, encryptedName: String)

    suspend fun setFolderOrder(folderId: Long, sortOrder: Int)

    suspend fun deleteFoldersByIds(folderIds: List<Long>)

    suspend fun moveNotesToFolder(fromFolderIds: List<Long>, targetFolderId: Long?)

    suspend fun getActiveNoteIdsInFolders(folderIds: List<Long>): List<Long>

    suspend fun setNoteFolder(noteId: Long, folderId: Long?)

    suspend fun bulkSetNoteFolder(noteIds: List<Long>, folderId: Long?)

    suspend fun fileUnfiled(noteIds: List<Long>, folderId: Long)

    suspend fun updateLineTexts(lines: List<NoteLineEntity>)

    suspend fun getPictureBlobs(): List<String>

    suspend fun getPictureBlobsOf(noteIds: List<Long>): List<String>
}
