// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.IdentityHashMap

class DamagedDrawing(cause: Throwable? = null) : Exception(cause)
class NewerDrawing : Exception()

class StoredSketch(val sketch: Sketch, val isDraft: Boolean, val saved: Sketch?, val original: ByteArray? = null) {
    val isPartial get() = original != null
}

object SketchFile {
    private const val FAMILY = 0x505442
    private const val MAGIC = 0x50544231
    private const val MAGIC_2 = 0x50544232
    private const val MAGIC_3 = 0x50544233

    private const val MUST_KNOW = 0
    private const val CAN_SKIP = 1
    private const val IMAGE = 1
    private const val DRAWING = 2
    private const val DRAFT = 3
    private const val BEFORE = 4
    private const val INK = 1
    private const val SHAPE = 2
    private const val ARROW = 3
    private const val WORDS = 4
    private const val PHOTO = 5
    private const val FILL = 6
    private const val PAPER = 64
    private const val BOARD = 65
    private const val SPOTS = 66
    private const val EXTRAS = 67
    private const val SPOT_NAMES = 68

    private const val HAS_LOCK = 1
    private const val HAS_GROUP = 2
    private const val HAS_ANGLE = 4
    private const val HAS_STRENGTH = 8
    private const val HAS_MIRROR = 16
    private const val HAS_BOLD = 32
    private const val HAS_SIDE = 64
    private const val HAS_FONT = 128
    private const val HAS_WRAP = 256
    private const val ALL_KNOWN = 511

    private const val MOST_CONTOURS = 100_000
    const val MOST_ITEMS = 200_000
    const val MOST_SPOTS = 1_000
    private const val MOST_CORNERS = 256
    const val MOST_POINTS = 400_000
    const val MOST_IMAGE_BYTES = 24L * 1024 * 1024

