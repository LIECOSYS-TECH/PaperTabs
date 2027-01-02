// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.support

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer

object SketchParts {
    const val INK = 1
    const val SHAPE = 2
    const val PAPER = 64
    private const val IMAGE = 1
    private const val DRAWING = 2
    private const val HEAD = 6

    private class Part(val at: Int, val type: Int, val flag: Int, val body: ByteArray)

    private fun parts(bytes: ByteArray, from: Int, to: Int): List<Part> {
        val found = ArrayList<Part>()
        var at = from
        while (at < to) {
            val length = ByteBuffer.wrap(bytes).getInt(at + 2)
            found += Part(at, bytes[at].toInt() and 0xFF, bytes[at + 1].toInt(), bytes.copyOfRange(at + HEAD, at + HEAD + length))
            at += HEAD + length
        }
        return found
    }

    private fun made(type: Int, flag: Int, body: ByteArray) = ByteArrayOutputStream().also {
        DataOutputStream(it).run {
            writeByte(type)
            writeByte(flag)
            writeInt(body.size)
            write(body)
        }
    }.toByteArray()

    private fun inDrawing(bytes: ByteArray, edit: (ByteArray) -> ByteArray): ByteArray =
        parts(bytes, 4, bytes.size).fold(bytes.copyOf(4)) { file, part ->
            file + made(part.type, part.flag, if (part.type == DRAWING) edit(part.body) else part.body)
        }

    private fun edited(bytes: ByteArray, type: Int, edit: (ByteArray) -> ByteArray) = inDrawing(bytes) { drawing ->
        parts(drawing, 0, drawing.size).fold(ByteArray(0)) { all, part ->
            all + made(part.type, part.flag, if (part.type == type) edit(part.body) else part.body)
        }
    }

    fun add(bytes: ByteArray, type: Int, canSkip: Boolean, body: ByteArray) = inDrawing(bytes) {
        it + made(type, if (canSkip) 1 else 0, body)
    }

    fun addOutside(bytes: ByteArray, type: Int, canSkip: Boolean, body: ByteArray) = bytes + made(type, if (canSkip) 1 else 0, body)

    fun longer(bytes: ByteArray, type: Int, more: ByteArray) = edited(bytes, type) { it + more }

    fun change(bytes: ByteArray, type: Int, edit: (ByteBuffer) -> Unit) = edited(bytes, type) { body ->
        body.copyOf().also { edit(ByteBuffer.wrap(it)) }
    }

    fun mustKnow(bytes: ByteArray, type: Int) = inDrawing(bytes) { drawing ->
        parts(drawing, 0, drawing.size).fold(ByteArray(0)) { all, part ->
            all + made(part.type, if (part.type == type) 0 else part.flag, part.body)
        }
    }

    fun withoutImages(bytes: ByteArray) = parts(bytes, 4, bytes.size).fold(bytes.copyOf(4)) { file, part ->
        file + if (part.type == IMAGE) made(90, 1, part.body) else made(part.type, part.flag, part.body)
    }

    fun lengthPlaces(bytes: ByteArray): List<Int> = parts(bytes, 4, bytes.size).flatMap { part ->
        listOf(part.at + 2) + if (part.type == DRAWING) parts(
            part.body,
            0,
            part.body.size
        ).map { part.at + HEAD + it.at + 2 } else emptyList()
    }
}
