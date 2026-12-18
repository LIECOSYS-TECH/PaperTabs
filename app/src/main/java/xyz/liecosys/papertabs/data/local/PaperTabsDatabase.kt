// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import xyz.liecosys.papertabs.data.AppStorage

@Database(
    entities = [NoteEntity::class, NoteLineEntity::class, FolderEntity::class],
    version = 1,
    exportSchema = true
)
abstract class PaperTabsDatabase : RoomDatabase() {

    abstract fun noteDao(): NoteDao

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
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
