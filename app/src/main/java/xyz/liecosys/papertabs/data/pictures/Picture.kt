// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.pictures

import android.util.Base64

data class Stroke(
    val color: Int,
    val width: Float,
    val isMarker: Boolean,
    val points: List<Float>,
    val isEraser: Boolean = false,
    val weights: List<Float> = emptyList()
)

data class VoiceInfo(
    val durationMs: Long,
    val bars: String = "",
    val marks: List<Long> = emptyList(),
    val joins: List<Long> = emptyList(),
    val moments: Map<String, Long> = emptyMap()
)

data class Picture(
    val blob: String,
    val key: String,
    val width: Int,
    val height: Int,
    val bytes: Long,
    val turns: Int = 0,
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    val strokes: List<Stroke> = emptyList(),
    val isSketch: Boolean = false,
    val voice: VoiceInfo? = null,
    val isNewSketch: Boolean = false
) {
    val isVoice get() = voice != null

    val isEdited get() = turns != 0 || left != 0f || top != 0f || right != 1f || bottom != 1f || strokes.isNotEmpty()

    val shownWidth: Int get() = (((if (turns % 2 == 0) width else height) * (right - left)).toInt()).coerceAtLeast(1)
    val shownHeight: Int get() = (((if (turns % 2 == 0) height else width) * (bottom - top)).toInt()).coerceAtLeast(1)

    fun originalPoint(x: Float, y: Float): Pair<Float, Float> {
        val u = left + x * (right - left)
        val v = top + y * (bottom - top)
        return when (turns) {
            1 -> v to 1f - u
            2 -> 1f - u to 1f - v
            3 -> 1f - v to u
            else -> u to v
        }
    }

    fun shownPoint(x: Float, y: Float): Pair<Float, Float> {
        val (u, v) = when (turns) {
            1 -> 1f - y to x
            2 -> 1f - x to 1f - y
            3 -> y to 1f - x
            else -> x to y
        }
        return (u - left) / (right - left) to (v - top) / (bottom - top)
    }

    fun turned(): Picture = copy(turns = (turns + 1) % 4, left = 1f - bottom, top = left, right = 1f - top, bottom = right)

    fun write(): String {
        val version = if (voice != null) VOICE else if (isSketch && isNewSketch) NEW_SKETCH else if (isSketch) SKETCH else VERSION
        val head = listOf(version, blob, key, width, height, bytes, turns, left, top, right, bottom).joinToString(FIELD)
        if (voice != null) {
            val moments = voice.moments.entries.joinToString(",") { "${it.key}=${it.value}" }
            return head + PART + listOf(
                voice.durationMs,
                voice.bars,
                voice.marks.joinToString(","),
                voice.joins.joinToString(","),
                moments
            ).joinToString(FIELD)
        }
        val drawn = strokes.joinToString(PART) { stroke ->
            val kind = if (stroke.isEraser) 2 else if (stroke.isMarker) 1 else 0
            val fields = listOf(stroke.color, stroke.width, kind, stroke.points.joinToString(",") { short(it) })
            (if (stroke.weights.isEmpty()) fields else fields + stroke.weights.joinToString(",") { short(it) }).joinToString(FIELD)
        }
        return if (strokes.isEmpty()) head else head + PART + drawn
    }

    companion object {
        private const val VERSION = "1"
        private const val SKETCH = "2"
        private const val VOICE = "3"
        private const val NEW_SKETCH = "4"
        private const val FIELD = "\u001F"
        private const val PART = "\u001E"

        private fun short(value: Float): String = (Math.round(value * 10_000f) / 10_000f).toString()

        fun read(text: String): Picture? = runCatching {
            val parts = text.split(PART)
            val f = parts[0].split(FIELD)
            require(f[0] in setOf(VERSION, SKETCH, VOICE, NEW_SKETCH) && isBlobName(f[1]) && Base64.decode(f[2], Base64.NO_WRAP).size == 64)
            if (f[0] == VOICE) {
                val v = parts[1].split(FIELD)
                val info = VoiceInfo(
                    v[0].toLong().also { require(it >= 0) },
                    v[1].filter { it in '0'..'9' },
                    numbers(v[2]),
                    numbers(v[3]),
                    v[4].split(",").filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=').toLong() }
                )
                return@runCatching Picture(f[1], f[2], 1, 1, f[5].toLong(), voice = info)
            }
            val strokes = parts.drop(1).map { part ->
                val s = part.split(FIELD)
                val weights = s.getOrNull(4)?.split(",")?.map { it.toFloat() }.orEmpty()
                Stroke(s[0].toInt(), s[1].toFloat(), s[2] == "1", s[3].split(",").map { it.toFloat() }, s[2] == "2", weights)
            }
            Picture(
                f[1], f[2], f[3].toInt(), f[4].toInt(), f[5].toLong(), Math.floorMod(f[6].toInt(), 4),
                f[7].toFloat(), f[8].toFloat(), f[9].toFloat(), f[10].toFloat(), strokes, f[0] == SKETCH ||
                    f[0] == NEW_SKETCH, isNewSketch = f[0] == NEW_SKETCH
            )
        }.getOrNull()

        private fun numbers(text: String): List<Long> = text.split(",").filter { it.isNotEmpty() }.map { it.toLong() }

        fun isBlobName(name: String) = name.length == 32 && name.all { it in '0'..'9' || it in 'a'..'f' }
    }
}

internal object PictureLine {
    private const val MARK = "PTPIC:"
    private const val NAME_END = MARK.length + 32

    fun blobOf(stored: String): String? =
        if (
            stored.length > NAME_END &&
            stored.startsWith(MARK) &&
            stored[NAME_END] == ':'
        ) stored.substring(MARK.length, NAME_END) else null

    fun body(stored: String): String = if (blobOf(stored) == null) stored else stored.substring(NAME_END + 1)

    fun stored(blob: String?, body: String): String = if (blob == null) body else "$MARK$blob:$body"
}
