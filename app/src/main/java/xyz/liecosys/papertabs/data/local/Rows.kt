// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

private const val RANDOM_UUID =
    "lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2)" +
    " || '-' || substr('89ab', 1 + (random() & 3), 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6)))"

@Entity(tableName = "notes")
data class NoteRow(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val meta: String,
    val uuid: String?
)

@Entity(
    tableName = "note_lines",
    foreignKeys = [ForeignKey(entity = NoteRow::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["noteId"])]
)
data class LineRow(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val noteId: Long,
    val text: String,
    val uuid: String?
)

@Entity(tableName = "folders")
data class FolderRow(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val meta: String,
    val uuid: String?
)

data class LinePlace(val id: Long, val noteId: Long)

@Dao
interface RowDao {
    @Query("SELECT * FROM notes")
    suspend fun allNotes(): List<NoteRow>

    @Query("SELECT * FROM notes WHERE id IN (:ids)")
    suspend fun notes(ids: List<Long>): List<NoteRow>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun note(id: Long): NoteRow?

    @Query("SELECT id FROM notes")
    suspend fun noteIds(): List<Long>

    @Query("SELECT title FROM notes WHERE id = :id")
    suspend fun title(id: Long): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteRow): Long

    @Query("UPDATE notes SET meta = :meta WHERE id = :id")
    suspend fun setMeta(id: Long, meta: String)

    @Query("UPDATE notes SET title = :title, meta = :meta WHERE id = :id")
    suspend fun setContent(id: Long, title: String, meta: String)

    @Query("DELETE FROM notes WHERE id IN (:ids)")
    suspend fun deleteNotes(ids: List<Long>): Int

    @Query("SELECT uuid FROM notes WHERE uuid IN (:uuids)")
    suspend fun noteUuidsAmong(uuids: List<String>): List<String>

    @Query("SELECT uuid FROM note_lines WHERE uuid IN (:uuids)")
    suspend fun lineUuidsAmong(uuids: List<String>): List<String>

    @Query("UPDATE notes SET uuid = $RANDOM_UUID WHERE uuid IS NULL")
    suspend fun fillNoteUuids()

    @Query("UPDATE note_lines SET uuid = $RANDOM_UUID WHERE uuid IS NULL")
    suspend fun fillLineUuids()

    @Query("UPDATE folders SET uuid = $RANDOM_UUID WHERE uuid IS NULL")
    suspend fun fillFolderUuids()

    @Query("SELECT substr(text, 7, 32) FROM note_lines WHERE text LIKE 'PTPIC:%'")
    suspend fun pictureBlobs(): List<String>

    @Query("SELECT substr(text, 7, 32) FROM note_lines WHERE noteId IN (:noteIds) AND text LIKE 'PTPIC:%'")
    suspend fun pictureBlobsOf(noteIds: List<Long>): List<String>

    @Query("SELECT * FROM note_lines WHERE noteId = :noteId ORDER BY id")
    suspend fun lines(noteId: Long): List<LineRow>

    @Query("SELECT * FROM note_lines WHERE noteId IN (:noteIds)")
    suspend fun linesOf(noteIds: List<Long>): List<LineRow>

    @Query("SELECT * FROM note_lines")
    suspend fun allLines(): List<LineRow>

    @Query("SELECT * FROM note_lines WHERE id IN (:ids)")
    suspend fun linesByIds(ids: List<Long>): List<LineRow>

    @Query("SELECT id, noteId FROM note_lines WHERE text != '' AND noteId IN (:noteIds)")
    suspend fun writtenLines(noteIds: List<Long>): List<LinePlace>

    @Query("SELECT EXISTS(SELECT 1 FROM note_lines WHERE noteId = :noteId AND (text LIKE 'PTL1:%' OR text LIKE 'PTPIC:%:PTL1:%'))")
    suspend fun hasWrappedLines(noteId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLines(lines: List<LineRow>): List<Long>

    @Query("UPDATE note_lines SET text = :text, uuid = :uuid WHERE id = :id")
    suspend fun setLine(id: Long, text: String, uuid: String?)

    @Query("DELETE FROM note_lines WHERE id IN (:ids)")
    suspend fun deleteLines(ids: List<Long>)

    @Query("SELECT id, noteId, length(text) AS length FROM note_lines WHERE length(text) > :maxLength")
    suspend fun oversizedLines(maxLength: Int): List<OversizedLine>

    @Query("SELECT substr(text, :from, :count) FROM note_lines WHERE id = :lineId")
    suspend fun linePiece(lineId: Long, from: Int, count: Int): String?

    @Query("SELECT id, noteId, '' AS text, uuid FROM note_lines WHERE id = :lineId")
    suspend fun lineWithoutText(lineId: Long): LineRow?

    @Query("SELECT * FROM folders")
    suspend fun folders(): List<FolderRow>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun folder(id: Long): FolderRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: FolderRow): Long

    @Query("UPDATE folders SET name = :name WHERE id = :id")
    suspend fun setFolderName(id: Long, name: String)

    @Query("UPDATE folders SET meta = :meta WHERE id = :id")
    suspend fun setFolderMeta(id: Long, meta: String)

    @Query("DELETE FROM folders WHERE id IN (:ids)")
    suspend fun deleteFolders(ids: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCanary(canary: VaultCanaryEntity)

    @Query("SELECT canary FROM vault_canary LIMIT 1")
    suspend fun canary(): String?

    @Query("SELECT * FROM quick_capture_draft WHERE id != :exceptId ORDER BY savedAt DESC, id DESC LIMIT 1")
    suspend fun latestDraft(exceptId: Int): QuickCaptureDraftEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM quick_capture_draft WHERE id != :exceptId)")
    suspend fun hasDraft(exceptId: Int): Boolean

    @Query("SELECT COALESCE(MAX(id), 0) + 1 FROM quick_capture_draft")
    suspend fun nextDraftId(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDraft(draft: QuickCaptureDraftEntity)

    @Query("DELETE FROM quick_capture_draft WHERE id = :draftId")
    suspend fun deleteDraft(draftId: Int)
}
