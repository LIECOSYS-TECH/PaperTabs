// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.text.Layout
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import android.util.TypedValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.glance.ColorFilter
import androidx.glance.unit.ColorProvider
import java.security.MessageDigest
import kotlin.math.ceil
import kotlin.math.floor
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.brandDrawn
import xyz.liecosys.papertabs.ui.theme.PaperTypefaces

private const val CACHE_BYTES = 6 * 1024 * 1024
private const val MAX_CHARS = 2_000
private const val VARIATION_EMOJI = 0xFE0F

internal data class TextLook(
    val sizeSp: Float,
    val color: Color,
    val widthDp: Float,
    val maxLines: Int = 1,
    val isBold: Boolean = false,
    val isStruck: Boolean = false,
    val isCentered: Boolean = false
)

internal class TextPicture(
    val bitmap: Bitmap,
    val shown: String,
    private val color: Color,
    density: Float,
    val isFromRight: Boolean = false
) {
    val heightDp = bitmap.height / density
    val tint: ColorFilter?
        get() = if (bitmap.config == Bitmap.Config.ALPHA_8) ColorFilter.tint(ColorProvider(color)) else null
}

internal class PictureBudget(private var left: Int = BYTES) {
    fun takes(picture: TextPicture): Boolean {
        if (picture.bitmap.allocationByteCount > left) return false
        left -= picture.bitmap.allocationByteCount
        return true
    }

    companion object {
        const val BYTES = 2 * 1024 * 1024
    }
}

object WidgetTextRenderer {

    private val pictures = object : LruCache<String, TextPicture>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: TextPicture): Int = value.bitmap.allocationByteCount
    }

    internal val cachedBytes: Int get() = pictures.size()

    fun forget() = pictures.evictAll()

    internal fun draw(context: Context, text: String, look: TextLook): TextPicture {
        val metrics = context.resources.displayMetrics
        AppSettings.init(context)
        val style = AppSettings.currentStyle.value
        val sizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, look.sizeSp * PaperTypefaces.scaleOf(style), metrics)
        val typeface = PaperTypefaces.of(context, style, look.isBold)
        val key = "${sha256(text)}|${style.key}|$sizePx|${metrics.density}|$look"
        pictures.get(key)?.let { return it }
        val shown = text.take(MAX_CHARS)
        val drawn = brandDrawn(context, shown, night = look.color.luminance() > 0.5f, PaperTypefaces.scaleOf(style))
        return drawNew(shown, drawn, look, sizePx, metrics.density, typeface).also { pictures.put(key, it) }
    }

    private fun drawNew(text: String, drawn: CharSequence, look: TextLook, sizePx: Float, density: Float, face: Typeface): TextPicture {
        val hasColors = drawn is Spanned || hasEmoji(text)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (hasColors) look.color.toArgb() else android.graphics.Color.BLACK
            textSize = sizePx
            typeface = face
            isStrikeThruText = look.isStruck
        }
        val layout = StaticLayout.Builder
            .obtain(drawn, 0, drawn.length, paint, (look.widthDp * density).toInt().coerceAtLeast(32))
            .setAlignment(if (look.isCentered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setUseLineSpacingFromFallbacks(true)
            .setMaxLines(look.maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        val rows = 0 until layout.lineCount
        val left = floor(rows.minOfOrNull(layout::getLineLeft) ?: 0f)
        val right = ceil(rows.maxOfOrNull(layout::getLineRight) ?: 0f)
        val bitmap = Bitmap.createBitmap(
            (right - left).toInt().coerceAtLeast(0) + 4,
            layout.height + 4,
            if (hasColors) Bitmap.Config.ARGB_8888 else Bitmap.Config.ALPHA_8
        )
        Canvas(bitmap).apply {
            translate(-left + 1f, 2f)
            layout.draw(this)
        }
        val isFromRight = layout.lineCount > 0 && layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT
        return TextPicture(bitmap, shownText(text, layout), look.color, density, isFromRight)
    }

    private fun shownText(text: String, layout: StaticLayout): String {
        val last = layout.lineCount - 1
        if (last < 0 || layout.getEllipsisCount(last) == 0) return text
        return text.take(layout.getLineStart(last) + layout.getEllipsisStart(last)).trimEnd() + "\u2026"
    }

    internal fun drawBox(context: Context, isTicked: Boolean, color: Color, sizeDp: Float): TextPicture {
        val density = context.resources.displayMetrics.density
        val key = "box|$isTicked|$color|$sizeDp|$density"
        pictures.get(key)?.let { return it }
        val side = (sizeDp * density).toInt().coerceAtLeast(8)
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ALPHA_8)
        val line = side * 0.09f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = if (isTicked) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = line
        }
        Canvas(bitmap).apply {
            drawRoundRect(line, line, side - line, side - line, side * 0.32f, side * 0.32f, paint)
            if (isTicked) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = side * 0.11f
                paint.strokeCap = Paint.Cap.ROUND
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                drawLine(side * 0.27f, side * 0.52f, side * 0.43f, side * 0.68f, paint)
                drawLine(side * 0.43f, side * 0.68f, side * 0.74f, side * 0.33f, paint)
            }
        }
        return TextPicture(bitmap, "", color, density).also { pictures.put(key, it) }
    }

    internal fun hasEmoji(text: String): Boolean = text.codePoints().anyMatch {
        it == VARIATION_EMOJI || (it > 0x2000 && UCharacter.hasBinaryProperty(it, UProperty.EMOJI_PRESENTATION))
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
