// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.net.Uri
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import xyz.liecosys.papertabs.data.AppStorage

object DamagedNotes {
    private const val KEY_FOUND = "notes_file_damaged"
    private const val KEY_RESTORE = "restore_after_damage"
    private const val FOLDER = "damaged_notes"

    private val found = MutableStateFlow(false)
    val isFound: StateFlow<Boolean> = found.asStateFlow()

    private fun prefs(context: Context) = AppStorage.settings(context)

    private fun folder(context: Context) = File(context.filesDir, FOLDER)

    private fun files(context: Context): List<File> = context.getDatabasePath(AppStorage.DATABASE_NAME).let { file ->
        listOf(file, File(file.path + "-wal"), File(file.path + "-shm"), File(file.path + "-journal")).filter { it.isFile }
    }

    internal fun wasFound(context: Context) {
        found.value = true
        prefs(context).edit().putBoolean(KEY_FOUND, true).commit()
    }

    internal fun refuseIfFound() {
        if (found.value) throw SQLiteDatabaseCorruptException("The file with the notes is damaged.")
    }

    fun isStillDamaged(context: Context, database: PaperTabsDatabase): Boolean {
        if (!found.value && !prefs(context).getBoolean(KEY_FOUND, false)) return false
        found.value = false
        val isFine = runCatching { database.isWhole() }.getOrDefault(false)
        if (isFine) prefs(context).edit().remove(KEY_FOUND).commit() else wasFound(context)
        return !isFine
    }

    fun isSetAside(context: Context): Boolean = folder(context).isDirectory

    fun setAside(context: Context, database: PaperTabsDatabase) {
        runCatching { database.openHelper.close() }
        val place = File(folder(context), System.currentTimeMillis().toString())
        if (!place.isDirectory && !place.mkdirs()) throw IOException("No room to set the damaged file aside.")
        files(context).sortedBy { it.name.length }.forEach {
            if (!it.renameTo(File(place, it.name))) throw IOException("The damaged file could not be moved.")
        }
        prefs(context).edit().remove(KEY_FOUND).putBoolean(KEY_RESTORE, true).commit()
    }

    fun takesRestore(context: Context): Boolean = prefs(context).getBoolean(KEY_RESTORE, false).also {
        if (it) prefs(context).edit().remove(KEY_RESTORE).commit()
    }

    fun save(context: Context, to: Uri) {
        val out = context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("no stream")
        ZipOutputStream(out.buffered()).use { zip ->
            files(context).forEach { file ->
                zip.putNextEntry(ZipEntry(file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun forgetSetAside(context: Context) {
        folder(context).deleteRecursively()
    }

    internal fun forget() {
        found.value = false
    }
}

internal class KeepsDamagedFile(
    private val context: Context,
    private val inner: SupportSQLiteOpenHelper.Callback
) : SupportSQLiteOpenHelper.Callback(inner.version) {
    override fun onConfigure(db: SupportSQLiteDatabase) = inner.onConfigure(db)
    override fun onCreate(db: SupportSQLiteDatabase) = inner.onCreate(db)
    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = inner.onUpgrade(db, oldVersion, newVersion)
    override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = inner.onDowngrade(db, oldVersion, newVersion)
    override fun onOpen(db: SupportSQLiteDatabase) = inner.onOpen(db)

    override fun onCorruption(db: SupportSQLiteDatabase) {
        DamagedNotes.wasFound(context)
        runCatching { db.close() }
    }
}
