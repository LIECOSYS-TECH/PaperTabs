// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.numberLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.brandDrawn
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTypefaces

private const val MAX_HEIGHT = 3_200f
private const val MAX_HEIGHT_WITH_PICTURES = 9_600f
private const val PICTURE_CORNER = 24f
private const val PICTURE_MAX_HEIGHT = 1_100f
private const val PAD = 72f
private const val GAP = 16f
private const val CARD_TOP = 44f
private const val CARD_SIDE = 28f
private const val CORNER = 44f
private const val TAPE_WIDTH = 200f
private const val TAPE_HEIGHT = 44f
private const val BOX_SIZE = 36f
private const val BOX_INDENT = 52f
private const val MARK_INDENT = 30f
private const val ROW_INDENT = 48f

private sealed interface DrawnLine {
    val height: Float

    class Picture(val bitmap: Bitmap, val width: Float, override val height: Float) : DrawnLine

    class Written(val layout: StaticLayout, val indent: Float, val mark: String?, val isTicked: Boolean?, val from: Float) : DrawnLine {
        override val height get() = layout.height.toFloat()
    }
}

internal class PictureColors(colorHex: String) {
    val note = PaperPalette.colorFromHex(colorHex)
    val isDark = PaperPalette.isDarkMode
    val canvas = PaperPalette.BoardCanvas.toArgb()
    val edge = PaperPalette.edgeOf(note).toArgb()
    val ink = PaperPalette.PrimaryInk.toArgb()
    val done = PaperPalette.CheckedTextInk.toArgb()
    val muted = PaperPalette.MutedOliveTaupe.toArgb()
    val tape = if (isDark) 0xCC3A372E.toInt() else 0xCCFFFDF6.toInt()
    val tapeEdge = if (isDark) 0x40CFC8B6 else 0x405A5038
}

