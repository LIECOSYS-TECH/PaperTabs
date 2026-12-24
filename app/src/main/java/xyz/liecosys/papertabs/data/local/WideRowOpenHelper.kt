// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import android.database.AbstractWindowedCursor
import android.database.Cursor
import android.database.CursorWindow
import android.os.CancellationSignal
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory

object WideRows {
    @Volatile
    var windowBytes = 0L

    fun apply(cursor: Cursor): Cursor {
        val bytes = windowBytes
        if (bytes > 0L && cursor is AbstractWindowedCursor) cursor.window = CursorWindow("papertabs", bytes)
        return cursor
    }
}

class WideRowOpenHelperFactory : SupportSQLiteOpenHelper.Factory {
    private val framework = FrameworkSQLiteOpenHelperFactory()

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
        WideRowOpenHelper(framework.create(configuration))
}

private class WideRowOpenHelper(
    private val helper: SupportSQLiteOpenHelper
) : SupportSQLiteOpenHelper by helper {
    override val writableDatabase: SupportSQLiteDatabase get() = WideRowDatabase(helper.writableDatabase)
    override val readableDatabase: SupportSQLiteDatabase get() = WideRowDatabase(helper.readableDatabase)
}

private class WideRowDatabase(
    private val db: SupportSQLiteDatabase
) : SupportSQLiteDatabase by db {
    override fun query(query: String): Cursor = WideRows.apply(db.query(query))
    override fun query(query: String, bindArgs: Array<out Any?>): Cursor = WideRows.apply(db.query(query, bindArgs))
    override fun query(query: SupportSQLiteQuery): Cursor = WideRows.apply(db.query(query))
    override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor =
        WideRows.apply(db.query(query, cancellationSignal))
}
