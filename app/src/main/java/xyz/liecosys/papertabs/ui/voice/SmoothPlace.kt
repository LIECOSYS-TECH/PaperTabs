// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs
import kotlin.math.exp
import xyz.liecosys.papertabs.data.voice.VoicePlayer

private const val CALM = 2.5f
private const val QUICK = 14f
private const val FAR_MS = 700f

internal fun nextPlace(shown: Float, reported: Float, seconds: Float, speed: Float, length: Float): Float {
    val ahead = shown + seconds * 1000f * speed
    val error = reported - ahead
    val rate = if (abs(error) > FAR_MS) QUICK else CALM
    val next = ahead + error * (1f - exp(-rate * seconds))
    return (if (error > -FAR_MS) next.coerceAtLeast(shown) else next).coerceIn(0f, length)
}

@Composable
internal fun rememberSmoothPlace(blob: String, reportedMs: Long, isPlaying: Boolean, lengthMs: Long): () -> Float {
    val shown = remember(blob) { mutableFloatStateOf(reportedMs.toFloat()) }
    val length = lengthMs.coerceAtLeast(1L).toFloat()
    LaunchedEffect(blob, isPlaying, length) {
        if (!isPlaying) return@LaunchedEffect
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) {
            val now = withInfiniteAnimationFrameNanos { it }
            val playing = VoicePlayer.now.value?.takeIf { it.blob == blob } ?: return@LaunchedEffect
            shown.floatValue = nextPlace(shown.floatValue, playing.positionMs.toFloat(), ((now - last) / 1e9f).coerceAtMost(0.1f), playing.speed, length)
            last = now
        }
    }
    LaunchedEffect(blob, isPlaying, reportedMs) {
        if (isPlaying) return@LaunchedEffect
        val to = reportedMs.toFloat()
        var last = withFrameNanos { it }
        while (abs(to - shown.floatValue) > 1f) {
            val now = withFrameNanos { it }
            shown.floatValue += (to - shown.floatValue) * (1f - exp(-QUICK * (now - last) / 1e9f))
            last = now
        }
        shown.floatValue = to
    }
    return remember(shown, length) { { (shown.floatValue / length).coerceIn(0f, 1f) } }
}
