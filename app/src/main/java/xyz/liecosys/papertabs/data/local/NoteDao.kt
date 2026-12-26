// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import xyz.liecosys.papertabs.ui.editor.sortCheckedWithinBlocks
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.util.UUID

private const val RANDOM_UUID = "lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2)" +
    " || '-' || substr('89ab', 1 + (random() & 3), 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6)))"

internal fun newUuid(): String = UUID.randomUUID().toString()

internal fun knownUuid(raw: String): String? =
    raw.lowercase().takeIf { it.length == 36 && runCatching { UUID.fromString(it).toString() == it }.getOrDefault(false) }

data class BoxCount(val noteId: Long, val total: Int, val ticked: Int)

data class NoteTitle(val id: Long, val title: String)

data class NotePlace(val id: Long, val sortOrder: Int)

data class EditPlace(val id: Long, val place: Long)

@Dao
interface NoteDao {

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    fun observeAllNotesWithLines(): Flow<List<NoteWithLines>>

    @Transaction
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND (destructAt IS NULL OR destructAt > :nowMs) ORDER BY isPinned DESC, sortOrder ASC, updatedAt DESC")
    suspend fun getAllNotesWithLinesOnce(nowMs: Long = System.currentTimeMillis()): List<NoteWithLines>

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND isLocked = 0 AND (destructAt IS NULL OR destructAt > :nowMs) ORDER BY isPinned DESC, CASE WHEN :byEdit AND isPinned = 0 THEN 0 ELSE sortOrder END ASC, CASE WHEN :byEdit THEN COALESCE(placedAt, updatedAt) ELSE updatedAt END DESC LIMIT :limit")
    suspend fun getFirstOpenNotes(limit: Int, byEdit: Boolean, nowMs: Long = System.currentTimeMillis()): List<NoteEntity>

    @Query("SELECT COUNT(*) FROM notes WHERE deletedAt IS NULL AND isLocked = 0 AND (destructAt IS NULL OR destructAt > :nowMs)")
    suspend fun countOpenNotes(nowMs: Long = System.currentTimeMillis()): Int

    @Query("SELECT id, noteId, text, isChecklist, isChecked, lineOrder, lineType, uuid FROM (SELECT *, ROW_NUMBER() OVER (PARTITION BY noteId ORDER BY lineOrder) AS place FROM note_lines WHERE noteId IN (:noteIds) AND text != '') WHERE place <= 3 ORDER BY noteId, lineOrder")
    suspend fun getFirstLines(noteIds: List<Long>): List<NoteLineEntity>

    @Query("SELECT noteId, COUNT(*) AS total, SUM(isChecked) AS ticked FROM note_lines WHERE isChecklist = 1 AND text != '' AND noteId IN (:noteIds) GROUP BY noteId")
    suspend fun countBoxes(noteIds: List<Long>): List<BoxCount>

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

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND (reminderAt IS NOT NULL OR snoozeUntil IS NOT NULL)")
    suspend fun getNotesWithReminder(): List<NoteEntity>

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

    @Query("SELECT COALESCE(MIN(sortOrder), 1) - 1 FROM notes")
    suspend fun getFirstSortOrder(): Int

    @Query("UPDATE notes SET sortOrder = sortOrder + 1 WHERE sortOrder > :sortOrder")
    suspend fun makeRoomAfter(sortOrder: Int)

    @Query("DELETE FROM notes WHERE title = '' AND reminderAt IS NULL AND destructAt IS NULL AND createdAt < :beforeMs AND updatedAt < :beforeMs AND NOT EXISTS (SELECT 1 FROM note_lines WHERE noteId = notes.id AND text != '')")
    suspend fun deleteBlankNotes(beforeMs: Long): Int

    @Query("UPDATE notes SET folderId = NULL WHERE folderId IS NOT NULL AND folderId NOT IN (SELECT id FROM folders)")
    suspend fun forgetMissingFolders()

