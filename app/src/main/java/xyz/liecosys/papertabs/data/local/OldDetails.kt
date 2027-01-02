// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import android.content.Context
import android.database.Cursor
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.security.NoteCryptoVault

private const val FIRST_SEALED_VERSION = 5
private const val VERSION_PLACE = 60L

internal object SealDetails : Migration(4, FIRST_SEALED_VERSION) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
        db.execSQL("CREATE TABLE old_notes AS SELECT * FROM notes")
        db.execSQL("CREATE TABLE old_lines AS SELECT id, noteId, isChecklist, isChecked, lineOrder, lineType FROM note_lines")
        db.execSQL("CREATE TABLE old_folders AS SELECT id, parentId, sortOrder, createdAt FROM folders")
        db.execSQL("CREATE INDEX old_lines_note ON old_lines (noteId)")
        db.rebuild("notes", "`title` TEXT NOT NULL, `meta` TEXT NOT NULL, `uuid` TEXT", "id, title, '', uuid")
        db.rebuild(
            "note_lines",
            "`noteId` INTEGER NOT NULL, `text` TEXT NOT NULL, `uuid` TEXT," +
                " FOREIGN KEY(`noteId`) REFERENCES `notes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
            "id, noteId, text, uuid"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_lines_noteId` ON `note_lines` (`noteId`)")
        db.rebuild("folders", "`name` TEXT NOT NULL, `meta` TEXT NOT NULL, `uuid` TEXT", "id, name, '', uuid")
    }

    private fun SupportSQLiteDatabase.rebuild(table: String, columns: String, values: String) {
        val last = query("SELECT seq FROM sqlite_sequence WHERE name = '$table'").use { if (it.moveToFirst()) it.getLong(0) else null }
        execSQL("CREATE TABLE `new_$table` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, $columns)")
        execSQL("INSERT INTO `new_$table` SELECT $values FROM `$table`")
        execSQL("DROP TABLE `$table`")
        execSQL("ALTER TABLE `new_$table` RENAME TO `$table`")
        if (last != null) {
            execSQL("DELETE FROM sqlite_sequence WHERE name = '$table'")
            execSQL("INSERT INTO sqlite_sequence(name, seq) VALUES('$table', $last)")
        }
    }
}

internal object OldDetails {
    private const val SAFE_COPY = "before_sealed_details"

    @Volatile
    private var wereSealedNow = false

    suspend fun seal(database: PaperTabsDatabase, vault: NoteCryptoVault) {
        if (database.hasSealedDetails) return
        val db = database.openHelper.writableDatabase
        if (!db.hasOldDetails()) {
            if (!db.inTransaction()) database.hasSealedDetails = true
            return
        }
        database.withTransaction {
            val inside = database.openHelper.writableDatabase
            if (!inside.hasOldDetails()) return@withTransaction
            inside.sealNotes(vault)
            inside.sealFolders(vault)
            listOf("old_lines", "old_notes", "old_folders").forEach { inside.execSQL("DROP TABLE $it") }
        }
        wereSealedNow = true
        if (!database.openHelper.writableDatabase.inTransaction()) runCatching { database.emptyTheLog() }
    }

    private fun SupportSQLiteDatabase.hasOldDetails(): Boolean =
        query("SELECT EXISTS(SELECT 1 FROM sqlite_master WHERE name = 'old_notes')").use { it.moveToFirst() && it.getInt(0) == 1 }

    private fun SupportSQLiteDatabase.sealNotes(vault: NoteCryptoVault) {
        query("SELECT * FROM old_notes").use { old ->
            while (old.moveToNext()) {
                val id = old.number("id")!!
                val note = NoteEntity(
                    colorHex = old.text("colorHex")!!,
                    sortOrder = old.number("sortOrder")!!.toInt(),
                    isPinned = old.number("isPinned") == 1L,
                    isLocked = old.number("isLocked") == 1L,
                    folderId = old.number("folderId"),
                    deletedAt = old.number("deletedAt"),
                    reminderAt = old.number("reminderAt"),
                    reminderRepeat = old.text("reminderRepeat"),
                    destructAt = old.number("destructAt"),
                    destructNotifyMinutes = old.number("destructNotifyMinutes")?.toInt(),
                    createdAt = old.number("createdAt")!!,
                    updatedAt = old.number("updatedAt")!!,
                    reminderShownAt = old.number("reminderShownAt"),
                    snoozeUntil = old.number("snoozeUntil"),
                    reminderLocalTime = old.text("reminderLocalTime"),
                    reminderZone = old.text("reminderZone"),
                    trashedFolderName = old.text("trashedFolderName"),
                    placedAt = old.number("placedAt"),
                    uuid = null
                )
                val details = NoteDetails(note, linesOf(id))
                val meta = vault.sealNote(id, note, details.lines)
                check(vault.openNote(id, meta) == details) { "A note's details did not survive the change." }
                execSQL("UPDATE notes SET meta = ? WHERE id = ?", arrayOf<Any>(meta, id))
            }
        }
    }

    private fun SupportSQLiteDatabase.linesOf(noteId: Long): List<LineDetail> =
        query("SELECT * FROM old_lines WHERE noteId = $noteId ORDER BY lineOrder, id").use { old ->
            buildList {
                while (old.moveToNext()) {
                    val type = old.text("lineType").takeIf { it in DetailCodec.types } ?: NoteLineEntity.TYPE_TEXT
                    add(LineDetail(old.number("id")!!, type, old.number("isChecklist") == 1L, old.number("isChecked") == 1L))
                }
            }
        }

    private fun SupportSQLiteDatabase.sealFolders(vault: NoteCryptoVault) {
        query("SELECT * FROM old_folders").use { old ->
            while (old.moveToNext()) {
                val id = old.number("id")!!
                val folder = FolderEntity(
                    name = "",
                    parentId = old.number("parentId"),
                    sortOrder = old.number("sortOrder")!!.toInt(),
                    createdAt = old.number("createdAt")!!
                )
                val meta = vault.sealFolder(id, folder)
                check(vault.openFolder(id, meta) == folder) { "A folder's details did not survive the change." }
                execSQL("UPDATE folders SET meta = ? WHERE id = ?", arrayOf<Any>(meta, id))
            }
        }
    }

    private fun Cursor.number(name: String): Long? = getColumnIndexOrThrow(name).let { if (isNull(it)) null else getLong(it) }

    private fun Cursor.text(name: String): String? = getColumnIndexOrThrow(name).let { if (isNull(it)) null else getString(it) }

    private fun copyPlace(context: Context) = File(context.filesDir, SAFE_COPY)

    fun copyBeforeTheChange(context: Context) {
        val file = context.getDatabasePath(AppStorage.DATABASE_NAME)
        val place = copyPlace(context)
        if (!file.isFile || place.exists() || versionOf(file) !in 1 until FIRST_SEALED_VERSION) return
        val draft = File(context.filesDir, "$SAFE_COPY.new").apply { deleteRecursively() }
        if (!draft.mkdirs()) throw IOException("No room for the safety copy.")
        listOf(file, File(file.path + "-wal")).filter { it.isFile }.forEach { it.copyTo(File(draft, it.name)) }
        if (!draft.renameTo(place)) throw IOException("The safety copy could not be finished.")
    }

    private fun versionOf(file: File): Int = RandomAccessFile(file, "r").use {
        if (it.length() < VERSION_PLACE + 4) return 0
        it.seek(VERSION_PLACE)
        it.readInt()
    }

    fun forgetCopy(context: Context, evenNow: Boolean = false) {
        if (evenNow || !wereSealedNow) copyPlace(context).deleteRecursively()
    }
}
