// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import android.app.ActivityManager
import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.max

object PhoneMemory {
    private const val MB = 1024L * 1024
    private const val LEAST_HEAP = 24 * MB
    private const val HEAP_PART = 6
    private const val PHONE_PART = 20

    private var manager: ActivityManager? = null
    private val keepers = CopyOnWriteArraySet<() -> Unit>()

    var whole = 0L
        private set

    fun init(context: Context) {
        manager = context.applicationContext.getSystemService(ActivityManager::class.java)
        whole = now()?.totalMem ?: 0L
    }

    private fun now(): ActivityManager.MemoryInfo? = manager?.let { ActivityManager.MemoryInfo().also(it::getMemoryInfo) }

    fun share(part: Int, leastMb: Int, mostMb: Int): Long = (whole / part).coerceIn(leastMb * MB, mostMb * MB)

    fun freeHeap(): Long = Runtime.getRuntime().run { maxMemory() - (totalMemory() - freeMemory()) }

    fun isTight(heap: Long = 0L, pictures: Long = 0L): Boolean {
        if (freeHeap() - heap < max(LEAST_HEAP, Runtime.getRuntime().maxMemory() / HEAP_PART)) return true
        val phone = now()?.takeIf { it.totalMem > 0 } ?: return false
        return phone.lowMemory || phone.availMem - heap - pictures < phone.threshold + phone.totalMem / PHONE_PART
    }

    fun makeRoom(heap: Long = 0L, pictures: Long = 0L): Boolean {
        fun fits(): Boolean = !isTight(heap, pictures) || run {
            Runtime.getRuntime().gc()
            !isTight(heap, pictures)
        }
        if (fits()) return true
        giveBack()
        return fits()
    }

    fun giveBack() = keepers.forEach { it() }

    fun whenTight(act: () -> Unit): AutoCloseable {
        keepers += act
        return AutoCloseable { keepers -= act }
    }
}
