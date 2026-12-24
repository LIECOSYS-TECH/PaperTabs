// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import android.util.LruCache

object DecryptCache {
    private const val MAX_CHARS = 8_000_000

    private val cache = object : LruCache<String, String>(MAX_CHARS) {
        override fun sizeOf(key: String, value: String): Int = key.length + value.length
    }

    fun get(key: String): String? = synchronized(cache) { cache.get(key) }

    fun put(key: String, value: String) {
        synchronized(cache) { cache.put(key, value) }
    }

    fun clear() {
        synchronized(cache) { cache.evictAll() }
    }
}
