// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import xyz.liecosys.papertabs.data.pictures.PictureStore

internal const val CHUNK_FRAMES = 86
private const val HEADER = 6
private const val LARGEST_CHUNK = 1 shl 20

internal class VoiceChunk(val index: Int, val at: Long, val size: Int, val frames: Int, val firstFrame: Long)

internal class VoiceFile(private val store: PictureStore, private val blob: String, private val key: ByteArray) {
    private val file = store.file(blob)

    fun chunks(): List<VoiceChunk> {
        if (!file.isFile) return emptyList()
        val found = ArrayList<VoiceChunk>()
        RandomAccessFile(file, "r").use { raw ->
            val length = raw.length()
            var at = 0L
            var frames = 0L
            while (at + HEADER <= length) {
                raw.seek(at)
                val size = raw.readInt()
                val count = raw.readUnsignedShort()
                if (size <= 0 || size > LARGEST_CHUNK || at + HEADER + size > length) break
                found += VoiceChunk(found.size, at + HEADER, size, count, frames)
                frames += count
                at += HEADER + size
            }
        }
        return found
    }

    fun read(chunk: VoiceChunk): List<ByteArray> {
        val sealed = ByteArray(chunk.size)
        RandomAccessFile(file, "r").use {
            it.seek(chunk.at)
            it.readFully(sealed)
        }
        val plain = store.open(sealed, key, aad(chunk.index, chunk.frames))
        val stream = DataInputStream(plain.inputStream())
        return List(chunk.frames) { ByteArray(stream.readUnsignedShort()).also(stream::readFully) }
    }

    fun append(frames: List<ByteArray>) {
        if (frames.isEmpty()) return
        val whole = chunks()
        val end = whole.lastOrNull()?.let { it.at + it.size } ?: 0L
        val folder = file.parentFile
        if (folder != null && !folder.isDirectory && !folder.mkdirs()) throw IOException("No room for voice notes.")
        if (file.isFile && file.length() != end) RandomAccessFile(file, "rw").use { it.setLength(end) }
        FileOutputStream(file, true).use { out ->
            val target = DataOutputStream(out.buffered())
            write(target, frames, whole.size)
            target.flush()
            out.fd.sync()
        }
    }

    private fun write(target: DataOutputStream, frames: List<ByteArray>, index: Int) {
        val bytes = ByteArrayOutputStream()
        val data = DataOutputStream(bytes)
        frames.forEach {
            data.writeShort(it.size)
            data.write(it)
        }
        val sealed = store.seal(bytes.toByteArray(), key, aad(index, frames.size))
        target.writeInt(sealed.size)
        target.writeShort(frames.size)
        target.write(sealed)
    }

    fun copyTo(other: VoiceFile, framesWanted: Long): Long {
        var copied = 0L
        FileOutputStream(other.file).use { out ->
            val target = DataOutputStream(out.buffered())
            var index = 0
            for (chunk in chunks()) {
                if (copied >= framesWanted) break
                val frames = read(chunk).take((framesWanted - copied).toInt())
                other.write(target, frames, index++)
                copied += frames.size
            }
            target.flush()
            out.fd.sync()
        }
        return copied
    }

    fun copyParts(other: VoiceFile, parts: List<LongRange>): Long {
        var copied = 0L
        FileOutputStream(other.file).use { out ->
            val target = DataOutputStream(out.buffered())
            val waiting = ArrayList<ByteArray>()
            var index = 0
            fun write(all: Boolean) {
                while (waiting.size >= CHUNK_FRAMES || (all && waiting.isNotEmpty())) {
                    val frames = waiting.subList(0, minOf(CHUNK_FRAMES, waiting.size))
                    other.write(target, frames, index++)
                    copied += frames.size
                    frames.clear()
                }
            }
            val chunks = chunks()
            for (part in parts) for (chunk in chunks) {
                val from = maxOf(part.first, chunk.firstFrame) - chunk.firstFrame
                val to = minOf(part.last, chunk.firstFrame + chunk.frames) - chunk.firstFrame
                if (from >= to) continue
                waiting += read(chunk).subList(from.toInt(), to.toInt())
                write(all = false)
            }
            write(all = true)
            target.flush()
            out.fd.sync()
        }
        return copied
    }

    fun frameCount(): Long = chunks().sumOf { it.frames.toLong() }

    fun length(): Long = file.length()

    private fun aad(index: Int, frames: Int) = "$blob:$index:$frames"

    companion object {
        fun isFine(file: File) = file.isFile && file.length() > HEADER
    }
}
