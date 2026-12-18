// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    fun observeAllNotesWithLines(): Flow<List<NoteWithLines>>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    suspend fun getAllNotesWithLinesOnce(): List<NoteWithLines>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isLocked = 0 ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    fun observeUnlockedNotesWithLines(): Flow<List<NoteWithLines>>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isLocked = 0 ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    suspend fun getUnlockedNotesWithLinesOnce(): List<NoteWithLines>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrashedNotesWithLines(): Flow<List<NoteWithLines>>

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :noteId")
    fun observeNoteWithLines(noteId: Long): Flow<NoteWithLines?>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isLocked = 0 ORDER BY updatedAt DESC LIMIT 1")
    fun observeMostRecentNoteWithLines(): Flow<NoteWithLines?>

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :noteId")
    suspend fun getNoteWithLines(noteId: Long): NoteWithLines?

    @Transaction
    @Query("SELECT * FROM notes WHERE isLocked = 1")
    suspend fun getLockedNotesWithLinesOnce(): List<NoteWithLines>

    @Transaction
    @Query("SELECT * FROM notes WHERE isLocked = 0")
    suspend fun getAllUnlockedNotesWithLinesIncludingTrash(): List<NoteWithLines>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isLocked = 0 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getMostRecentNoteWithLines(): NoteWithLines?

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND reminderAt IS NOT NULL AND reminderAt > :nowMs")
    suspend fun getUpcomingReminderNotes(nowMs: Long): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND reminderAt IS NOT NULL AND reminderAt <= :nowMs")
    suspend fun getOverdueReminderNotes(nowMs: Long): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE destructAt IS NOT NULL AND destructAt > :nowMs")
    suspend fun getUpcomingDestructNotes(nowMs: Long): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE destructAt IS NOT NULL AND destructAt <= :nowMs")
    suspend fun getExpiredDestructNotes(nowMs: Long): List<NoteEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM notes")
    suspend fun getNextSortOrder(): Int

    @Query("SELECT COUNT(*) FROM notes WHERE deletedAt IS NULL")
    suspend fun getActiveNoteCountOnce(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM notes WHERE deletedAt IS NULL AND isLocked = 1)")
    suspend fun hasAnyLockedNotesOnce(): Boolean

    @Query("SELECT isLocked FROM notes WHERE id = :noteId")
    suspend fun isNoteLocked(noteId: Long): Boolean?

    @Query("SELECT id FROM notes")
    suspend fun getAllNoteIdsOnce(): List<Long>

    @Query("UPDATE notes SET sortOrder = :sortOrder WHERE id = :noteId")
    suspend fun updateSortOrder(noteId: Long, sortOrder: Int)

    @Transaction
    suspend fun updateSortOrders(orders: List<Pair<Long, Int>>) {
        for ((noteId, order) in orders) {
            updateSortOrder(noteId, order)
        }
    }

    @Query("UPDATE notes SET title = :title, colorHex = :colorHex, updatedAt = :updatedAt WHERE id = :noteId AND deletedAt IS NULL")
    suspend fun updateNoteContent(noteId: Long, title: String, colorHex: String, updatedAt: Long): Int

    @Query("SELECT id FROM note_lines WHERE noteId = :noteId")
    suspend fun getLineIdsForNote(noteId: Long): List<Long>

    @Query("DELETE FROM note_lines WHERE id IN (:lineIds)")
    suspend fun deleteLinesByIds(lineIds: List<Long>)

    @Update
    suspend fun updateLine(line: NoteLineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteEntity): Long

    @Query("UPDATE notes SET isPinned = :isPinned WHERE id = :noteId")
    suspend fun setPinned(noteId: Long, isPinned: Boolean)

    @Query("UPDATE notes SET isLocked = :isLocked WHERE id = :noteId")
    suspend fun setLocked(noteId: Long, isLocked: Boolean)

    @Query("UPDATE notes SET reminderAt = :reminderAt, reminderRepeat = :repeat WHERE id = :noteId")
    suspend fun setReminder(noteId: Long, reminderAt: Long?, repeat: String?)

    @Query("UPDATE notes SET destructAt = :destructAt, destructNotifyMinutes = :notifyMinutes WHERE id = :noteId")
    suspend fun setDestruct(noteId: Long, destructAt: Long?, notifyMinutes: Int?)

    @Query("UPDATE notes SET isPinned = :isPinned WHERE id IN (:noteIds)")
    suspend fun bulkSetPinned(noteIds: List<Long>, isPinned: Boolean)

    @Query("UPDATE notes SET colorHex = :colorHex, updatedAt = :updatedAt WHERE id IN (:noteIds)")
    suspend fun bulkUpdateColor(noteIds: List<Long>, colorHex: String, updatedAt: Long)

    @Query("UPDATE notes SET deletedAt = :deletedAt WHERE id IN (:noteIds)")
    suspend fun bulkSoftDelete(noteIds: List<Long>, deletedAt: Long)

    @Query("UPDATE notes SET deletedAt = :deletedAt WHERE id = :noteId")
    suspend fun softDeleteNoteById(noteId: Long, deletedAt: Long)

    @Query("UPDATE notes SET deletedAt = NULL WHERE id = :noteId")
    suspend fun restoreFromTrash(noteId: Long)

    @Query("DELETE FROM notes WHERE id = :noteId")
    suspend fun permanentlyDeleteById(noteId: Long)

    @Query("DELETE FROM notes WHERE deletedAt IS NOT NULL")
    suspend fun emptyTrash()

    @Query("DELETE FROM notes WHERE deletedAt IS NOT NULL AND deletedAt < :cutoffMs")
    suspend fun purgeExpiredTrash(cutoffMs: Long)

    @Query("UPDATE note_lines SET isChecked = NOT isChecked WHERE id = :lineId AND noteId = :noteId AND noteId IN (SELECT id FROM notes WHERE id = :noteId AND isLocked = 0 AND deletedAt IS NULL)")
    suspend fun toggleLineChecked(noteId: Long, lineId: Long)

    @Query("UPDATE notes SET updatedAt = :updatedAt WHERE id = :noteId")
    suspend fun touchNoteUpdated(noteId: Long, updatedAt: Long)

    @Transaction
    suspend fun toggleWidgetLine(noteId: Long, lineId: Long, updatedAt: Long) {
        toggleLineChecked(noteId, lineId)
        touchNoteUpdated(noteId, updatedAt)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLines(lines: List<NoteLineEntity>): List<Long>

    @Transaction
    suspend fun insertNoteWithLines(
        note: NoteEntity,
        lines: List<NoteLineEntity>
    ): Long {
        val insertedId = insertNote(note)
        if (lines.isNotEmpty()) {
            val normalizedLines = lines.mapIndexed { index, line ->
                line.copy(id = 0L, noteId = insertedId, lineOrder = index)
            }
            insertLines(normalizedLines)
        }
        return insertedId
    }

    @Transaction
    suspend fun saveNoteWithLines(
        noteId: Long,
        encryptedTitle: String,
        colorHex: String,
        updatedAt: Long,
        lines: List<NoteLineEntity>
    ): List<Long> {
        val updatedRows = updateNoteContent(noteId, encryptedTitle, colorHex, updatedAt)
        if (updatedRows == 0) return emptyList()

        val existingIds = getLineIdsForNote(noteId).toSet()
        val incomingExistingIds = lines.mapNotNull { it.id.takeIf { id -> id > 0L && id in existingIds } }.toSet()
        val toDelete = existingIds.filterNot { it in incomingExistingIds }
        if (toDelete.isNotEmpty()) {
            toDelete.chunked(500).forEach { deleteLinesByIds(it) }
        }

        val resultIds = ArrayList<Long>(lines.size)
        val toInsert = mutableListOf<Pair<Int, NoteLineEntity>>()
        lines.forEachIndexed { index, line ->
            val normalized = line.copy(noteId = noteId, lineOrder = index)
            if (normalized.id > 0L && normalized.id in existingIds) {
                updateLine(normalized)
                resultIds.add(normalized.id)
            } else {
                resultIds.add(0L)
                toInsert.add(index to normalized.copy(id = 0L))
            }
        }
        if (toInsert.isNotEmpty()) {
            val insertedIds = insertLines(toInsert.map { it.second })
            toInsert.forEachIndexed { idx, (pos, _) ->
                resultIds[pos] = insertedIds.getOrElse(idx) { 0L }
            }
        }
        return resultIds
    }

    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAllFoldersOnce(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE id = :folderId")
    suspend fun getFolderById(folderId: Long): FolderEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM folders")
    suspend fun getNextFolderSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Query("UPDATE folders SET name = :encryptedName WHERE id = :folderId")
    suspend fun updateFolderName(folderId: Long, encryptedName: String)

    @Query("DELETE FROM folders WHERE id IN (:folderIds)")
    suspend fun deleteFoldersByIds(folderIds: List<Long>)

    @Query("UPDATE notes SET folderId = :targetFolderId WHERE folderId IN (:fromFolderIds)")
    suspend fun moveNotesToFolder(fromFolderIds: List<Long>, targetFolderId: Long?)

    @Query("SELECT id FROM notes WHERE deletedAt IS NULL AND folderId IN (:folderIds)")
    suspend fun getActiveNoteIdsInFolders(folderIds: List<Long>): List<Long>

    @Query("UPDATE notes SET folderId = :folderId WHERE id = :noteId")
    suspend fun setNoteFolder(noteId: Long, folderId: Long?)

    @Query("UPDATE notes SET folderId = :folderId WHERE id IN (:noteIds)")
    suspend fun bulkSetNoteFolder(noteIds: List<Long>, folderId: Long?)

}
