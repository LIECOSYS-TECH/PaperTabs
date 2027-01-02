// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.graphics.BitmapFactory
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.abs
import xyz.liecosys.papertabs.data.pictures.PictureImport
import xyz.liecosys.papertabs.data.security.BackupCipher

class DrawingTooBig : Exception()

internal object SketchShare {
    const val EXTENSION = "ptdraw"
    const val TYPE = "application/octet-stream"
    private val MAGIC = "PTDRW".toByteArray(Charsets.US_ASCII)
    private const val VERSION: Byte = 1
    private const val OPEN: Byte = 0
    private const val LOCKED: Byte = 1
    private const val DIGEST_BYTES = 32
    private const val MOST_BYTES = 48 * 1024 * 1024
    private const val MOST_ITEMS = 200_000
    private const val MOST_POINTS = 2L * SketchFile.MOST_POINTS
    private const val MOST_TEXT = 4_000
    private const val MOST_ALL_TEXT = 1_000_000
    private const val FARTHEST = 1e9
    private const val MOST_ANGLE = 100.0
    private const val MOST_NAME = 60
    val HEAD_BYTES = MAGIC.size + 2

    fun write(stored: StoredSketch, passphrase: String?): ByteArray {
        if (stored.isPartial && (stored.isDraft || stored.sketch.isEmpty)) throw NewerDrawing()
        if (!isSafe(stored.sketch)) throw DrawingTooBig()
        return write(stored.original?.copyOf() ?: SketchFile.write(stored.sketch), passphrase)
    }

    fun write(sketch: Sketch, passphrase: String?) = write(StoredSketch(sketch, false, null), passphrase)

    private fun write(body: ByteArray, passphrase: String?): ByteArray {
        try {
            val head = MAGIC + VERSION + if (passphrase == null) OPEN else LOCKED
            val file = if (passphrase == null) head + digest(head, body) + body else BackupCipher.lock(head, body, passphrase)
            if (file.size > MOST_BYTES) throw DrawingTooBig()
            return file
        } finally {
            body.fill(0)
        }
    }

    private fun digest(head: ByteArray, body: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").run {
        update(head)
        digest(body)
    }

    fun startsLikeDrawing(start: ByteArray) = start.size >= MAGIC.size && start.copyOf(MAGIC.size).contentEquals(MAGIC)

    fun load(from: InputStream): ByteArray {
        val file = from.readNBytes(MOST_BYTES + 1)
        if (file.size > MOST_BYTES || file.size <= HEAD_BYTES || !startsLikeDrawing(file)) throw DamagedDrawing()
        if (file[MAGIC.size] < VERSION) throw DamagedDrawing()
        if (file[MAGIC.size] > VERSION || file[MAGIC.size + 1] !in OPEN..LOCKED) throw NewerDrawing()
        return file
    }

    fun isLocked(file: ByteArray) = file[MAGIC.size + 1] == LOCKED

    fun read(file: ByteArray, passphrase: String?): StoredSketch {
        val body = if (isLocked(file)) {
            BackupCipher.unlock(file, HEAD_BYTES, checkNotNull(passphrase))
        } else {
            val from = HEAD_BYTES + DIGEST_BYTES
            if (file.size <= from) throw DamagedDrawing()
            val rest = file.copyOfRange(from, file.size)
            if (!digest(file.copyOf(HEAD_BYTES), rest).contentEquals(file.copyOfRange(HEAD_BYTES, from))) throw DamagedDrawing()
            rest
        }
        val stored = try {
            SketchFile.read(body)
        } finally {
            body.fill(0)
        }
        if (stored.isDraft) throw DamagedDrawing()
        if (stored.isPartial && stored.sketch.isEmpty) throw NewerDrawing()
        val isFine = try {
            isSafe(stored.sketch)
        } catch (e: Exception) {
            throw DamagedDrawing(e)
        }
        return if (isFine) stored else throw DamagedDrawing()
    }

    private const val HIGHEST_ID = Long.MAX_VALUE / 2

    internal fun isSafe(sketch: Sketch): Boolean {
        val items = sketch.items
        if (
            items.isEmpty() ||
            items.size > MOST_ITEMS ||
            items.any { it.id !in 1..HIGHEST_ID } ||
            items.distinctBy { it.id }.size != items.size
        ) return false
        if (sketch.board != 0 && sketch.board ushr 24 != 0xFF) return false
        val points = items.sumOf { item -> item.pointCount.toLong() + item.rubs.sumOf { it.points.size / 2L } }
        if (points > MOST_POINTS) return false
        if (items.any { it.extra.group < 0 || it.extra.group > HIGHEST_ID || abs(it.extra.angle) > MOST_ANGLE || it.extra.font.length > MOST_NAME }) return false
        if (sketch.spots.any { it.name.length > MOST_NAME || it.number < 0 }) return false
        val texts = items.map { if (it is Words) it.text else (it as? Shape)?.label.orEmpty() }
        if (texts.any { it.length > MOST_TEXT } || texts.sumOf { it.length.toLong() } > MOST_ALL_TEXT) return false
        if (items.any { item -> !isNear(item.bounds) || item.rubs.any { !isNear(it.bounds) } || item.lineWidth?.let { it > 0 && it <= FARTHEST } == false }) return false
        if (sketch.spots.any { abs(it.x) > FARTHEST || abs(it.y) > FARTHEST || it.scale !in SketchView.FARTHEST..SketchView.CLOSEST }) {
            return false
        }
        val images = items.filterIsInstance<Photo>().map { it.image }.distinct()
        return images.sumOf { it.bytes.size.toLong() } <= SketchFile.MOST_IMAGE_BYTES && images.all(::isHonest)
    }

    private fun isNear(box: Bounds) = listOf(box.left, box.top, box.right, box.bottom).all { it.isFinite() && abs(it) <= FARTHEST }

    private fun isHonest(image: SketchImage): Boolean {
        val seen = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size, seen)
        return seen.outWidth == image.width && seen.outHeight == image.height &&
            maxOf(image.width, image.height) <= PictureImport.LARGEST_SIDE &&
            (seen.outMimeType == "image/png" || seen.outMimeType == "image/jpeg")
    }
}
