// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.components.brandDrawn
import android.content.ClipData
import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import androidx.core.graphics.withTranslation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.numberLines
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTypefaces

private const val WIDTH = 960
private const val MAX_HEIGHT = 3_200f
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

private class DrawnLine(val layout: StaticLayout, val indent: Float, val mark: String?, val isTicked: Boolean?)

object NotePngShareHelper {

    fun cleanupTempFiles(context: Context, olderThanMs: Long = 0L) {
        val before = System.currentTimeMillis() - olderThanMs
        val dir = File(context.cacheDir, "shared_notes")
        if (dir.exists()) {
            dir.listFiles()?.filter { olderThanMs == 0L || it.lastModified() <= before }?.forEach { runCatching { it.delete() } }
        }
    }

    suspend fun shareNoteAsPng(context: Context, noteWithLines: NoteWithLines) {
        val colors = PictureColors(noteWithLines.note.colorHex)
        val file = withContext(Dispatchers.Default) {
            cleanupTempFiles(context)
            val picture = draw(context, noteWithLines, colors)
            val dir = File(context.cacheDir, "shared_notes").apply { mkdirs() }
            val outFile = File(dir, "papertabs_${noteWithLines.note.id}.png")
            try {
                withContext(Dispatchers.IO) {
                    FileOutputStream(outFile).use { check(picture.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                }
            } finally {
                picture.recycle()
            }
            outFile
        }
        val title = noteWithLines.note.title.trim().takeUnless { it.isEmpty() || noteWithLines.note.isLocked }
        shareFile(context, file, "image/png", title ?: context.getString(R.string.app_name))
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

    internal fun draw(context: Context, noteWithLines: NoteWithLines, colors: PictureColors): Bitmap {
        FontStyleStore.init(context)
        val font = FontStyleStore.currentStyle.value
        val scale = PaperTypefaces.scaleOf(font)
        val regular = PaperTypefaces.of(context, font, isBold = false)
        fun paint(size: Float, ink: Int, face: Typeface = regular) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = size * scale
            typeface = face
        }

        val titlePaint = paint(46f, colors.ink, PaperTypefaces.of(context, font, isBold = true))
        val bodyPaint = paint(34f, colors.ink)
        val donePaint = paint(34f, colors.done).apply { isStrikeThruText = true }
        val smallPaint = paint(26f, colors.muted)
        val markPaint = paint(26f, colors.ink)
        val innerWidth = (WIDTH - PAD * 2).toInt()

        fun layoutOf(text: CharSequence, paint: TextPaint, width: Int, rows: Int = Int.MAX_VALUE) = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setUseLineSpacingFromFallbacks(true)
            .setMaxLines(rows)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

        val title = noteWithLines.note.title.trim().takeIf { it.isNotEmpty() }
            ?.let { layoutOf(brandDrawn(context, it, colors.isDark, scale), titlePaint, innerWidth) }
        val bottom = PAD + markPaint.textSize + GAP * 2
        var height = CARD_TOP + PAD + (title?.let { it.height + GAP * 1.5f } ?: 0f)
        val room = MAX_HEIGHT - CARD_SIDE - bottom - smallPaint.textSize * 1.5f

        val lines = noteWithLines.sortedLines().filter { it.text.isNotBlank() }
        val numbers = numberLines(lines)
        val drawn = ArrayList<DrawnLine>()
        for ((index, line) in lines.withIndex()) {
            val isBox = line.lineType == NoteLineEntity.TYPE_CHECKBOX || (line.isChecklist && line.lineType == NoteLineEntity.TYPE_TEXT)
            val mark = when {
                isBox -> null
                line.lineType == NoteLineEntity.TYPE_BULLET -> "\u2022"
                line.lineType == NoteLineEntity.TYPE_NUMBER -> "${numbers[index]}."
                else -> null
            }
            val indent = when {
                isBox -> BOX_INDENT
                mark != null -> maxOf(MARK_INDENT * scale, bodyPaint.measureText(mark) + 14f)
                else -> 0f
            }
            val paint = if (isBox && line.isChecked) donePaint else bodyPaint
            val rows = if (index == 0) ((room - height) / paint.fontSpacing - 1).toInt().coerceAtLeast(1) else Int.MAX_VALUE
            val layout = layoutOf(brandDrawn(context, line.text, colors.isDark, scale), paint, innerWidth - indent.toInt(), rows)
            if (index > 0 && height + layout.height > room) break
            drawn += DrawnLine(layout, indent, mark, line.isChecked.takeIf { isBox })
            height += layout.height + GAP
        }
        val left = lines.size - drawn.size
        val more = if (left > 0) context.resources.getQuantityString(R.plurals.more_lines, left, left) else null
        if (more != null) height += smallPaint.textSize * 1.5f
        val totalHeight = (height + bottom + CARD_SIDE).toInt()

        val bitmap = Bitmap.createBitmap(WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(colors.canvas)
        val card = RectF(CARD_SIDE, CARD_TOP, WIDTH - CARD_SIDE, totalHeight - CARD_SIDE)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.note.toArgb() }
        canvas.drawRoundRect(card, CORNER, CORNER, Paint(fill).apply { setShadowLayer(16f, 0f, 6f, 0x40000000) })
        canvas.drawRoundRect(card, CORNER, CORNER, outline(colors.edge, 3f))
        drawTape(canvas, colors)

        var y = CARD_TOP + PAD
        if (title != null) {
            canvas.withTranslation(PAD, y) { title.draw(this) }
            y += title.height + GAP * 1.5f
        }
        drawn.forEach { line ->
            val isRtl = line.layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT
            canvas.withTranslation(if (isRtl) WIDTH - PAD - BOX_SIZE else PAD, y) {
                if (line.isTicked != null) {
                    drawBox(this, line.isTicked, line.layout.getLineBottom(0) / 2f, if (line.isTicked) colors.done else colors.ink)
                }
            }
            if (line.mark != null) {
                val x = if (isRtl) WIDTH - PAD - bodyPaint.measureText(line.mark) else PAD
                canvas.drawText(line.mark, x, y + line.layout.getLineBaseline(0), bodyPaint)
            }
            canvas.withTranslation(if (isRtl) PAD else PAD + line.indent, y) { line.layout.draw(this) }
            y += line.layout.height + GAP
        }
        if (more != null) canvas.drawText(more, PAD, y + smallPaint.textSize, smallPaint)
        val name = context.getString(R.string.app_name)
        canvas.drawText(name, WIDTH - PAD - markPaint.measureText(name), totalHeight - CARD_SIDE - PAD * 0.6f, markPaint)
        return bitmap
    }

    private fun outline(ink: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    private fun drawTape(canvas: Canvas, colors: PictureColors) {
        val tape = RectF((WIDTH - TAPE_WIDTH) / 2f, CARD_TOP - TAPE_HEIGHT / 2f, (WIDTH + TAPE_WIDTH) / 2f, CARD_TOP + TAPE_HEIGHT / 2f)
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

    fun shareText(context: Context, text: String, fileName: String) {
        if (text.length <= TextLimits.MESSAGE_CHARS) {
            startSharing(context, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))
            return
        }
        cleanupTempFiles(context)
        val file = File(File(context.cacheDir, "shared_notes").apply { mkdirs() }, "$fileName.txt")
        file.writeText(text)
        shareFile(context, file, "text/plain", file.name)
        PaperSonarController.show(context.getString(R.string.shared_as_file))
    }

    private fun shareFile(context: Context, file: File, type: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        startSharing(
            context,
            Intent(Intent.ACTION_SEND)
                .setType(type)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_TITLE, title)
                .also { it.clipData = ClipData.newUri(context.contentResolver, title, uri) }
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    private fun startSharing(context: Context, intent: Intent) = leaveAppOnce {
        AppLockSession.beginBriefExit()
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_note)))
    }
}
