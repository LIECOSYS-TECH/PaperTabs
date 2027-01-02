// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.GeneralSecurityException
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore

private const val HEADER = 7

internal object VoiceExport {
    fun isWhole(store: PictureStore, picture: Picture): Boolean = withFile(store, picture) { file ->
        try {
            val chunks = file.chunks()
            chunks.forEach(file::read)
            chunks.isNotEmpty()
        } catch (problem: GeneralSecurityException) {
            false
        } catch (problem: IOException) {
            false
        }
    }

    fun write(store: PictureStore, picture: Picture, out: OutputStream) = withFile(store, picture) { file ->
        file.chunks().forEach { chunk ->
            val piece = ByteArrayOutputStream(chunk.size + chunk.frames * HEADER)
            file.read(chunk).forEach { piece.addFrame(it) }
            piece.writeTo(out)
        }
    }

    private fun ByteArrayOutputStream.addFrame(frame: ByteArray) {
        val whole = frame.size + HEADER
        write(0xFF)
        write(0xF1)
        write(0x50)
        write(0x40 or (whole shr 11))
        write((whole shr 3) and 0xFF)
        write(((whole and 7) shl 5) or 0x1F)
        write(0xFC)
        write(frame)
    }

    private fun <T> withFile(store: PictureStore, picture: Picture, use: (VoiceFile) -> T): T {
        val key = Base64.decode(picture.key, Base64.NO_WRAP)
        return try {
            use(VoiceFile(store, picture.blob, key))
        } finally {
            key.fill(0)
        }
    }
}
