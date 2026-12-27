// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import kotlin.math.sqrt

internal const val BARS = 64

internal fun loudness(pcm: ShortArray, count: Int): Int {
    if (count <= 0) return 0
    var sum = 0.0
    for (i in 0 until count) sum += pcm[i].toDouble() * pcm[i]
    return (sqrt(sqrt(sum / count) / 9_000.0) * 9.0).toInt().coerceIn(0, 9)
}

internal fun barsOf(levels: List<Int>, count: Int = BARS): String {
    if (levels.isEmpty()) return ""
    return buildString {
        for (i in 0 until count) {
            val from = (i.toLong() * levels.size / count).toInt()
            val to = ((i + 1L) * levels.size / count).toInt().coerceIn(from + 1, levels.size)
            var most = 0
            for (at in from until to) most = maxOf(most, levels[at])
            append(most)
        }
    }
}

internal fun joinedBars(before: String, beforeMs: Long, after: String, afterMs: Long): String {
    if (before.isEmpty() || beforeMs <= 0L) return after
    if (after.isEmpty() || afterMs <= 0L) return before
    val share = (BARS * beforeMs / (beforeMs + afterMs)).toInt().coerceIn(1, BARS - 1)
    fun String.fit(count: Int) = barsOf(map { it - '0' }, count)
    return before.fit(share) + after.fit(BARS - share)
}

fun lengthText(ms: Long): String {
    val seconds = ms / 1000L
    val minutes = seconds / 60L
    val tail = "%02d".format(seconds % 60L)
    return if (minutes < 60L) "$minutes:$tail" else "${minutes / 60L}:${"%02d".format(minutes % 60L)}:$tail"
}
