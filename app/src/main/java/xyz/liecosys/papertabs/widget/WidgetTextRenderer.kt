// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle

object WidgetTextRenderer {

    private val typefaceCache = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

    fun loadTypeface(context: Context, bold: Boolean = false): Typeface {
        FontStyleStore.init(context)
        val style = FontStyleStore.currentStyle.value
        val key = "${style.key}:$bold"
        typefaceCache[key]?.let { return it }
        val resId = when (style) {
            PaperFontStyle.COMIC_NEUE -> if (bold) R.font.comic_neue_bold else R.font.comic_neue_regular
            PaperFontStyle.CLEAN_SANS -> if (bold) R.font.plus_jakarta_bold else R.font.plus_jakarta_regular
            PaperFontStyle.HANDWRITING -> if (bold) R.font.caveat_bold else R.font.caveat_regular
        }
        val tf = ResourcesCompat.getFont(context, resId) ?: Typeface.DEFAULT
        typefaceCache[key] = tf
        return tf
    }

    private val bitmapCache = object : android.util.LruCache<String, Bitmap>(48) {}

    fun renderTextBitmap(
        context: Context,
        text: String,
        textSizeSp: Float,
        color: Color,
        maxWidthDp: Float,
        maxLines: Int = 2,
        bold: Boolean = false,
        italic: Boolean = false,
        strikeThrough: Boolean = false
    ): Bitmap {
        val key = "$text|$textSizeSp|${color.toArgb()}|$maxWidthDp|$maxLines|$bold|$italic|$strikeThrough|${context.resources.displayMetrics.density}"
        synchronized(bitmapCache) { bitmapCache.get(key) }?.let { return it }
        val bmp = renderTextBitmapUncached(context, text, textSizeSp, color, maxWidthDp, maxLines, bold, italic, strikeThrough)
        synchronized(bitmapCache) { bitmapCache.put(key, bmp) }
        return bmp
    }

    private fun renderTextBitmapUncached(
        context: Context,
        text: String,
        textSizeSp: Float,
        color: Color,
        maxWidthDp: Float,
        maxLines: Int = 2,
        bold: Boolean = false,
        italic: Boolean = false,
        strikeThrough: Boolean = false
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val scaledDensity = context.resources.displayMetrics.scaledDensity
        val maxWidthPx = (maxWidthDp * density).toInt().coerceAtLeast(32)

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.copy(alpha = 1f).toArgb()
            this.textSize = textSizeSp * scaledDensity
            this.typeface = loadTypeface(context, bold)
            if (italic) {
                this.textSkewX = -0.2f
            }
            if (strikeThrough) {
                this.isStrikeThruText = true
            }
        }

        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, maxWidthPx)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

        var actualWidth = 1f
        for (i in 0 until layout.lineCount) {
            actualWidth = maxOf(actualWidth, layout.getLineWidth(i))
        }
        val bmpWidth = (actualWidth + 4f).toInt().coerceIn(2, maxWidthPx.coerceAtMost(720))
        val bmpHeight = (layout.height + 4).coerceIn(2, 260)

        val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(1f, 2f)
        layout.draw(canvas)
        return bitmap
    }

    fun renderCardBackgroundBitmap(
        context: Context,
        fillColor: Color,
        borderColor: Color,
        alpha: Float,
        cornerRadiusDp: Float = 16f,
        widthDp: Float = 320f,
        heightDp: Float = 240f
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val w = (widthDp * density).toInt().coerceAtLeast(64)
        val h = (heightDp * density).toInt().coerceAtLeast(64)
        val radiusPx = cornerRadiusDp * density
        val strokePx = 1.2f * density

        val insetPx = 5.5f * density
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = android.graphics.Color.argb((34 * alpha).toInt().coerceIn(8, 40), 30, 29, 26)
        }
        val shadowRect = RectF(
            insetPx + 1.5f * density,
            insetPx + 2f * density,
            w - insetPx + 0.5f * density,
            h - insetPx + 1.5f * density
        )
        canvas.save()
        canvas.rotate(-1.4f, w / 2f, h / 2f)
        canvas.drawRoundRect(shadowRect, radiusPx, radiusPx, shadowPaint)
        canvas.restore()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor.copy(alpha = alpha.coerceIn(0.05f, 1f)).toArgb()
        }
        val rect = RectF(insetPx, insetPx, w - insetPx, h - insetPx)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = borderColor.copy(alpha = (alpha * 0.6f).coerceIn(0.12f, 0.55f)).toArgb()
        }

        canvas.save()
        canvas.rotate(-1.4f, w / 2f, h / 2f)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, borderPaint)
        canvas.restore()
        return bitmap
    }
}
