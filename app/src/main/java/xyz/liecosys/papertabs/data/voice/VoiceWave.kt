// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal const val BARS = 96
private const val OLD_BARS = 64
private const val FAINTEST = 150f
private const val CURVE = 0.7f
private const val LEAST_CONTRAST = 0.6f

internal fun isOldWave(bars: String) = bars.length in 1 until BARS

internal fun strength(pcm: ShortArray, count: Int = pcm.size): Float {
    if (count <= 0) return 0f
    var sum = 0.0
    for (i in 0 until count) sum += pcm[i].toDouble() * pcm[i]
    return sqrt(sum / count).toFloat()
}

internal fun loudness(strength: Float): Int = (sqrt(strength / 9_000f) * 9f).toInt().coerceIn(0, 9)

internal class Loudness {
    private var values = FloatArray(1_024)
    var size = 0
        private set

    fun add(strength: Float) {
        if (size == values.size) values = values.copyOf(size * 2)
        values[size++] = strength
    }

    fun bars(count: Int = BARS): String = if (size == 0) "" else barsOf(averages(values.copyOf(size), count))
}

internal fun averages(values: FloatArray, count: Int): FloatArray {
    if (values.isEmpty()) return FloatArray(count)
    val step = values.size.toDouble() / count
    return FloatArray(count) { i ->
        val from = i * step
        val to = from + step
        var sum = 0.0
        var at = from.toInt()
        while (at < to && at < values.size) {
            sum += values[at] * (minOf(to, at + 1.0) - maxOf(from, at.toDouble()))
            at++
        }
        (sum / step).toFloat()
    }
}

internal fun barsOf(strengths: FloatArray): String {
    if (strengths.isEmpty()) return ""
    val sorted = strengths.sorted()
    val loudest = sorted[((sorted.size - 1) * 0.98f).toInt()].coerceAtLeast(FAINTEST)
    val quietest = (sorted[((sorted.size - 1) * 0.05f).toInt()] / loudest).pow(CURVE).coerceAtMost(LEAST_CONTRAST)
    return strengths.joinToString("") {
        val share = ((it / loudest).coerceAtMost(1f).pow(CURVE) - quietest) / (1f - quietest)
        (share.coerceIn(0f, 1f) * 9f).roundToInt().toString()
    }
}

internal fun levelsOf(bars: String): FloatArray = FloatArray(bars.length) { (bars[it] - '0').toFloat() }

internal fun joinedBars(before: String, beforeMs: Long, after: String, afterMs: Long): String {
    if (before.isEmpty() || beforeMs <= 0L) return after
    if (after.isEmpty() || afterMs <= 0L) return before
    val count = if (isOldWave(before)) OLD_BARS else BARS
    val share = (count * beforeMs / (beforeMs + afterMs)).toInt().coerceIn(1, count - 1)
    fun String.fit(count: Int) = averages(levelsOf(this), count).joinToString("") { it.roundToInt().toString() }
    return before.fit(share) + after.fit(count - share)
}

fun lengthText(ms: Long): String {
    val seconds = ms / 1000L
    val minutes = seconds / 60L
    val tail = "%02d".format(seconds % 60L)
    return if (minutes < 60L) "$minutes:$tail" else "${minutes / 60L}:${"%02d".format(minutes % 60L)}:$tail"
}
