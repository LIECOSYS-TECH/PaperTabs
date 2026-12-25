// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.R
import android.content.Context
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
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.widget.WidgetTextRenderer
import java.io.File
import java.io.FileOutputStream

private const val BOX_INDENT = 52f

object NotePngShareHelper {

    fun cleanupTempFiles(context: Context) {
        val dir = File(context.cacheDir, "shared_notes")
        if (dir.exists()) {
            dir.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }

    fun shareNoteAsPng(context: Context, noteWithLines: NoteWithLines) {
        cleanupTempFiles(context)

        val note = noteWithLines.note
        val width = 960
        val pad = 56f
        val cardMarginTop = 36f
        val innerWidth = (width - pad * 2).toInt()

        val isDark = PaperPalette.isDarkThemeActive(context)
        val canvasBg = if (isDark) 0xFF181713.toInt() else 0xFFF5F1E4.toInt()
        val noteColor = PaperPalette.colorFromHex(note.colorHex, isDark)
        val cardBg = noteColor.toArgb()
        val inkColor = if (isDark) 0xFFF2EEE4.toInt() else 0xFF1E1D1A.toInt()
        val mutedColor = if (isDark) 0xFFC6BFB1.toInt() else 0xFF575346.toInt()
        val borderColor = PaperPalette.edgeOf(noteColor, isDark).toArgb()

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 46f
            typeface = WidgetTextRenderer.loadTypeface(context, bold = true)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 34f
            typeface = WidgetTextRenderer.loadTypeface(context, bold = false)
        }
        val checkedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 34f
            isStrikeThruText = true
            typeface = WidgetTextRenderer.loadTypeface(context, bold = false)
        }

        val titleLayout = if (note.title.isNotBlank()) {
            StaticLayout.Builder
                .obtain(note.title.trim(), 0, note.title.trim().length, titlePaint, innerWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
        } else null

        val lines = noteWithLines.sortedLines().filter { it.text.isNotBlank() }.take(30)
        var numCounter = 0
        val lineLayouts = lines.map { line ->
            val prefix = when (line.lineType) {
                NoteLineEntity.TYPE_CHECKBOX -> {
                    numCounter = 0
                    ""
                }
                NoteLineEntity.TYPE_BULLET -> {
                    numCounter = 0
                    "•  "
                }
                NoteLineEntity.TYPE_NUMBER -> {
                    numCounter++
                    "$numCounter. "
                }
                else -> {
                    numCounter = 0
                    ""
                }
            }
            val fullText = prefix + line.text
            val paint = if (line.isChecklist && line.isChecked) checkedPaint else bodyPaint
            val isBox = line.lineType == NoteLineEntity.TYPE_CHECKBOX
            val layout = StaticLayout.Builder
                .obtain(fullText, 0, fullText.length, paint, if (isBox) innerWidth - BOX_INDENT.toInt() else innerWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            layout to if (isBox) line.isChecked else null
        }

        var contentHeight = cardMarginTop + pad + 24f
        if (titleLayout != null) {
            contentHeight += titleLayout.height + 24f
        }
        lineLayouts.forEach { (layout, _) ->
            contentHeight += layout.height + 16f
        }
        if (titleLayout == null && lineLayouts.isEmpty()) {
            contentHeight += 80f
        }
        contentHeight += pad
        val totalHeight = contentHeight.toInt().coerceIn(420, 3200)

        val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(canvasBg)

        val cardRect = RectF(20f, cardMarginTop, width - 20f, totalHeight - 20f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, 40f, 40f, cardPaint)
        canvas.drawRoundRect(cardRect, 40f, 40f, borderPaint)

        val tapeW = 200f
        val tapeH = 44f
        val tapeRect = RectF(
            (width - tapeW) / 2f,
            cardMarginTop - tapeH / 2f,
            (width + tapeW) / 2f,
            cardMarginTop + tapeH / 2f
        )
        val tapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (isDark) 0xCC3A372E.toInt() else 0xCCFFFDF6.toInt() }
        val tapeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) 0x40CFC8B6 else 0x405A5038
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(tapeRect, 10f, 10f, tapePaint)
        canvas.drawRoundRect(tapeRect, 10f, 10f, tapeBorderPaint)

        var y = cardMarginTop + pad + 16f
        if (titleLayout != null) {
            canvas.save()
            canvas.translate(pad, y)
            titleLayout.draw(canvas)
            canvas.restore()
            y += titleLayout.height + 24f
        }

        lineLayouts.forEach { (layout, isTicked) ->
            if (y + layout.height < totalHeight - pad) {
                canvas.save()
                canvas.translate(pad, y)
                if (isTicked != null) {
                    drawBox(canvas, isTicked, layout.getLineBottom(0) / 2f, if (isTicked) mutedColor else bodyPaint.color)
                    canvas.translate(BOX_INDENT, 0f)
                }
                layout.draw(canvas)
                canvas.restore()
                y += layout.height + 16f
            }
        }

        val dir = File(context.cacheDir, "shared_notes").apply { mkdirs() }
        val outFile = File(dir, "papertabs_${note.id}.png")
        try {
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } finally {
            bitmap.recycle()
        }

        shareFile(context, outFile, "image/png")
    }

    private fun drawBox(canvas: Canvas, isTicked: Boolean, middle: Float, ink: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawRoundRect(2f, middle - 16f, 34f, middle + 16f, 8f, 8f, paint)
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
        shareFile(context, file, "text/plain")
        PaperSonarController.show(context.getString(R.string.shared_as_file))
    }

    private fun shareFile(context: Context, file: File, type: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        startSharing(
            context,
            Intent(Intent.ACTION_SEND)
                .setType(type)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    private fun startSharing(context: Context, intent: Intent) {
        AppLockSession.beginBriefExit()
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_note)))
    }
}
