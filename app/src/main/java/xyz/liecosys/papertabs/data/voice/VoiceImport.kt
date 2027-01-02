// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.io.IOException
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.pictures.VoiceInfo

private const val SAMPLES_A_LEVEL = SAMPLE_RATE / 20

internal object VoiceImport {
    fun read(context: Context, store: PictureStore, uri: Uri, bitRate: Int): String {
        val machine = VoiceHardware.machine
        val blob = store.newName()
        val key = store.newKey()
        val file = VoiceFile(store, blob, key)
        val loudness = Loudness()
        val waiting = ArrayList<ByteArray>()
        var frames = 0L
        val encoder = machine.encoder(bitRate)
        try {
            val piece = ShortArray(SAMPLES_A_LEVEL)
            var held = 0
            fun take(count: Int) {
                loudness.add(strength(piece, count))
                for (frame in encoder.encode(piece, count)) {
                    waiting += frame
                    frames++
                    if (waiting.size >= CHUNK_FRAMES) {
                        file.append(waiting)
                        waiting.clear()
                    }
                }
            }
            machine.readFile(context, uri) { sound, count ->
                var at = 0
                while (at < count) {
                    val some = minOf(count - at, piece.size - held)
                    sound.copyInto(piece, held, at, at + some)
                    held += some
                    at += some
                    if (held == piece.size) {
                        take(held)
                        held = 0
                    }
                }
                if (millisOf(frames) > 6L * 60L * 60L * 1000L) throw IOException("The audio is too long.")
            }
            if (held > 0) take(held)
            encoder.finish().forEach {
                waiting += it
                frames++
            }
            file.append(waiting)
            if (frames == 0L) throw IOException("There is no sound in this file.")
            val info = VoiceInfo(millisOf(frames), loudness.bars())
            return Picture(blob, Base64.encodeToString(key, Base64.NO_WRAP), 1, 1, file.length(), voice = info).write()
        } catch (problem: Throwable) {
            store.delete(listOf(blob))
            throw problem
        } finally {
            encoder.release()
            key.fill(0)
        }
    }
}