internal class NotePicture(
    private val context: Context,
    private val item: NoteWithLines,
    private val colors: PictureColors,
    private val pictures: Map<String, Bitmap> = emptyMap()
) {
    private val font = AppSettings.apply { init(context) }.currentStyle.value
    private val scale = PaperTypefaces.scaleOf(font)
    private val bodyPaint = paint(34f, colors.ink)
    private val headingPaint = paint(37f, colors.ink, isBold = true)
    private val donePaint = paint(34f, colors.done).apply { isStrikeThruText = true }
    private val smallPaint = paint(26f, colors.muted)
    private val markPaint = paint(26f, colors.ink)
    private val innerWidth = (NOTE_PICTURE_WIDTH - PAD * 2).toInt()
    private val bottom = PAD + markPaint.textSize + GAP * 2
    private val title = item.note.title.trim().takeIf { it.isNotEmpty() }
        ?.let { layoutOf(it, paint(46f, colors.ink, isBold = true), innerWidth) }

    fun drawn(): Bitmap {
        val lines = item.sortedLines().filter { it.text.isNotBlank() || it.picture in pictures }
        val top = CARD_TOP + PAD + (title?.let { it.height + GAP * 1.5f } ?: 0f)
        val most = if (pictures.isEmpty()) MAX_HEIGHT else MAX_HEIGHT_WITH_PICTURES
        val fitting = thatFit(lines, top, most - CARD_SIDE - bottom - smallPaint.textSize * 1.5f)
        val left = lines.size - fitting.size
        val more = if (left > 0) context.resources.getQuantityString(R.plurals.more_lines, left, left) else null
        val moreHeight = if (more != null) smallPaint.textSize * 1.5f else 0f
        val height = (top + fitting.map { it.height + GAP }.sum() + moreHeight + bottom + CARD_SIDE).toInt()

        val bitmap = Bitmap.createBitmap(NOTE_PICTURE_WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawCard(canvas, height)
        title?.let { canvas.withTranslation(PAD, CARD_TOP + PAD) { it.draw(this) } }
        var y = top
        fitting.forEach { line ->
            drawLine(canvas, line, y)
            y += line.height + GAP
        }
        if (more != null) canvas.drawText(more, PAD, y + smallPaint.textSize, smallPaint)
        val name = context.getString(R.string.app_name)
        canvas.drawText(name, NOTE_PICTURE_WIDTH - PAD - markPaint.measureText(name), height - CARD_SIDE - PAD * 0.6f, markPaint)
        return bitmap
    }

    private fun paint(size: Float, ink: Int, isBold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        textSize = size * scale
        typeface = PaperTypefaces.of(context, font, isBold)
    }

    private fun layoutOf(text: String, paint: TextPaint, width: Int, rows: Int = Int.MAX_VALUE): StaticLayout {
        val shown = brandDrawn(context, text, colors.isDark, scale)
        return StaticLayout.Builder
            .obtain(shown, 0, shown.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setUseLineSpacingFromFallbacks(true)
            .setMaxLines(rows)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }

    private fun thatFit(lines: List<NoteLineEntity>, top: Float, room: Float): List<DrawnLine> {
        val numbers = numberLines(lines)
        val fitting = ArrayList<DrawnLine>()
        var height = top
        for ((index, line) in lines.withIndex()) {
            val picture = line.picture?.let(pictures::get)
            val drawn = if (picture != null) pictureLine(picture) else textLine(
                line,
                numbers[index],
                if (index == 0) room - height else null
            )
            if (index > 0 && height + drawn.height > room) break
            fitting += drawn
            height += drawn.height + GAP
        }
        return fitting
    }

    private fun pictureLine(picture: Bitmap): DrawnLine {
        val tall = innerWidth.toFloat() * picture.height / picture.width
        val share = (PICTURE_MAX_HEIGHT / tall).coerceAtMost(1f)
        return DrawnLine.Picture(picture, innerWidth * share, if (share < 1f) PICTURE_MAX_HEIGHT else tall)
    }

    private fun textLine(line: NoteLineEntity, number: Int, room: Float?): DrawnLine {
        val isBox = line.lineType == NoteLineEntity.TYPE_CHECKBOX || (line.isChecklist && line.lineType == NoteLineEntity.TYPE_TEXT)
        val mark = when {
            isBox -> null
            line.lineType == NoteLineEntity.TYPE_BULLET -> "\u2022"
            line.lineType == NoteLineEntity.TYPE_NUMBER -> "$number."
            else -> null
        }
        val indent = when {
            isBox -> BOX_INDENT
            mark != null -> maxOf(MARK_INDENT * scale, bodyPaint.measureText(mark) + 14f)
            else -> 0f
        }
        val from = if (line.isIndented) ROW_INDENT * scale else 0f
        val paint = when {
            isBox && line.isChecked -> donePaint
            line.lineType == NoteLineEntity.TYPE_HEADING -> headingPaint
            else -> bodyPaint
        }
        val rows = if (room == null) Int.MAX_VALUE else (room / paint.fontSpacing - 1).toInt().coerceAtLeast(1)
        return DrawnLine.Written(
            layoutOf(line.text, paint, innerWidth - (from + indent).toInt(), rows),
            indent,
            mark,
            line.isChecked.takeIf { isBox },
            from
        )
    }

    private fun drawCard(canvas: Canvas, height: Int) {
        canvas.drawColor(colors.canvas)
        val card = RectF(CARD_SIDE, CARD_TOP, NOTE_PICTURE_WIDTH - CARD_SIDE, height - CARD_SIDE)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.note.toArgb()
            setShadowLayer(16f, 0f, 6f, 0x40000000)
        }
        canvas.drawRoundRect(card, CORNER, CORNER, fill)
        canvas.drawRoundRect(card, CORNER, CORNER, outline(colors.edge, 3f))
        drawTape(canvas)
    }

    private fun drawLine(canvas: Canvas, line: DrawnLine, y: Float) = when (line) {
        is DrawnLine.Picture -> drawPicture(canvas, line.bitmap, (NOTE_PICTURE_WIDTH - line.width) / 2f, y, line.width, line.height)
        is DrawnLine.Written -> drawWritten(canvas, line, y)
    }

    private fun drawWritten(canvas: Canvas, line: DrawnLine.Written, y: Float) {
        val isRtl = line.layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT
        if (line.isTicked != null) canvas.withTranslation(if (isRtl) NOTE_PICTURE_WIDTH - PAD - BOX_SIZE - line.from else PAD + line.from, y) {
            drawBox(this, line.isTicked, line.layout.getLineBottom(0) / 2f, if (line.isTicked) colors.done else colors.ink)
        }
        if (line.mark != null) {
            val x = if (isRtl) NOTE_PICTURE_WIDTH - PAD - bodyPaint.measureText(line.mark) - line.from else PAD + line.from
            canvas.drawText(line.mark, x, y + line.layout.getLineBaseline(0), bodyPaint)
        }
        canvas.withTranslation(if (isRtl) PAD else PAD + line.from + line.indent, y) { line.layout.draw(this) }
    }

    private fun drawPicture(canvas: Canvas, picture: Bitmap, left: Float, top: Float, width: Float, height: Float) {
        val clip = Path().apply { addRoundRect(left, top, left + width, top + height, PICTURE_CORNER, PICTURE_CORNER, Path.Direction.CW) }
        canvas.withClip(clip) {
            drawBitmap(picture, null, RectF(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    private fun outline(ink: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    private fun drawTape(canvas: Canvas) {
        val tape = RectF(
            (NOTE_PICTURE_WIDTH - TAPE_WIDTH) / 2f,
            CARD_TOP - TAPE_HEIGHT / 2f,
            (NOTE_PICTURE_WIDTH + TAPE_WIDTH) / 2f,
            CARD_TOP + TAPE_HEIGHT / 2f
        )
        canvas.drawRoundRect(tape, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.tape })
        canvas.drawRoundRect(tape, 10f, 10f, outline(colors.tapeEdge, 2f))
    }

    private fun drawBox(canvas: Canvas, isTicked: Boolean, middle: Float, ink: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawRoundRect(2f, middle - 16f, 34f, middle + 16f, 11f, 11f, paint)
        if (isTicked) {
            canvas.drawLine(10f, middle + 1f, 16f, middle + 7f, paint)
            canvas.drawLine(16f, middle + 7f, 27f, middle - 7f, paint)
        }
    }
}
