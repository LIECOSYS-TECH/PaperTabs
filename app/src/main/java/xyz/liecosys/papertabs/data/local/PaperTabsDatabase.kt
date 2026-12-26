// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import xyz.liecosys.papertabs.data.AppStorage

@Database(
    entities = [
        NoteEntity::class,
        NoteLineEntity::class,
        FolderEntity::class,
        VaultCanaryEntity::class,
        QuickCaptureDraftEntity::class
    ],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
    exportSchema = true
)
abstract class PaperTabsDatabase : RoomDatabase() {

    abstract fun noteDao(): NoteDao

    fun holdsEncryptedNotes(): Boolean = exists(
        "SELECT EXISTS(SELECT 1 FROM vault_canary)" +
            " OR EXISTS(SELECT 1 FROM note_lines WHERE text LIKE 'PTV3:%' OR text LIKE 'PTL1:%')" +
            " OR EXISTS(SELECT 1 FROM notes WHERE title LIKE 'PTV3:%')" +
            " OR EXISTS(SELECT 1 FROM folders WHERE name LIKE 'PTV3:%')"
    )

    fun holdsLockedLines(): Boolean = exists(
        "SELECT EXISTS(SELECT 1 FROM note_lines WHERE text LIKE 'PTL1:%')"
    )

    fun emptyTheLog() {
        openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    }

    private fun exists(sql: String): Boolean =
        openHelper.readableDatabase.query(sql).use { it.moveToFirst() && it.getInt(0) == 1 }

    companion object {
        @Volatile
        private var INSTANCE: PaperTabsDatabase? = null

        fun getInstance(context: Context): PaperTabsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PaperTabsDatabase::class.java,
                    AppStorage.DATABASE_NAME
                )
                    .openHelperFactory(WideRowOpenHelperFactory())
                    .addCallback(NewIdsAfterWipe)
                    .addCallback(EraseWhatIsDeleted)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

private object EraseWhatIsDeleted : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        db.beginTransaction()
        try {
            db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}

private object NewIdsAfterWipe : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO sqlite_sequence(name, seq) VALUES('notes', ${System.currentTimeMillis() / 1_000})")
    }
}
