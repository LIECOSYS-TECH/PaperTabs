// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class SketchFormat(val extension: String, val type: String) {
    Png("png", "image/png"), Pdf("pdf", "application/pdf"), Svg("svg", "image/svg+xml")
}

class ExportLook(val hasBackground: Boolean = true, val hasPattern: Boolean = false, val window: Bounds? = null, val side: Int = LARGE) {
    companion object {
        const val LARGE = 3_200
        const val SMALL = 1_600
    }
}

internal object SketchExport {
    private const val PAGE_SIDE = 1_400.0
    private const val PHOTO_SHARPNESS = 3.0
    private const val PHOTO_LEAST = 1_200.0
    private const val PHOTO_MOST = 4_096.0
    private const val SVG_SIDE = 1_000.0
    private const val LOCAL_SIDE = 1_000.0
    private const val WEIGHT_STEPS = 48f

    fun write(context: Context, sketch: Sketch, format: SketchFormat, look: ExportLook = ExportLook()): ByteArray = when (format) {
        SketchFormat.Svg -> svg(context, sketch, look).toByteArray()
        SketchFormat.Pdf -> pdf(context, sketch, look)
        SketchFormat.Png -> ByteArrayOutputStream().also { out ->
            val bitmap = SketchPicture.drawn(context, sketch, look.side, isDark = false, look = look)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            bitmap.recycle()
        }.toByteArray()
    }

    private class Line(val width: Double, val curves: List<DoubleArray>)

    private fun linesOf(traces: List<Trace>): List<Line> {
        val out = LinkedHashMap<Double, ArrayList<DoubleArray>>()
        traces.forEach { trace ->
            val weights = trace.curves.weights
            if (weights == null) {
                out.getOrPut(trace.width) { ArrayList() } += trace.curves.points
                return@forEach
            }
            fun weightAt(i: Int) = ((weights[i] + weights[i + 1]) / 2 * WEIGHT_STEPS).roundToInt() / WEIGHT_STEPS
            var from = 0
            for (i in 1..trace.curves.count) {
                if (i < trace.curves.count && weightAt(i) == weightAt(from)) continue
                out.getOrPut(trace.width * weightAt(from)) { ArrayList() } += trace.curves.points.copyOfRange(from * 6, i * 6 + 2)
                from = i
            }
        }
        return out.map { Line(it.key, it.value) }
    }

    private class Local(val x: Double, val y: Double, val grow: Double)

    private fun localOf(bounds: Bounds) = Local(bounds.centerX, bounds.centerY, LOCAL_SIDE / max(max(bounds.width, bounds.height), 1e-12))

    private fun number(value: Double): String {
        val text = String.format(Locale.ROOT, "%.3f", value)
        return text.trimEnd('0').trimEnd('.').let { if (it == "-0" || it.isEmpty()) "0" else it }
    }

    private fun hex(color: Int) = String.format(Locale.ROOT, "#%06x", color and 0xFFFFFF)

    private fun curvesText(out: StringBuilder, points: DoubleArray, local: Local) {
        fun place(i: Int) {
            out.append(number((points[i] - local.x) * local.grow)).append(' ').append(number((points[i + 1] - local.y) * local.grow))
        }
        out.append('M')
        place(0)
        for (i in 2 until points.size step 6) {
            out.append('C')
            place(i)
            out.append(' ')
            place(i + 2)
            out.append(' ')
            place(i + 4)
        }
    }

    private fun lines(out: StringBuilder, lines: List<Line>, local: Local, look: String) = lines.forEach { line ->
        out.append("<path d=\"")
        line.curves.forEach { curvesText(out, it, local) }
        out.append("\" stroke-width=\"").append(number(line.width * local.grow)).append("\" ").append(look).append("/>\n")
    }

