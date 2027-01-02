// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.security.NoteCryptoVault

@Database(
    entities = [
        NoteRow::class,
        LineRow::class,
        FolderRow::class,
        VaultCanaryEntity::class,
        QuickCaptureDraftEntity::class
    ],
    version = 5,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
    exportSchema = true
)
abstract class PaperTabsDatabase : RoomDatabase() {

    abstract fun rowDao(): RowDao

    @Volatile
    internal var hasSealedDetails = false

    private lateinit var context: Context

    private val sealedDao by lazy { SealedNoteDao(this) { NoteCryptoVault.getInstance(context) } }

    fun noteDao(): NoteDao = sealedDao

    suspend fun sealOldDetails() = OldDetails.seal(this, NoteCryptoVault.getInstance(context))

    fun holdsEncryptedNotes(): Boolean = exists(
        "SELECT EXISTS(SELECT 1 FROM vault_canary)" +
            " OR EXISTS(SELECT 1 FROM note_lines WHERE text LIKE 'PTV3:%' OR text LIKE 'PTL1:%' OR text LIKE 'PTPIC:%')" +
            " OR EXISTS(SELECT 1 FROM notes WHERE title LIKE 'PTV3:%' OR meta LIKE 'PTV3:%')" +
            " OR EXISTS(SELECT 1 FROM folders WHERE name LIKE 'PTV3:%' OR meta LIKE 'PTV3:%')"
    )

    fun holdsLockedLines(): Boolean = exists(
        "SELECT EXISTS(SELECT 1 FROM note_lines WHERE text LIKE 'PTL1:%' OR text LIKE 'PTPIC:%:PTL1:%')"
    )

    fun emptyTheLog() {
        openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    }

    fun isWhole(): Boolean = openHelper.readableDatabase.query("PRAGMA quick_check(1)").use { it.moveToFirst() && it.getString(0) == "ok" }

    private fun exists(sql: String): Boolean =
        openHelper.readableDatabase.query(sql).use { it.moveToFirst() && it.getInt(0) == 1 }

    companion object {
        @Volatile
        private var INSTANCE: PaperTabsDatabase? = null

        fun getInstance(context: Context): PaperTabsDatabase {
            return INSTANCE ?: synchronized(this) { INSTANCE ?: open(context.applicationContext).also { INSTANCE = it } }
        }

        private fun open(context: Context): PaperTabsDatabase {
            OldDetails.copyBeforeTheChange(context)
            return Room.databaseBuilder(context, PaperTabsDatabase::class.java, AppStorage.DATABASE_NAME)
                .openHelperFactory(WideRowOpenHelperFactory())
                .addMigrations(SealDetails)
                .addCallback(NewIdsAfterWipe)
                .addCallback(EraseWhatIsDeleted)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
                .also { it.context = context }
        }
    }
}

private object EraseWhatIsDeleted : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        db.execSQL("PRAGMA synchronous = FULL")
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
