// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.IdentityHashMap

class StoredSketch(val sketch: Sketch, val isDraft: Boolean, val saved: Sketch?)

object SketchFile {
    private const val MAGIC = 0x50544231
    private const val MAGIC_2 = 0x50544232
    private const val MOST_CONTOURS = 100_000
    private const val MOST_ITEMS = 200_000
    const val MOST_SPOTS = 1_000
    private const val MOST_CORNERS = 256
    const val MOST_POINTS = 400_000
    const val MOST_IMAGE_BYTES = 24L * 1024 * 1024

    fun write(sketch: Sketch, isDraft: Boolean = false, saved: Sketch? = null): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            val isNew = needsNew(sketch) || (saved != null && needsNew(saved))
            out.writeInt(if (isNew) MAGIC_2 else MAGIC)
            val images = IdentityHashMap<SketchImage, Int>()
            (sketch.items + saved?.items.orEmpty()).forEach { if (it is Photo && it.image !in images) images[it.image] = images.size }
            out.writeInt(images.size)
            images.entries.sortedBy { it.value }.forEach { (image, _) ->
                out.writeInt(image.width)
                out.writeInt(image.height)
                out.writeInt(image.bytes.size)
                out.write(image.bytes)
            }
            write(out, sketch, images, isNew)
            out.writeByte(if (!isDraft) 0 else if (saved == null) 1 else 2)
            if (isDraft && saved != null) write(out, saved, images, isNew)
        }
        return bytes.toByteArray()
    }

    private fun needsNew(sketch: Sketch) = sketch.board != 0 || sketch.items.any { it is Fill }

    private fun write(out: DataOutputStream, sketch: Sketch, images: Map<SketchImage, Int>, isNew: Boolean) {
        out.writeByte(sketch.paper.ordinal)
        if (isNew) out.writeInt(sketch.board)
        out.writeInt(sketch.spots.size)
        sketch.spots.forEach {
            out.writeDouble(it.x)
            out.writeDouble(it.y)
            out.writeDouble(it.scale)
            out.writeInt(it.number)
        }
        out.writeInt(sketch.items.size)
        sketch.items.forEach { item ->
            out.writeLong(item.id)
            when (item) {
                is Ink -> {
                    out.writeByte(1)
                    out.writeInt(item.color)
                    out.writeDouble(item.width)
                    out.writeBoolean(item.isMarker)
                    out.writeByte(item.dash.ordinal)
                    points(out, item.points)
                    out.writeBoolean(item.weights != null)
                    item.weights?.forEach(out::writeFloat)
                }
                is Shape -> {
                    out.writeByte(2)
                    out.writeByte(item.form.ordinal)
                    doubleArrayOf(item.x, item.y, item.ax, item.ay, item.bx, item.by, item.width, item.labelSize).forEach(out::writeDouble)
                    out.writeInt(item.corners.size)
                    item.corners.forEach(out::writeDouble)
                    out.writeInt(item.color)
                    out.writeInt(item.fill)
                    out.writeBoolean(item.isSolid)
                    out.writeByte(item.dash.ordinal)
                    text(out, item.label)
                }
                is Arrow -> {
                    out.writeByte(3)
                    doubleArrayOf(item.x1, item.y1, item.x2, item.y2, item.bend, item.width).forEach(out::writeDouble)
                    out.writeBoolean(item.hasStart)
                    out.writeBoolean(item.hasEnd)
                    out.writeInt(item.color)
                    out.writeByte(item.dash.ordinal)
                    out.writeLong(item.from)
                    out.writeLong(item.to)
                }
                is Words -> {
                    out.writeByte(4)
                    doubleArrayOf(item.x, item.y, item.size, item.wide, item.tall).forEach(out::writeDouble)
                    out.writeInt(item.color)
                    text(out, item.text)
                }
                is Photo -> {
                    out.writeByte(5)
                    doubleArrayOf(item.x, item.y, item.wide, item.tall).forEach(out::writeDouble)
                    out.writeInt(images.getValue(item.image))
                }
                is Fill -> {
                    out.writeByte(6)
                    out.writeInt(item.color)
                    out.writeInt(item.contours.size)
                    item.contours.forEach { points(out, it) }
                }
            }
            out.writeInt(item.rubs.size)
            item.rubs.forEach {
                out.writeDouble(it.width)
                points(out, it.points)
            }
        }
    }

    private fun text(out: DataOutputStream, text: String) {
        val bytes = text.toByteArray()
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    private fun points(out: DataOutputStream, points: DoubleArray) {
        out.writeInt(points.size / 2)
        out.writeDouble(points[0])
        out.writeDouble(points[1])
        for (i in points.indices) out.writeFloat((points[i] - points[i % 2]).toFloat())
    }

    fun read(bytes: ByteArray): StoredSketch? = runCatching {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        val magic = input.readInt()
        require(magic == MAGIC || magic == MAGIC_2)
        val isNew = magic == MAGIC_2
        val images = List(count(input, input.readInt(), 12)) {
            val width = input.readInt()
            val height = input.readInt()
            require(width > 0 && height > 0)
            SketchImage(ByteArray(count(input, input.readInt(), 1)).also(input::readFully), width, height)
        }
        val sketch = readSketch(input, images, isNew)
        val kind = input.readByte().toInt()
        StoredSketch(sketch, kind != 0, if (kind == 2) readSketch(input, images, isNew) else null)
    }.getOrNull()

    private fun count(input: DataInputStream, count: Int, each: Int): Int {
        if (count < 0 || count.toLong() * each > input.available()) throw IOException("damaged")
        return count
    }

    private fun real(input: DataInputStream) = input.readDouble().also { require(it.isFinite()) }

    private fun size(input: DataInputStream) = real(input).also { require(it >= 0) }

    private fun readSketch(input: DataInputStream, images: List<SketchImage>, isNew: Boolean): Sketch {
        val paper = Paper.entries[input.readByte().toInt()]
        val board = if (isNew) input.readInt() else 0
        val spots = List(count(input, input.readInt(), 28).also { require(it <= MOST_SPOTS) }) {
            Spot(real(input), real(input), real(input).also { require(it > 0) }, input.readInt())
        }
        val items = List(count(input, input.readInt(), 13).also { require(it <= MOST_ITEMS) }) { readItem(input, images) }
        return Sketch(items, spots, paper, board)
    }

    private fun readItem(input: DataInputStream, images: List<SketchImage>): SketchItem {
        val id = input.readLong()
        val item = when (input.readByte().toInt()) {
            1 -> {
                val color = input.readInt()
                val width = size(input)
                val isMarker = input.readBoolean()
                val dash = Dash.entries[input.readByte().toInt()]
                val points = readPoints(input)
                val weights = if (input.readBoolean()) FloatArray(points.size / 2) { input.readFloat().also { w -> require(w in 0f..4f) } } else null
                Ink(id, color, width, isMarker, points, weights, dash)
            }
            2 -> {
                val form = Form.entries[input.readByte().toInt()]
                val n = DoubleArray(8) { real(input) }
                val corners = DoubleArray(count(input, input.readInt(), 8).also { require(it <= MOST_CORNERS && it % 2 == 0) }) { real(input) }
                require(form != Form.Polygon || corners.size >= 6)
                Shape(
                    id, form, n[0], n[1], n[2], n[3], n[4], n[5], corners, input.readInt(), n[6], input.readInt(), input.readBoolean(),
                    Dash.entries[input.readByte().toInt()], text(input), n[7]
                )
            }
            3 -> {
                val n = DoubleArray(6) { real(input) }
                Arrow(
                    id, n[0], n[1], n[2], n[3], n[4], input.readBoolean(), input.readBoolean(), input.readInt(), n[5],
                    Dash.entries[input.readByte().toInt()], input.readLong(), input.readLong()
                )
            }
            4 -> {
                val n = DoubleArray(5) { real(input) }
                require(n[2] > 0)
                Words(id, n[0], n[1], color = input.readInt(), text = text(input), size = n[2], wide = n[3], tall = n[4])
            }
            5 -> {
                val n = DoubleArray(4) { real(input) }
                Photo(id, n[0], n[1], n[2], n[3], images[input.readInt()])
            }
            6 -> {
                val color = input.readInt()
                val contours = List(count(input, input.readInt(), 28).also { require(it in 1..MOST_CONTOURS) }) { readPoints(input).also { p -> require(p.size >= 6) } }
                Fill(id, color, contours)
            }
            else -> throw IOException("damaged")
        }
        val rubs = List(count(input, input.readInt(), 28)) {
            val width = size(input)
            Rub(readPoints(input), width)
        }
        return if (rubs.isEmpty()) item else item.rubbed(rubs)
    }

    private fun text(input: DataInputStream) = String(ByteArray(count(input, input.readInt(), 1)).also(input::readFully))

    private fun readPoints(input: DataInputStream): DoubleArray {
        val count = count(input, input.readInt(), 8)
        require(count > 0)
        val x = real(input)
        val y = real(input)
        return DoubleArray(count * 2) { (if (it % 2 == 0) x else y) + input.readFloat().also { f -> require(f.isFinite()) } }
    }
}