    @Query("SELECT id, folderId FROM notes WHERE folderId IN (:folderIds)")
    suspend fun getNotesInFolders(folderIds: List<Long>): List<NoteInFolder>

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
        getNoteIdsWithoutUuid().forEach { setUuid(it, newUuid()) }
        fillLineUuids()
        fillFolderUuids()
    }

    @Query("UPDATE note_lines SET uuid = $RANDOM_UUID WHERE uuid IS NULL")
    suspend fun fillLineUuids()

    @Query("UPDATE folders SET uuid = $RANDOM_UUID WHERE uuid IS NULL")
    suspend fun fillFolderUuids()

    @Query("SELECT uuid FROM notes WHERE uuid IN (:uuids)")
    suspend fun getNoteUuidsAmong(uuids: List<String>): List<String>

    @Query("SELECT uuid FROM note_lines WHERE uuid IN (:uuids)")
    suspend fun getLineUuidsAmong(uuids: List<String>): List<String>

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

    @Query("UPDATE notes SET title = :title, colorHex = :colorHex, placedAt = CASE WHEN updatedAt = :updatedAt THEN placedAt END, updatedAt = :updatedAt WHERE id = :noteId AND deletedAt IS NULL")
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

    @Query("UPDATE notes SET reminderAt = :reminderAt, reminderRepeat = :repeat, reminderLocalTime = :localTime, reminderZone = :zone, reminderShownAt = :shownAt, snoozeUntil = :snoozeUntil WHERE id = :noteId")
    suspend fun setReminder(
        noteId: Long,
        reminderAt: Long?,
        repeat: String?,
        localTime: String?,
        zone: String?,
        shownAt: Long? = null,
        snoozeUntil: Long? = null
    )

    @Query("UPDATE notes SET reminderAt = :reminderAt WHERE id = :noteId")
    suspend fun setReminderMoment(noteId: Long, reminderAt: Long)

    @Query("UPDATE notes SET reminderAt = :reminderAt, reminderLocalTime = :localTime, reminderZone = :zone WHERE id = :noteId")
    suspend fun moveReminder(noteId: Long, reminderAt: Long, localTime: String, zone: String)

    @Query("UPDATE notes SET reminderShownAt = :shownAt WHERE id = :noteId")
    suspend fun setReminderShown(noteId: Long, shownAt: Long)

    @Query("UPDATE notes SET snoozeUntil = :snoozeUntil, reminderShownAt = :shownAt WHERE id = :noteId")
    suspend fun setSnooze(noteId: Long, snoozeUntil: Long?, shownAt: Long?)

    @Query("UPDATE notes SET destructAt = :destructAt, destructNotifyMinutes = :notifyMinutes WHERE id = :noteId")
    suspend fun setDestruct(noteId: Long, destructAt: Long?, notifyMinutes: Int?)

    @Query("UPDATE notes SET isPinned = :isPinned WHERE id IN (:noteIds)")
    suspend fun bulkSetPinned(noteIds: List<Long>, isPinned: Boolean)

    @Query("UPDATE notes SET colorHex = :colorHex WHERE id IN (:noteIds)")
    suspend fun bulkUpdateColor(noteIds: List<Long>, colorHex: String)

    @Query("UPDATE notes SET deletedAt = :deletedAt WHERE id IN (:noteIds)")
    suspend fun bulkSoftDelete(noteIds: List<Long>, deletedAt: Long)

    @Query("UPDATE notes SET deletedAt = :deletedAt WHERE id = :noteId")
    suspend fun softDeleteNoteById(noteId: Long, deletedAt: Long)

    @Query("UPDATE notes SET deletedAt = NULL, trashedFolderName = NULL WHERE id = :noteId")
    suspend fun restoreFromTrash(noteId: Long)

    @Query("UPDATE notes SET trashedFolderName = :encryptedName WHERE id = :noteId")
    suspend fun setTrashedFolderName(noteId: Long, encryptedName: String?)

    @Query("SELECT id FROM notes WHERE deletedAt IS NOT NULL AND id IN (:noteIds)")
    suspend fun getTrashedAmong(noteIds: List<Long>): List<Long>

    @Query("DELETE FROM notes WHERE id = :noteId")
    suspend fun permanentlyDeleteById(noteId: Long)

    @Query("SELECT id FROM notes WHERE deletedAt IS NOT NULL AND deletedAt < :beforeMs")
    suspend fun getTrashedIds(beforeMs: Long = Long.MAX_VALUE): List<Long>

    @Query("DELETE FROM notes WHERE id IN (:noteIds) AND deletedAt IS NOT NULL")
    suspend fun deleteTrashed(noteIds: List<Long>)

    @Query("UPDATE note_lines SET isChecked = :isChecked WHERE id = :lineId AND noteId = :noteId AND isChecked != :isChecked AND noteId IN (SELECT id FROM notes WHERE id = :noteId AND isLocked = 0 AND deletedAt IS NULL)")
    suspend fun setLineChecked(noteId: Long, lineId: Long, isChecked: Boolean): Int

    @Query("UPDATE note_lines SET lineOrder = :lineOrder WHERE id = :lineId")
    suspend fun setLineOrder(lineId: Long, lineOrder: Int)

    @Query("SELECT id, title FROM notes WHERE deletedAt IS NULL")
    suspend fun getTitles(): List<NoteTitle>

    @Query("SELECT id, COALESCE(placedAt, updatedAt) AS place FROM notes WHERE id IN (:noteIds)")
    suspend fun getEditPlaces(noteIds: List<Long>): List<EditPlace>

    @Query("UPDATE notes SET placedAt = :placedAt WHERE id = :noteId")
    suspend fun setPlacedAt(noteId: Long, placedAt: Long)

    @Query("SELECT id, sortOrder FROM notes WHERE id IN (:noteIds)")
    suspend fun getSortOrders(noteIds: List<Long>): List<NotePlace>

    @Query("SELECT updatedAt FROM notes WHERE id = :noteId")
    suspend fun getUpdatedAt(noteId: Long): Long?

    @Query("UPDATE notes SET updatedAt = :updatedAt, placedAt = NULL WHERE id = :noteId")
    suspend fun touchNoteUpdated(noteId: Long, updatedAt: Long)

    @Transaction
    suspend fun setWidgetLineChecked(noteId: Long, lineId: Long, isChecked: Boolean, sorts: Boolean, updatedAt: Long): Boolean {
        if (setLineChecked(noteId, lineId, isChecked) == 0) return false
        if (sorts) {
            sortCheckedWithinBlocks(getLinesForNote(noteId), { it.isChecklist }, { it.isChecked }).forEachIndexed { index, line ->
                if (line.lineOrder != index) setLineOrder(line.id, index)
            }
        }
        touchNoteUpdated(noteId, updatedAt)
        return true
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLineRows(lines: List<NoteLineEntity>): List<Long>

    suspend fun insertLines(lines: List<NoteLineEntity>): List<Long> =
        insertLineRows(lines.map { if (it.uuid == null) it.copy(uuid = newUuid()) else it })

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

    @Query("SELECT * FROM note_lines WHERE noteId = :noteId ORDER BY lineOrder, id")
    suspend fun getLinesForNote(noteId: Long): List<NoteLineEntity>

    @Query("SELECT title FROM notes WHERE id = :noteId")
    suspend fun getNoteTitle(noteId: Long): String?

    @Query("SELECT id, noteId, length(text) AS length FROM note_lines WHERE length(text) > :maxLength")
    suspend fun getOversizedLines(maxLength: Int): List<OversizedLine>

    @Query("SELECT substr(text, :from, :count) FROM note_lines WHERE id = :lineId")
    suspend fun getLineTextPiece(lineId: Long, from: Int, count: Int): String?

    @Query("SELECT id, noteId, '' AS text, isChecklist, isChecked, lineOrder, lineType, uuid FROM note_lines WHERE id = :lineId")
    suspend fun getLineWithoutText(lineId: Long): NoteLineEntity?

    @Query("UPDATE note_lines SET lineOrder = lineOrder + :by WHERE noteId = :noteId AND lineOrder > :after")
    suspend fun shiftLinesAfter(noteId: Long, after: Int, by: Int)

    @Transaction
    suspend fun replaceLineWithParts(line: NoteLineEntity, texts: List<String>) {
        shiftLinesAfter(line.noteId, line.lineOrder, texts.size - 1)
        updateLine(line.copy(text = texts.first()))
        insertLines(
            texts.drop(1).mapIndexed { index, text ->
                line.copy(id = 0L, text = text, lineOrder = line.lineOrder + 1 + index, uuid = null)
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
        val usedUuids = kept.mapNotNullTo(HashSet()) { existing.getValue(it).uuid }
        fun freeUuid(wanted: String?) = wanted?.takeIf(usedUuids::add) ?: newUuid()
        lines.forEachIndexed { index, line ->
            val before = existing[line.id]
            val isSameRow = before != null && line.id !in written
            val uuid = if (isSameRow) before.uuid ?: freeUuid(line.uuid) else freeUuid(line.uuid)
            val normalized = line.copy(noteId = noteId, lineOrder = index, uuid = uuid)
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

    @Query("SELECT * FROM quick_capture_draft WHERE id != :exceptId ORDER BY savedAt DESC, id DESC LIMIT 1")
    suspend fun getLatestDraft(exceptId: Int): QuickCaptureDraftEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM quick_capture_draft WHERE id != :exceptId)")
    suspend fun hasDraft(exceptId: Int): Boolean

    @Query("SELECT COALESCE(MAX(id), 0) + 1 FROM quick_capture_draft")
    suspend fun getNextDraftId(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDraft(draft: QuickCaptureDraftEntity)

    @Query("DELETE FROM quick_capture_draft WHERE id = :draftId")
    suspend fun deleteDraft(draftId: Int)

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

    @Query("UPDATE folders SET sortOrder = :sortOrder WHERE id = :folderId")
    suspend fun setFolderOrder(folderId: Long, sortOrder: Int)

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

    @Query("UPDATE notes SET folderId = :folderId WHERE folderId IS NULL AND id IN (:noteIds)")
    suspend fun fileUnfiled(noteIds: List<Long>, folderId: Long)
}

data class NoteInFolder(
    val id: Long,
    val folderId: Long
)

data class OversizedLine(
    val id: Long,
    val noteId: Long,
    val length: Int
)
