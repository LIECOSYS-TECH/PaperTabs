// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import android.util.LruCache

object DecryptCache {
    private val cache = object : LruCache<String, String>(2500) {}

    fun get(key: String): String? = synchronized(cache) { cache.get(key) }

    fun put(key: String, value: String) {
        synchronized(cache) { cache.put(key, value) }
    }

    fun clear() {
        synchronized(cache) { cache.evictAll() }
    }
}
