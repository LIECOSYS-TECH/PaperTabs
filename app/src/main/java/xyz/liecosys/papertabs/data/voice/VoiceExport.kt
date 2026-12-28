// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.util.Base64
import java.io.ByteArrayOutputStream
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore

private const val HEADER = 7
private const val LARGEST_SHARED = 256L * 1024 * 1024

internal object VoiceExport {
    fun aac(store: PictureStore, picture: Picture): ByteArray? {
        val key = Base64.decode(picture.key, Base64.NO_WRAP)
        return try {
            val file = VoiceFile(store, picture.blob, key)
            val chunks = file.chunks()
            if (chunks.isEmpty() || file.length() > LARGEST_SHARED) return null
            val out = ByteArrayOutputStream(file.length().toInt())
            chunks.forEach { chunk ->
                file.read(chunk).forEach { frame ->
                    val whole = frame.size + HEADER
                    out.write(0xFF)
                    out.write(0xF1)
                    out.write(0x50)
                    out.write(0x40 or (whole shr 11))
                    out.write((whole shr 3) and 0xFF)
                    out.write(((whole and 7) shl 5) or 0x1F)
                    out.write(0xFC)
                    out.write(frame)
                }
            }
            out.toByteArray()
        } catch (problem: Exception) {
            null
        } catch (problem: OutOfMemoryError) {
            null
        } finally {
            key.fill(0)
        }
    }
}