    private fun svg(context: Context, sketch: Sketch, look: ExportLook): String {
        val frame = SketchPicture.framed(sketch, look)
        val scale = SVG_SIDE / max(frame.width, frame.height)
        val width = number(frame.width * scale)
        val height = number(frame.height * scale)
        val out = StringBuilder()
        out.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 $width $height\" width=\"$width\" height=\"$height\">\n")
        if (look.hasBackground) {
            out.append(
                "<rect width=\"$width\" height=\"$height\" fill=\"${hex(if (sketch.board != 0) sketch.board else SketchPicture.LIGHT_PAPER)}\"/>\n"
            )
        }
        if (look.hasPattern) Pattern.lines(sketch, frame).forEach { out.append(it.svg(frame, scale)) }
        val markerAlpha = if (BoardColors.isDark(sketch.board)) DARK_MARKER_ALPHA else MARKER_ALPHA
        fun seen(color: Int, name: String) = if (color ushr 24 == 255) "" else " $name=\"${number((color ushr 24) / 255.0)}\""
        sketch.items.forEachIndexed { index, item ->
            if (!item.bounds.touches(frame)) return@forEachIndexed
            val local = localOf(item.bounds)
            out.append(
                "<g transform=\"translate(${(local.x - frame.left) * scale} ${(local.y - frame.top) * scale}) scale(${scale / local.grow})${turned(item, local)}\""
            )
            if (item.rubs.isNotEmpty()) out.append(" mask=\"url(#r$index)\"")
            out.append(">\n")
            when (item) {
                is Ink -> {
                    val alpha = if (item.isMarker) " opacity=\"${number(markerAlpha / 255.0)}\"" else seen(item.color, "opacity")
                    lines(
                        out,
                        linesOf(item.traces),
                        local,
                        "fill=\"none\" stroke=\"${hex(item.color)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\"$alpha"
                    )
                }
                is Shape, is Arrow -> {
                    if (item is Shape && item.fill != 0) {
                        out.append("<path d=\"")
                        curvesText(out, item.outlines[0].points, local)
                        out.append("Z\" fill=\"${hex(item.fill)}\"")
                        val fill = (item.fill ushr 24) / 255.0 * if (item.isSolid) 1.0 else LIGHT_FILL_ALPHA / 255.0
                        if (fill < 1.0) out.append(" fill-opacity=\"${number(fill)}\"")
                        out.append("/>\n")
                    }
                    lines(
                        out, linesOf(item.traces), local,
                        "fill=\"none\" stroke=\"${hex(item.ink ?: BLACK_INK)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\"${seen(item.ink ?: BLACK_INK, "opacity")}"
                    )
                }
                is Fill -> {
                    out.append("<path d=\"")
                    item.contours.forEach { points ->
                        for (i in points.indices step 2) {
                            out.append(if (i == 0) 'M' else 'L')
                            out.append(number((points[i] - local.x) * local.grow)).append(' ').append(
                                number((points[i + 1] - local.y) * local.grow)
                            )
                        }
                        out.append('Z')
                    }
                    out.append("\" fill=\"${hex(item.color)}\"${seen(item.color, "fill-opacity")} fill-rule=\"evenodd\"/>\n")
                }
                is Words -> words(context, out, item, local)
                is Photo -> {
                    val type = if (item.image.bytes.size > 1 && item.image.bytes[1] == 'P'.code.toByte()) "image/png" else "image/jpeg"
                    out.append("<image x=\"${number((item.x - local.x) * local.grow)}\" y=\"${number((item.y - local.y) * local.grow)}\"")
                    out.append(
                        " width=\"${number(item.wide * local.grow)}\" height=\"${number(item.tall * local.grow)}\" preserveAspectRatio=\"none\""
                    )
                    if (item.extra.strength != 255) out.append(" opacity=\"${number(item.extra.strength / 255.0)}\"")
                    out.append(" href=\"data:$type;base64,").append(
                        Base64.encodeToString(item.image.bytes, Base64.NO_WRAP)
                    ).append("\"/>\n")
                }
            }
            if (item.rubs.isNotEmpty()) {
                out.append("<mask id=\"r$index\" maskUnits=\"userSpaceOnUse\" x=\"-600\" y=\"-600\" width=\"1200\" height=\"1200\">")
                out.append("<rect x=\"-600\" y=\"-600\" width=\"1200\" height=\"1200\" fill=\"#fff\"/>\n")
                val rubbed = item.rubs.map { Trace(Curves.through(it.points, null), it.width) }
                lines(out, linesOf(rubbed), local, "fill=\"none\" stroke=\"#000\" stroke-linecap=\"round\" stroke-linejoin=\"round\"")
                out.append("</mask>\n")
            }
            out.append("</g>\n")
            if (item is Shape) item.words?.let { label ->
                val place = Local(label.x, label.y, LOCAL_SIDE / max(label.wide, 1e-12))
                out.append(
                    "<g transform=\"translate(${(place.x - frame.left) * scale} ${(place.y - frame.top) * scale}) scale(${scale / place.grow})${turned(label, place)}\">\n"
                )
                words(context, out, label, place)
                out.append("</g>\n")
            }
        }
        return out.append("</svg>\n").toString()
    }

    private fun turned(item: SketchItem, local: Local): String {
        val (x, y) = when (item) {
            is Words -> item.middleX to item.middleY
            is Photo -> item.middleX to item.middleY
            else -> return ""
        }
        if (item.extra.angle == 0.0 && !item.extra.isMirrored) return ""
        val across = number((x - local.x) * local.grow)
        val down = number((y - local.y) * local.grow)
        val mirror = if (item.extra.isMirrored) " scale(-1 1)" else ""
        return " translate($across $down) rotate(${number(Math.toDegrees(item.extra.angle))})$mirror translate(${number((local.x - x) * local.grow)} ${number((local.y - y) * local.grow)})"
    }

    private fun words(context: Context, out: StringBuilder, words: Words, local: Local) {
        val layout = SketchText.layout(context, words, words.color, isDark = false)
        val look = "fill=\"${hex(words.color)}\""
        if (words.text.none { it.isSurrogate() }) {
            SketchText.traced(words, layout).groupBy({ it.first }, { it.second }).forEach { (color, pieces) ->
                out.append("<path fill=\"${hex(color)}\" d=\"")
                pieces.flatten().forEach { points ->
                    for (i in points.indices step 2) {
                        out.append(if (i == 0) 'M' else 'L')
                        out.append(number((points[i] - local.x) * local.grow)).append(' ').append(
                            number((points[i + 1] - local.y) * local.grow)
                        )
                    }
                    out.append('Z')
                }
                out.append("\"/>\n")
            }
            return
        }
        val unit = words.size / SketchText.DRAWN_SIZE
        val top = SketchText.top(words, layout)
        for (line in 0 until layout.lineCount) {
            val text = layout.text.substring(layout.getLineStart(line), layout.getLineVisibleEnd(line))
            out.append("<text x=\"${number((words.x + layout.getLineLeft(line) * unit - local.x) * local.grow)}\"")
            out.append(" y=\"${number((top + layout.getLineBaseline(line) * unit - local.y) * local.grow)}\"")
            out.append(" font-size=\"${number(layout.paint.textSize * unit * local.grow)}\" font-family=\"sans-serif\" $look>")
            out.append(text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")).append("</text>\n")
        }
    }

    private fun pathOf(curves: List<DoubleArray>, local: Local, isClosed: Boolean = false) = Path().apply {
        fun x(value: Double) = ((value - local.x) * local.grow).toFloat()
        fun y(value: Double) = ((value - local.y) * local.grow).toFloat()
        curves.forEach { p ->
            moveTo(x(p[0]), y(p[1]))
            for (i in 2 until p.size step 6) cubicTo(x(p[i]), y(p[i + 1]), x(p[i + 2]), y(p[i + 3]), x(p[i + 4]), y(p[i + 5]))
            if (isClosed) close()
        }
    }

    private fun pdf(context: Context, sketch: Sketch, look: ExportLook): ByteArray {
        val frame = SketchPicture.framed(sketch, look)
        val scale = PAGE_SIDE / max(frame.width, frame.height)
        val document = PdfDocument()
        try {
            val info = PdfDocument.PageInfo.Builder(
                (frame.width * scale).roundToInt().coerceAtLeast(1), (frame.height * scale).roundToInt().coerceAtLeast(1), 1
            ).create()
            val page = document.startPage(info)
            page(context, page.canvas, sketch, frame, scale, look)
            document.finishPage(page)
            return ByteArrayOutputStream().also(document::writeTo).toByteArray()
        } finally {
            document.close()
        }
    }

    internal fun sampleFor(width: Int, drawn: Double): Int {
        val wanted = (drawn * PHOTO_SHARPNESS).coerceIn(PHOTO_LEAST, PHOTO_MOST)
        var sample = 1
        while (width / (sample * 2) >= wanted) sample *= 2
        return sample
    }

    private fun photo(item: Photo, drawn: Double) = BitmapFactory.decodeByteArray(
        item.image.bytes, 0, item.image.bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sampleFor(item.image.width, drawn) }
    )

    internal fun page(context: Context, canvas: Canvas, sketch: Sketch, frame: Bounds, scale: Double, look: ExportLook = ExportLook()) {
        fun placed(local: Local, draw: () -> Unit) {
            canvas.save()
            canvas.concat(Matrix().apply {
                setScale((scale / local.grow).toFloat(), (scale / local.grow).toFloat())
                postTranslate(((local.x - frame.left) * scale).toFloat(), ((local.y - frame.top) * scale).toFloat())
            })
            draw()
            canvas.restore()
        }
        fun around(x: Double, y: Double, extra: Extra, draw: () -> Unit) {
            canvas.save()
            val left = ((x - frame.left) * scale).toFloat()
            val top = ((y - frame.top) * scale).toFloat()
            canvas.rotate(Math.toDegrees(extra.angle).toFloat(), left, top)
            if (extra.isMirrored) canvas.scale(-1f, 1f, left, top)
            draw()
            canvas.restore()
        }
        fun words(words: Words) = around(words.middleX, words.middleY, words.extra) {
            val layout = SketchText.layout(context, words, words.color, isDark = false)
            placed(Local(words.x, SketchText.top(words, layout), SketchText.DRAWN_SIZE / words.size)) { layout.draw(canvas) }
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        if (sketch.board != 0 && look.hasBackground) canvas.drawColor(sketch.board)
        if (look.hasPattern) {
            val view = SketchView(frame.centerX, frame.centerY, scale)
            Pattern.lines(sketch, frame).forEach {
                it.draw(canvas, view, (frame.width * scale).roundToInt(), (frame.height * scale).roundToInt())
            }
        }
        val markerAlpha = if (BoardColors.isDark(sketch.board)) DARK_MARKER_ALPHA else MARKER_ALPHA
        sketch.items.forEach { item ->
            if (!item.bounds.touches(frame)) return@forEach
            when (item) {
                is Words -> words(item)
                is Photo -> photo(item, item.wide * scale)?.let { bitmap ->
                    val local = localOf(item.bounds)
                    around(item.middleX, item.middleY, item.extra) { placed(local) {
                        val wide = (item.wide * local.grow / 2).toFloat()
                        val tall = (item.tall * local.grow / 2).toFloat()
                        canvas.drawBitmap(
                            bitmap,
                            null,
                            RectF(-wide, -tall, wide, tall),
                            Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = item.extra.strength }
                        )
                    } }
                }
                else -> {
                    val local = localOf(item.bounds)
                    placed(local) {
                        item.rubs.forEach { rub ->
                            val rubbed = Path()
                            stroke.strokeWidth = (rub.width * local.grow).toFloat()
                            stroke.getFillPath(pathOf(listOf(Curves.through(rub.points, null).points), local), rubbed)
                            canvas.clipOutPath(rubbed)
                        }
                        if (item is Fill) {
                            val area = Path().apply {
                                fillType = Path.FillType.EVEN_ODD
                                item.contours.forEach { p ->
                                    for (i in p.indices step 2) {
                                        val x = ((p[i] - local.x) * local.grow).toFloat()
                                        val y = ((p[i + 1] - local.y) * local.grow).toFloat()
                                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                                    }
                                    close()
                                }
                            }
                            canvas.drawPath(area, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.color })
                        }
                        if (item is Shape && item.fill != 0) {
                            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.fill }
                            if (!item.isSolid) fill.alpha = LIGHT_FILL_ALPHA * fill.alpha / 255
                            canvas.drawPath(pathOf(listOf(item.outlines[0].points), local, isClosed = true), fill)
                        }
                        stroke.color = item.ink ?: BLACK_INK
                        if (item is Ink && item.isMarker) stroke.alpha = markerAlpha * stroke.alpha / 255
                        linesOf(item.traces).forEach { line ->
                            stroke.strokeWidth = (line.width * local.grow).toFloat()
                            canvas.drawPath(pathOf(line.curves, local), stroke)
                        }
                    }
                    if (item is Shape) item.words?.let(::words)
                }
            }
        }
    }
}
