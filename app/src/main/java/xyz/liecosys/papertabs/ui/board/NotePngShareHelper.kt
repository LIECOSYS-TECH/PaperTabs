// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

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
        val cardBg = (if (isDark) PaperPalette.darkColorFromHex(note.colorHex) else PaperPalette.lightColorFromHex(note.colorHex)).toArgb()
        val inkColor = if (isDark) 0xFFF2EEE4.toInt() else 0xFF1E1D1A.toInt()
        val mutedColor = if (isDark) 0xFFABA596.toInt() else 0xFF575346.toInt()
        val borderColor = if (isDark) 0x33F2EEE4 else 0x281E1D1A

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
                    if (line.isChecked) "☑  " else "☐  "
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
            StaticLayout.Builder
                .obtain(fullText, 0, fullText.length, paint, innerWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
        }

        var contentHeight = cardMarginTop + pad + 24f
        if (titleLayout != null) {
            contentHeight += titleLayout.height + 24f
        }
        lineLayouts.forEach { layout ->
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

        lineLayouts.forEach { layout ->
            if (y + layout.height < totalHeight - pad) {
                canvas.save()
                canvas.translate(pad, y)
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

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        AppLockSession.suppressNextBackgroundLock = true
        context.startActivity(Intent.createChooser(shareIntent, "Share note as PNG"))
    }
}
