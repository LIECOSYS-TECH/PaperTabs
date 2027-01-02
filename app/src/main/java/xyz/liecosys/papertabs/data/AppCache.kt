// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import android.content.Context
import java.io.File

internal object AppCache {
    fun folders(context: Context): List<File> {
        val beforeUnlock = context.createDeviceProtectedStorageContext()
        return listOf(context.cacheDir, context.codeCacheDir, beforeUnlock.cacheDir, beforeUnlock.codeCacheDir) +
            context.externalCacheDirs.filterNotNull()
    }

    fun clear(context: Context): Cleared {
        val inside = folders(context).flatMap { it.listFiles().orEmpty().toList() }
        val before = inside.sumOf(::sizeOf)
        val isDone = inside.count { !it.deleteRecursively() } == 0
        return Cleared(isDone, before - inside.sumOf(::sizeOf))
    }

    private fun sizeOf(file: File): Long = file.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    class Cleared(val isDone: Boolean, val bytes: Long)
}
