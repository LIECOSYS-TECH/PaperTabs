// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.util.Base64
import java.io.IOException
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.pictures.VoiceInfo

internal const val SHORTEST_CUT_MS = 1_000L

internal class KeptParts(parts: List<LongRange>) {
    val frames = parts.filter { it.first < it.last }
    val count = frames.sumOf { it.last - it.first }

    fun newPlace(ms: Long): Long? {
        var before = 0L
        for (part in frames) {
            if (ms in millisOf(part.first)..millisOf(part.last)) return millisOf(before) + ms - millisOf(part.first)
            before += part.last - part.first
        }
        return null
    }

    fun oldPlace(ms: Long): Long {
        var before = 0L
        for (part in frames) {
            val length = part.last - part.first
            if (ms < millisOf(before + length)) return millisOf(part.first) + ms - millisOf(before)
            before += length
        }
        return millisOf(frames.last().last)
    }

    val joins: List<Long> get() = frames.runningFold(0L) { sum, part -> sum + part.last - part.first }.drop(1).dropLast(1).map(::millisOf)
}

internal fun keptParts(all: Long, fromMs: Long, toMs: Long, keepsInside: Boolean): KeptParts {
    val from = framesAt(fromMs).coerceIn(0L, all)
    val to = framesAt(toMs).coerceIn(from, all)
    return KeptParts(if (keepsInside) listOf(from..to) else listOf(0L..from, to..all))
}

internal fun cutInfo(before: VoiceInfo, parts: KeptParts): VoiceInfo {
    val length = millisOf(parts.count)
    val bars = if (before.bars.isEmpty() || before.durationMs <= 0L) "" else String(CharArray(before.bars.length) { bar ->
        val at = parts.oldPlace(length * (2 * bar + 1) / (2 * before.bars.length))
        before.bars[(at * before.bars.length / before.durationMs).toInt().coerceIn(before.bars.indices)]
    })
    return VoiceInfo(
        durationMs = length,
        bars = bars,
        marks = before.marks.mapNotNull(parts::newPlace),
        joins = (before.joins.mapNotNull(parts::newPlace) + parts.joins).distinct().sorted(),
        moments = before.moments.mapNotNull { (line, at) -> parts.newPlace(at)?.let { line to it } }.toMap()
    )
}

internal fun cutVoice(store: PictureStore, picture: Picture, fromMs: Long, toMs: Long, keepsInside: Boolean): Picture {
    val info = checkNotNull(picture.voice)
    val oldKey = Base64.decode(picture.key, Base64.NO_WRAP)
    val key = store.newKey()
    val blob = store.newName()
    try {
        val old = VoiceFile(store, picture.blob, oldKey)
        val parts = keptParts(old.frameCount(), fromMs, toMs, keepsInside)
        if (parts.count == 0L) throw IOException("Nothing would be left.")
        val new = VoiceFile(store, blob, key)
        if (old.copyParts(new, parts.frames) != parts.count) throw IOException("The recording could not be read.")
        return Picture(blob, Base64.encodeToString(key, Base64.NO_WRAP), 1, 1, new.length(), voice = cutInfo(info, parts))
    } catch (problem: Throwable) {
        store.delete(listOf(blob))
        throw problem
    } finally {
        oldKey.fill(0)
        key.fill(0)
    }
}
