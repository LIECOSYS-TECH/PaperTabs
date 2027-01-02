// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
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

private const val CALM = 1f
private const val QUICK = 14f
private const val NEAR_MS = 400f
private const val FAR_MS = 1_600f
private const val BACK_MS = 100f
private const val ARRIVED_MS = 40f
private const val LONGEST_ALONE_S = 0.7f

internal class SmoothPlace(private val length: Float) {
    private var heard = -1f
    private var alone = 0f
    private var isGoingBack = false

    fun next(shown: Float, reported: Float, seconds: Float, speed: Float): Float {
        if (reported < heard - BACK_MS) isGoingBack = true
        if (reported != heard) {
            heard = reported
            alone = 0f
        } else {
            alone = (alone + seconds).coerceAtMost(LONGEST_ALONE_S)
        }
        val ahead = shown + seconds * 1000f * speed
        val error = reported + alone * 1000f * speed - ahead
        if (abs(error) < ARRIVED_MS) isGoingBack = false
        val far = if (isGoingBack) 1f else ((abs(error) - NEAR_MS) / (FAR_MS - NEAR_MS)).coerceIn(0f, 1f)
        val next = ahead + error * (1f - exp(-(CALM + (QUICK - CALM) * far) * seconds))
        return (if (error > -NEAR_MS && !isGoingBack) next.coerceAtLeast(shown) else next).coerceIn(0f, length)
    }
}

@Composable
internal fun rememberSmoothPlace(blob: String, reportedMs: Long, isPlaying: Boolean, lengthMs: Long): () -> Float {
    val shown = remember(blob) { mutableFloatStateOf(reportedMs.toFloat()) }
    val length = lengthMs.coerceAtLeast(1L).toFloat()
    LaunchedEffect(blob, isPlaying, length) {
        if (!isPlaying) return@LaunchedEffect
        val place = SmoothPlace(length)
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) {
            val now = withInfiniteAnimationFrameNanos { it }
            val playing = VoicePlayer.now.value?.takeIf { it.blob == blob } ?: return@LaunchedEffect
            shown.floatValue = place.next(
                shown.floatValue,
                playing.positionMs.toFloat(),
                ((now - last) / 1e9f).coerceAtMost(0.1f),
                playing.speed
            )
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
