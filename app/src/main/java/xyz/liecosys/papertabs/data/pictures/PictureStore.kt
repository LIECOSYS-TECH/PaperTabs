// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.pictures

import android.content.Context
import android.util.Base64
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import xyz.liecosys.papertabs.data.sketch.BoardPlaces
import xyz.liecosys.papertabs.data.sketch.DamagedDrawing
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.SketchPicture
import xyz.liecosys.papertabs.data.sketch.StoredSketch

class PictureStore(context: Context) {
    internal val context: Context = context.applicationContext
    private val folder = File(context.filesDir, FOLDER)
    private val random = SecureRandom()

    fun file(blob: String): File {
        require(Picture.isBlobName(blob))
        return File(folder, blob)
    }

    fun newName(): String = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    fun newKey(): ByteArray = ByteArray(64).also(random::nextBytes)

    fun add(plain: ByteArray, width: Int, height: Int): Picture {
        val blob = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        val key = ByteArray(64).also(random::nextBytes)
        try {
            val sealed = seal(plain, key, blob)
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("No room for pictures.")
            val half = File(folder, "$blob.part")
            half.outputStream().use {
                it.write(sealed)
                it.fd.sync()
            }
            if (!half.renameTo(file(blob))) throw IOException("The picture could not be saved.")
            return Picture(blob, Base64.encodeToString(key, Base64.NO_WRAP), width, height, plain.size.toLong())
        } finally {
            key.fill(0)
        }
    }

    fun read(picture: Picture): ByteArray? = runCatching { opened(picture) }.getOrNull()

    private fun opened(picture: Picture): ByteArray {
        val key = Base64.decode(picture.key, Base64.NO_WRAP)
        try {
            return open(file(picture.blob).readBytes(), key, picture.blob)
        } finally {
            key.fill(0)
        }
    }

    fun add(sketch: Sketch, isDraft: Boolean = false, saved: Sketch? = null): Picture =
        addSketch(SketchFile.write(sketch, isDraft, saved), sketch)

    fun add(stored: StoredSketch): Picture = if (stored.original != null) addSketch(stored.original, stored.sketch) else add(stored.sketch)

    private fun addSketch(bytes: ByteArray, sketch: Sketch): Picture {
        val (width, height) = SketchPicture.sizeOf(sketch)
        return add(bytes, width, height).copy(isSketch = true, isNewSketch = SketchFile.isNew(bytes))
    }

    fun sketch(picture: Picture): StoredSketch {
        val bytes = try {
            opened(picture)
        } catch (e: Exception) {
            throw DamagedDrawing(e)
        }
        try {
            return SketchFile.read(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    fun holds(blob: String, sha256: String): Boolean = file(blob).takeIf { it.isFile }?.let { found ->
        val digest = MessageDigest.getInstance("SHA-256")
        found.inputStream().use { copy(it, OutputStream.nullOutputStream(), found.length(), digest) }
        hex(digest.digest()) == sha256
    } == true

    fun put(blob: String, from: InputStream, size: Long, sha256: String, keepsOld: Boolean = false) {
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("No room for pictures.")
        val half = File(folder, "$blob.part")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            half.outputStream().use { out ->
                copy(from, out, size, digest)
                out.fd.sync()
            }
            if (hex(digest.digest()) != sha256) throw IOException("A picture in the backup is damaged.")
            if (!keepsOld && !half.renameTo(file(blob))) throw IOException("The picture could not be saved.")
        } finally {
            half.delete()
        }
    }

    fun delete(blobs: Collection<String>) {
        BoardPlaces.forget(context) { it in blobs }
        blobs.filter(Picture::isBlobName).forEach { File(folder, it).delete() }
    }

    fun keepOnly(blobs: Set<String>, olderThanMs: Long = System.currentTimeMillis()) {
        BoardPlaces.forget(context) { it !in blobs }
        folder.listFiles()?.filter { it.name !in blobs && it.lastModified() < olderThanMs }?.forEach { it.delete() }
    }

    fun totalBytes(): Long = folder.listFiles()?.sumOf { it.length() } ?: 0L

    internal fun seal(plain: ByteArray, key: ByteArray, blob: String): ByteArray {
        val aad = blob.toByteArray()
        val first = ByteArray(12).also(random::nextBytes)
        val chacha = ChaCha20Poly1305()
        chacha.init(true, AEADParameters(KeyParameter(key, 0, 32), 128, first, aad))
        val inner = ByteArray(first.size + chacha.getOutputSize(plain.size))
        first.copyInto(inner)
        val length = chacha.processBytes(plain, 0, plain.size, inner, first.size)
        chacha.doFinal(inner, first.size + length)
        val second = ByteArray(12).also(random::nextBytes)
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, 32, 32, "AES"), GCMParameterSpec(128, second))
        aes.updateAAD(aad)
        return second + aes.doFinal(inner)
    }

    internal fun open(sealed: ByteArray, key: ByteArray, blob: String): ByteArray {
        val aad = blob.toByteArray()
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, 32, 32, "AES"), GCMParameterSpec(128, sealed, 0, 12))
        aes.updateAAD(aad)
        val inner = aes.doFinal(sealed, 12, sealed.size - 12)
        val chacha = ChaCha20Poly1305()
        chacha.init(false, AEADParameters(KeyParameter(key, 0, 32), 128, inner.copyOfRange(0, 12), aad))
        val plain = ByteArray(chacha.getOutputSize(inner.size - 12))
        val length = chacha.processBytes(inner, 12, inner.size - 12, plain, 0)
        chacha.doFinal(plain, length)
        return plain
    }

    companion object {
        fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

        fun copy(from: InputStream, to: OutputStream, size: Long, digest: MessageDigest) {
            val buffer = ByteArray(64 * 1024)
            var left = size
            while (left > 0L) {
                val count = from.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (count < 0) throw IOException("The file ends too early.")
                to.write(buffer, 0, count)
                digest.update(buffer, 0, count)
                left -= count
            }
        }

        const val FOLDER = "pictures"
    }
}
