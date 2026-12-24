// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface NoteDao {

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    fun observeAllNotesWithLines(): Flow<List<NoteWithLines>>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND (destructAt IS NULL OR destructAt > :nowMs) ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    suspend fun getAllNotesWithLinesOnce(nowMs: Long = System.currentTimeMillis()): List<NoteWithLines>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isLocked = 0 ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    fun observeUnlockedNotesWithLines(): Flow<List<NoteWithLines>>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isLocked = 0 AND (destructAt IS NULL OR destructAt > :nowMs) ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    suspend fun getUnlockedNotesWithLinesOnce(nowMs: Long = System.currentTimeMillis()): List<NoteWithLines>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrashedNotesWithLines(): Flow<List<NoteWithLines>>

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :noteId")
    fun observeNoteWithLines(noteId: Long): Flow<NoteWithLines?>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isLocked = 0 AND (destructAt IS NULL OR destructAt > :nowMs) ORDER BY updatedAt DESC LIMIT 1")
    fun observeMostRecentNoteWithLines(nowMs: Long = System.currentTimeMillis()): Flow<NoteWithLines?>

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :noteId AND (destructAt IS NULL OR destructAt > :nowMs)")
    suspend fun getNoteWithLines(noteId: Long, nowMs: Long = System.currentTimeMillis()): NoteWithLines?

    @Transaction
    @Query("SELECT * FROM notes WHERE isLocked = 1")
    suspend fun getLockedNotesWithLinesOnce(): List<NoteWithLines>

    @Transaction
    @Query("SELECT * FROM notes WHERE isLocked = 0")
    suspend fun getAllUnlockedNotesWithLinesIncludingTrash(): List<NoteWithLines>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isLocked = 0 AND (destructAt IS NULL OR destructAt > :nowMs) ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getMostRecentNoteWithLines(nowMs: Long = System.currentTimeMillis()): NoteWithLines?

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND reminderAt IS NOT NULL AND reminderAt > :nowMs")
    suspend fun getUpcomingReminderNotes(nowMs: Long): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND reminderAt IS NOT NULL AND reminderAt <= :nowMs")
    suspend fun getOverdueReminderNotes(nowMs: Long): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE destructAt IS NOT NULL AND destructAt > :nowMs")
    suspend fun getUpcomingDestructNotes(nowMs: Long): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE destructAt IS NOT NULL AND destructAt <= :nowMs")
    suspend fun getExpiredDestructNotes(nowMs: Long): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :noteId")
    fun observeNote(noteId: Long): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE id = :noteId")
    suspend fun getNote(noteId: Long): NoteEntity?

    @Query("DELETE FROM notes WHERE id = :noteId AND destructAt IS NOT NULL AND destructAt <= :nowMs")
    suspend fun deleteIfExpired(noteId: Long, nowMs: Long): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM notes")
    suspend fun getNextSortOrder(): Int

    @Query("SELECT COUNT(*) FROM notes WHERE deletedAt IS NULL AND (destructAt IS NULL OR destructAt > :nowMs)")
    suspend fun getActiveNoteCountOnce(nowMs: Long = System.currentTimeMillis()): Int

    @Query("SELECT COUNT(*) FROM notes WHERE deletedAt IS NOT NULL AND (destructAt IS NULL OR destructAt > :nowMs)")
    suspend fun getTrashedNoteCountOnce(nowMs: Long = System.currentTimeMillis()): Int

    @Query("SELECT id FROM notes WHERE uuid IS NULL")
    suspend fun getNoteIdsWithoutUuid(): List<Long>

    @Query("UPDATE notes SET uuid = :uuid WHERE id = :noteId")
    suspend fun setUuid(noteId: Long, uuid: String)

    @Transaction
    suspend fun fillMissingUuids() {
        getNoteIdsWithoutUuid().forEach { setUuid(it, UUID.randomUUID().toString()) }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveVaultCanary(canary: VaultCanaryEntity)

    @Query("SELECT canary FROM vault_canary LIMIT 1")
    suspend fun getVaultCanary(): String?

    @Query("SELECT EXISTS(SELECT 1 FROM notes WHERE deletedAt IS NULL AND isLocked = 1)")
    suspend fun hasAnyLockedNotesOnce(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM notes WHERE isLocked = 1)")
    suspend fun hasAnyLockedNotesOrTrash(): Boolean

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

    @Query("SELECT * FROM note_lines WHERE noteId = :noteId")
    suspend fun getLinesForNote(noteId: Long): List<NoteLineEntity>

    @Query("SELECT title FROM notes WHERE id = :noteId")
    suspend fun getNoteTitle(noteId: Long): String?

    @Query("SELECT EXISTS(SELECT 1 FROM notes WHERE id = :noteId AND deletedAt IS NULL AND isLocked = 0)")
    suspend fun isNoteOpenlyReadable(noteId: Long): Boolean

    @Query("SELECT id, noteId, length(text) AS length FROM note_lines WHERE length(text) > :maxLength")
    suspend fun getOversizedLines(maxLength: Int): List<OversizedLine>

    @Query("SELECT substr(text, :from, :count) FROM note_lines WHERE id = :lineId")
    suspend fun getLineTextPiece(lineId: Long, from: Int, count: Int): String?

    @Query("SELECT id, noteId, '' AS text, isChecklist, isChecked, lineOrder, lineType FROM note_lines WHERE id = :lineId")
    suspend fun getLineWithoutText(lineId: Long): NoteLineEntity?

    @Query("UPDATE note_lines SET lineOrder = lineOrder + :by WHERE noteId = :noteId AND lineOrder > :after")
    suspend fun shiftLinesAfter(noteId: Long, after: Int, by: Int)

    @Transaction
    suspend fun replaceLineWithParts(line: NoteLineEntity, texts: List<String>) {
        shiftLinesAfter(line.noteId, line.lineOrder, texts.size - 1)
        updateLine(line.copy(text = texts.first()))
        insertLines(
            texts.drop(1).mapIndexed { index, text ->
                line.copy(id = 0L, text = text, lineOrder = line.lineOrder + 1 + index)
            }
        )
    }

    @Transaction
    suspend fun saveNoteWithLines(
        noteId: Long,
        encryptedTitle: String,
        colorHex: String,
        updatedAt: Long,
        lines: List<NoteLineEntity>,
        stored: List<NoteLineEntity>
    ): List<Long> {
        val updatedRows = updateNoteContent(noteId, encryptedTitle, colorHex, updatedAt)
        if (updatedRows == 0) return emptyList()

        val existing = stored.associateBy { it.id }
        val kept = lines.mapNotNullTo(HashSet()) { line -> line.id.takeIf { it in existing } }
        existing.keys.filterNot { it in kept }.chunked(500).forEach { deleteLinesByIds(it) }

        val resultIds = ArrayList<Long>(lines.size)
        val toInsert = mutableListOf<Pair<Int, NoteLineEntity>>()
        val written = HashSet<Long>()
        lines.forEachIndexed { index, line ->
            val normalized = line.copy(noteId = noteId, lineOrder = index)
            val before = existing[normalized.id]
            if (before != null && written.add(normalized.id)) {
                if (before != normalized) updateLine(normalized)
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

data class OversizedLine(
    val id: Long,
    val noteId: Long,
    val length: Int
)
