// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import android.util.LruCache
import java.security.MessageDigest
import java.util.Base64
import xyz.liecosys.papertabs.data.local.DetailCache
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.sketch.SketchClipboard

object DecryptCache {
    internal const val LONGEST_VALUE = 16_384
    private const val MAX_CHARS = 8_000_000

    internal val board = ReadyNotes()
    internal val trash = ReadyNotes()

    private val cache = object : LruCache<String, String>(MAX_CHARS) {
        override fun sizeOf(key: String, value: String): Int = key.length + value.length
    }

    internal fun keyOf(field: String, stored: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(stored.toByteArray())
        return field + "\u0000" + Base64.getEncoder().withoutPadding().encodeToString(digest)
    }

    fun get(key: String): String? = synchronized(cache) { cache.get(key) }

    fun put(key: String, value: String) {
        if (value.length > LONGEST_VALUE) return
        synchronized(cache) { cache.put(key, value) }
    }

    fun clear() {
        synchronized(cache) { cache.evictAll() }
        DetailCache.clear()
        PictureBitmaps.clear()
        SketchClipboard.clear()
        board.clear()
        trash.clear()
    }
}