    fun write(sketch: Sketch, isDraft: Boolean = false, saved: Sketch? = null): ByteArray {
        val before = saved.takeIf { isDraft }
        val images = IdentityHashMap<SketchImage, Int>()
        (sketch.items + before?.items.orEmpty()).forEach { if (it is Photo && it.image !in images) images[it.image] = images.size }
        val inOrder = images.entries.sortedBy { it.value }.map { it.key }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            if (needsNew(sketch) || (before != null && needsNew(before))) {
                out.writeInt(MAGIC_3)
                inOrder.forEach { image ->
                    head(out, IMAGE, MUST_KNOW, 16 + image.bytes.size)
                    out.writeInt(images.getValue(image))
                    write(out, image)
                }
                part(out, DRAWING, MUST_KNOW) { writeParts(it, sketch, images) }
                if (isDraft) part(out, DRAFT, MUST_KNOW) { }
                if (before != null) part(out, BEFORE, MUST_KNOW) { writeParts(it, before, images) }
            } else {
                out.writeInt(MAGIC)
                out.writeInt(images.size)
                inOrder.forEach { write(out, it) }
                writeOld(out, sketch, images)
                out.writeByte(if (!isDraft) 0 else if (before == null) 1 else 2)
                if (before != null) writeOld(out, before, images)
            }
        }
        return bytes.toByteArray()
    }

    fun needsNew(sketch: Sketch) =
        sketch.board != 0 || sketch.items.any { it is Fill || !extraOf(it).isPlain } || sketch.spots.any { it.name.isNotEmpty() }

    private fun extraOf(item: SketchItem): Extra = if (item is Shape && item.label.isBlank()) item.extra.copy(
        angle = 0.0,
        isBold = false,
        side = Side.Start,
        font = ""
    ) else item.extra

    fun isNew(bytes: ByteArray) = bytes.size > 3 && String(bytes, 0, 4, Charsets.ISO_8859_1) != "PTB1"

    private fun write(out: DataOutputStream, image: SketchImage) {
        out.writeInt(image.width)
        out.writeInt(image.height)
        out.writeInt(image.bytes.size)
        out.write(image.bytes)
    }

    private fun head(out: DataOutputStream, type: Int, flag: Int, length: Int) {
        out.writeByte(type)
        out.writeByte(flag)
        out.writeInt(length)
    }

    private fun part(out: DataOutputStream, type: Int, flag: Int, content: (DataOutputStream) -> Unit) {
        val bytes = ByteArrayOutputStream()
        content(DataOutputStream(bytes))
        head(out, type, flag, bytes.size())
        bytes.writeTo(out)
    }

    private fun writeParts(out: DataOutputStream, sketch: Sketch, images: Map<SketchImage, Int>) {
        part(out, PAPER, CAN_SKIP) { it.writeByte(sketch.paper.number) }
        if (sketch.board != 0) part(out, BOARD, CAN_SKIP) { it.writeInt(sketch.board) }
        if (sketch.spots.isNotEmpty()) part(out, SPOTS, CAN_SKIP) { write(it, sketch.spots) }
        sketch.items.forEach { item -> part(out, typeOf(item), CAN_SKIP) { write(it, item, images) } }
        val extras = sketch.items.filter { !extraOf(it).isPlain }
        if (extras.isNotEmpty()) part(out, EXTRAS, CAN_SKIP) { writeExtras(it, extras) }
        val named = sketch.spots.withIndex().filter { it.value.name.isNotEmpty() }
        if (named.isNotEmpty()) part(out, SPOT_NAMES, CAN_SKIP) {
            it.writeInt(named.size)
            named.forEach { (index, spot) ->
                it.writeInt(index)
                text(it, spot.name)
            }
        }
    }

    private fun writeExtras(out: DataOutputStream, items: List<SketchItem>) {
        out.writeInt(items.size)
        items.forEach { item ->
            val extra = extraOf(item)
            out.writeLong(item.id)
            fun flag(isOn: Boolean, bit: Int) = if (isOn) bit else 0
            out.writeInt(
                flag(extra.isLocked, HAS_LOCK) or flag(extra.group != 0L, HAS_GROUP) or flag(extra.angle != 0.0, HAS_ANGLE) or flag(
                    extra.strength != 255,
                    HAS_STRENGTH
                ) or
                    flag(extra.isMirrored, HAS_MIRROR) or flag(extra.isBold, HAS_BOLD) or flag(extra.side != Side.Start, HAS_SIDE) or
                    flag(extra.font.isNotEmpty(), HAS_FONT) or flag(extra.isWrapped, HAS_WRAP)
            )
            if (extra.group != 0L) out.writeLong(extra.group)
            if (extra.angle != 0.0) out.writeDouble(extra.angle)
            if (extra.strength != 255) out.writeByte(extra.strength)
            if (extra.side != Side.Start) out.writeByte(extra.side.number)
            if (extra.font.isNotEmpty()) text(out, extra.font)
        }
    }

    private fun writeOld(out: DataOutputStream, sketch: Sketch, images: Map<SketchImage, Int>) {
        out.writeByte(sketch.paper.number)
        write(out, sketch.spots)
        out.writeInt(sketch.items.size)
        sketch.items.forEach { item ->
            out.writeLong(item.id)
            out.writeByte(typeOf(item))
            writeBody(out, item, images)
        }
    }

    private fun write(out: DataOutputStream, spots: List<Spot>) {
        out.writeInt(spots.size)
        spots.forEach {
            out.writeDouble(it.x)
            out.writeDouble(it.y)
            out.writeDouble(it.scale)
            out.writeInt(it.number)
        }
    }

    private fun typeOf(item: SketchItem) = when (item) {
        is Ink -> INK
        is Shape -> SHAPE
        is Arrow -> ARROW
        is Words -> WORDS
        is Photo -> PHOTO
        is Fill -> FILL
    }

    private fun write(out: DataOutputStream, item: SketchItem, images: Map<SketchImage, Int>) {
        out.writeLong(item.id)
        writeBody(out, item, images)
    }

    private fun writeBody(out: DataOutputStream, item: SketchItem, images: Map<SketchImage, Int>) {
        when (item) {
            is Ink -> {
                out.writeInt(item.color)
                out.writeDouble(item.width)
                out.writeBoolean(item.isMarker)
                out.writeByte(item.dash.number)
                points(out, item.points)
                out.writeBoolean(item.weights != null)
                item.weights?.forEach(out::writeFloat)
            }
            is Shape -> {
                out.writeByte(item.form.number)
                doubleArrayOf(item.x, item.y, item.ax, item.ay, item.bx, item.by, item.width, item.labelSize).forEach(out::writeDouble)
                out.writeInt(item.corners.size)
                item.corners.forEach(out::writeDouble)
                out.writeInt(item.color)
                out.writeInt(item.fill)
                out.writeBoolean(item.isSolid)
                out.writeByte(item.dash.number)
                text(out, item.label)
            }
            is Arrow -> {
                doubleArrayOf(item.x1, item.y1, item.x2, item.y2, item.bend, item.width).forEach(out::writeDouble)
                out.writeBoolean(item.hasStart)
                out.writeBoolean(item.hasEnd)
                out.writeInt(item.color)
                out.writeByte(item.dash.number)
                out.writeLong(item.from)
                out.writeLong(item.to)
            }
            is Words -> {
                doubleArrayOf(item.x, item.y, item.size, item.wide, item.tall).forEach(out::writeDouble)
                out.writeInt(item.color)
                text(out, item.text)
            }
            is Photo -> {
                doubleArrayOf(item.x, item.y, item.wide, item.tall).forEach(out::writeDouble)
                out.writeInt(images.getValue(item.image))
            }
            is Fill -> {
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

    fun read(bytes: ByteArray): StoredSketch = try {
        Reader(bytes).read()
    } catch (e: NewerDrawing) {
        throw e
    } catch (e: Exception) {
        throw DamagedDrawing(e)
    }

    private class Cut(bytes: ByteArray, from: Int, private val end: Int) : DataInputStream(ByteArrayInputStream(bytes, from, end - from)) {
        val at get() = end - available()
    }

    private class Reader(private val bytes: ByteArray) {
        private val images = HashMap<Int, SketchImage>()
        private var hasSkipped = false
        private var isUnknown = false

        fun read(): StoredSketch {
            val input = Cut(bytes, 0, bytes.size)
            val magic = input.readInt()
            val stored = when {
                magic == MAGIC || magic == MAGIC_2 -> readOld(input, magic == MAGIC_2)
                magic == MAGIC_3 -> readNew(input)
                magic ushr 8 == FAMILY && magic > MAGIC_3 -> throw NewerDrawing()
                else -> throw IOException("damaged")
            }
            return if (hasSkipped || isUnknown) StoredSketch(stored.sketch, stored.isDraft, stored.saved, bytes.copyOf()) else stored
        }

        private fun readOld(input: Cut, hasBoard: Boolean): StoredSketch {
            repeat(count(input, input.readInt(), 12)) { images[it] = image(input) }
            val sketch = oldSketch(input, hasBoard)
            val kind = input.readByte().toInt()
            return StoredSketch(sketch, kind != 0, if (kind == 2) oldSketch(input, hasBoard) else null)
        }

        private fun oldSketch(input: Cut, hasBoard: Boolean): Sketch {
            val paper = paper(input)
            val board = if (hasBoard) input.readInt() else 0
            val spots = spots(input)
            val items = ArrayList<SketchItem>()
            repeat(count(input, input.readInt(), 13).also { require(it <= MOST_ITEMS) }) {
                val id = input.readLong()
                item(input, id, input.readByte().toInt())?.let(items::add)
            }
            return Sketch(items, spots, paper, board)
        }

        private fun readNew(input: Cut): StoredSketch {
            var sketch: Sketch? = null
            var saved: Sketch? = null
            var isDraft = false
            parts(input) { type, part ->
                when (type) {
                    IMAGE -> part.readInt().let { id -> require(images.put(id, image(part)) == null) }
                    DRAWING -> sketch = newSketch(part).also { require(sketch == null) }
                    DRAFT -> isDraft = true
                    BEFORE -> saved = newSketch(part).also { require(saved == null) }
                    else -> return@parts false
                }
                true
            }
            require(isDraft || saved == null)
            return StoredSketch(requireNotNull(sketch), isDraft, saved)
        }

        private fun newSketch(input: Cut): Sketch {
            var paper = Paper.Dots
            var board = 0
            var spots = emptyList<Spot>()
            val items = ArrayList<SketchItem>()
            val extras = HashMap<Long, Extra>()
            val names = HashMap<Int, String>()
            parts(input) { type, part ->
                when (type) {
                    EXTRAS -> extras(part, extras)
                    SPOT_NAMES -> repeat(count(part, part.readInt(), 8)) { names[part.readInt()] = text(part) }
                    PAPER -> paper = paper(part)
                    BOARD -> board = part.readInt()
                    SPOTS -> spots = spots(part)
                    in INK..FILL -> {
                        val item = item(part, part.readLong(), type, knowsLength = true)
                        if (item == null) part.skipBytes(part.available()) else items += item
                        require(items.size <= MOST_ITEMS)
                    }
                    else -> return@parts false
                }
                true
            }
            val known = if (extras.isEmpty()) items else items.map { item -> extras[item.id]?.let(item::with) ?: item }
            val named = if (names.isEmpty()) spots else spots.mapIndexed { i, spot ->
                names[i]?.let { Spot(spot.x, spot.y, spot.scale, spot.number, it) } ?: spot
            }
            return Sketch(known, named, paper, board)
        }

        private fun extras(part: Cut, into: HashMap<Long, Extra>) {
            repeat(count(part, part.readInt(), 12)) {
                val id = part.readLong()
                val has = part.readInt()
                if (has and ALL_KNOWN != has) {
                    isUnknown = true
                    part.skipBytes(part.available())
                    return
                }
                into[id] = Extra(
                    isLocked = has and HAS_LOCK != 0,
                    group = if (has and HAS_GROUP != 0) part.readLong() else 0L,
                    angle = if (has and HAS_ANGLE != 0) real(part) else 0.0,
                    strength = if (has and HAS_STRENGTH != 0) part.readUnsignedByte() else 255,
                    isMirrored = has and HAS_MIRROR != 0,
                    isBold = has and HAS_BOLD != 0,
                    side = if (has and HAS_SIDE != 0) side(part) else Side.Start,
                    font = if (has and HAS_FONT != 0) text(part) else "",
                    isWrapped = has and HAS_WRAP != 0
                )
            }
        }

        private fun side(input: DataInputStream): Side {
            val number = input.readUnsignedByte()
            return Side.entries.firstOrNull { it.number == number } ?: Side.Start.also { isUnknown = true }
        }

        private fun parts(input: Cut, read: (Int, Cut) -> Boolean) {
            while (input.available() > 0) {
                val type = input.readUnsignedByte()
                val canSkip = input.readUnsignedByte() == CAN_SKIP
                val length = count(input, input.readInt(), 1)
                val part = Cut(bytes, input.at, input.at + length)
                input.skipBytes(length)
                isUnknown = false
                if (!read(type, part) || part.available() > 0 || isUnknown) {
                    if (!canSkip) throw NewerDrawing()
                    hasSkipped = true
                    isUnknown = false
                }
            }
        }

        private fun count(input: DataInputStream, count: Int, each: Int): Int {
            if (count < 0 || count.toLong() * each > input.available()) throw IOException("damaged")
            return count
        }

        private fun real(input: DataInputStream) = input.readDouble().also { require(it.isFinite()) }

        private fun size(input: DataInputStream) = real(input).also { require(it >= 0) }

        private fun image(input: DataInputStream): SketchImage {
            val width = input.readInt()
            val height = input.readInt()
            require(width > 0 && height > 0)
            return SketchImage(ByteArray(count(input, input.readInt(), 1)).also(input::readFully), width, height)
        }

        private fun paper(input: DataInputStream): Paper {
            val number = input.readUnsignedByte()
            return Paper.entries.firstOrNull { it.number == number } ?: Paper.Plain.also { isUnknown = true }
        }

        private fun dash(input: DataInputStream): Dash {
            val number = input.readUnsignedByte()
            return Dash.entries.firstOrNull { it.number == number } ?: Dash.Solid.also { isUnknown = true }
        }

        private fun spots(input: DataInputStream) = List(count(input, input.readInt(), 28).also { require(it <= MOST_SPOTS) }) {
            Spot(real(input), real(input), real(input).also { require(it > 0) }, input.readInt())
        }

        private fun item(input: DataInputStream, id: Long, type: Int, knowsLength: Boolean = false): SketchItem? {
            val item = when (type) {
                INK -> {
                    val color = input.readInt()
                    val width = size(input)
                    val isMarker = input.readBoolean()
                    val dash = dash(input)
                    val points = readPoints(input)
                    val weights = if (input.readBoolean()) FloatArray(points.size / 2) {
                        input.readFloat().also { w -> require(w in 0f..4f) }
                    } else null
                    Ink(id, color, width, isMarker, points, weights, dash)
                }
                SHAPE -> shape(input, id, knowsLength)
                ARROW -> {
                    val n = DoubleArray(6) { real(input) }
                    Arrow(
                        id, n[0], n[1], n[2], n[3], n[4], input.readBoolean(), input.readBoolean(), input.readInt(), n[5],
                        dash(input), input.readLong(), input.readLong()
                    )
                }
                WORDS -> {
                    val n = DoubleArray(5) { real(input) }
                    require(n[2] > 0)
                    Words(id, n[0], n[1], color = input.readInt(), text = text(input), size = n[2], wide = n[3], tall = n[4])
                }
                PHOTO -> {
                    val n = DoubleArray(4) { real(input) }
                    val image = images[input.readInt()]
                    require(image != null || knowsLength)
                    if (image == null) isUnknown = true
                    image?.let { Photo(id, n[0], n[1], n[2], n[3], it) }
                }
                FILL -> {
                    val color = input.readInt()
                    val contours = List(count(input, input.readInt(), 28).also { require(it in 1..MOST_CONTOURS) }) {
                        readPoints(input).also { p -> require(p.size >= 6) }
                    }
                    Fill(id, color, contours)
                }
                else -> throw IOException("damaged")
            }
            if (item == null && knowsLength) return null
            val rubs = List(count(input, input.readInt(), 28)) {
                val width = size(input)
                Rub(readPoints(input), width)
            }
            return if (rubs.isEmpty()) item else item?.rubbed(rubs)
        }

        private fun shape(input: DataInputStream, id: Long, knowsLength: Boolean): Shape? {
            val number = input.readUnsignedByte()
            val form = Form.entries.firstOrNull { it.number == number }
            if (form == null) isUnknown = true
            if (form == null && knowsLength) return null
            val n = DoubleArray(8) { real(input) }
            val corners = DoubleArray(count(input, input.readInt(), 8).also { require(it <= MOST_CORNERS && it % 2 == 0) }) { real(input) }
            require(form != Form.Polygon || corners.size >= 6)
            val color = input.readInt()
            val fill = input.readInt()
            val isSolid = input.readBoolean()
            val dash = dash(input)
            val label = text(input)
            if (form == null) return null
            return Shape(id, form, n[0], n[1], n[2], n[3], n[4], n[5], corners, color, n[6], fill, isSolid, dash, label, n[7])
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
}
