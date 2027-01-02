// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.util.Base64
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore

private const val FRAMES_A_BAR = 24

internal object VoiceWaves {
    private val measured = mutableStateMapOf<String, String>()
    private val turn = Mutex()

    fun barsOf(blob: String, bars: String): String = if (isOldWave(bars)) measured[blob] ?: bars else bars

    fun forget() = measured.clear()

    suspend fun measure(store: PictureStore, picture: Picture) = turn.withLock {
        if (picture.blob in measured) return@withLock
        val bars = try {
            withContext(Dispatchers.IO) { read(store, picture) { ensureActive() } }
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            return@withLock
        }
        if (bars.isNotEmpty()) measured[picture.blob] = bars
    }

    private fun read(store: PictureStore, picture: Picture, goOn: () -> Unit): String {
        val key = Base64.decode(picture.key, Base64.NO_WRAP)
        val decoder = VoiceHardware.machine.decoder()
        try {
            val file = VoiceFile(store, picture.blob, key)
            val chunks = file.chunks()
            val total = chunks.sumOf { it.frames.toLong() }
            if (total == 0L) return ""
            val sums = FloatArray(BARS)
            val counts = IntArray(BARS)
            for (chunk in chunks) {
                goOn()
                val wanted = (0 until chunk.frames).filter { isWanted(chunk.firstFrame + it, total) }
                if (wanted.isEmpty()) continue
                val frames = file.read(chunk)
                for (at in wanted) {
                    val sound = decoder.decode(frames[at])
                    if (sound.isEmpty()) continue
                    val bar = barAt(chunk.firstFrame + at, total)
                    sums[bar] += strength(sound)
                    counts[bar]++
                }
            }
            val heard = sums.indices.filter { counts[it] > 0 }.map { sums[it] / counts[it] }
            return if (heard.isEmpty()) "" else barsOf(averages(heard.toFloatArray(), BARS))
        } finally {
            decoder.release()
            key.fill(0)
        }
    }

    private fun barAt(frame: Long, total: Long) = (frame * BARS / total).toInt()

    private fun isWanted(frame: Long, total: Long): Boolean {
        if (total <= FRAMES_A_BAR.toLong() * BARS) return true
        val start = barAt(frame, total) * total / BARS
        return frame - start <= FRAMES_A_BAR
    }
}
