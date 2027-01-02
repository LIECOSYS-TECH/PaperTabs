// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.pictures

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.ByteArrayOutputStream
import kotlin.math.max

object PictureImport {
    const val SMALL_SIDE = 2560
    const val LARGEST_SIDE = 8192
    private const val SMALL_QUALITY = 85
    private const val FULL_QUALITY = 95

    class Ready(val bytes: ByteArray, val width: Int, val height: Int)

    fun read(resolver: ContentResolver, uri: Uri, isFull: Boolean): Ready =
        ready(ImageDecoder.createSource(resolver, uri), isFull)

    fun ready(source: ImageDecoder.Source, isFull: Boolean): Ready {
        val limit = if (isFull) LARGEST_SIDE else SMALL_SIDE
        var isPng = false
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            isPng = info.mimeType == "image/png"
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = max(info.size.width, info.size.height)
            if (side > limit) {
                decoder.setTargetSize(
                    (info.size.width.toLong() * limit / side).toInt().coerceAtLeast(1),
                    (info.size.height.toLong() * limit / side).toInt().coerceAtLeast(1)
                )
            }
        }
        try {
            val flat = if (!isPng && decoded.hasAlpha()) onWhite(decoded) else decoded
            val out = ByteArrayOutputStream()
            val format = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            check(flat.compress(format, if (isFull) FULL_QUALITY else SMALL_QUALITY, out))
            val ready = Ready(out.toByteArray(), flat.width, flat.height)
            if (flat !== decoded) flat.recycle()
            return ready
        } finally {
            decoded.recycle()
        }
    }

    private fun onWhite(picture: Bitmap): Bitmap {
        val flat = Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            drawBitmap(picture, 0f, 0f, null)
        }
        return flat
    }
}
