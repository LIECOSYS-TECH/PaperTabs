// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.text.Layout
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.CharacterStyle
import kotlin.math.ceil
import kotlin.math.max
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.brandDrawn
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle
import xyz.liecosys.papertabs.ui.theme.PaperTypefaces

internal object SketchText {
    const val DRAWN_SIZE = 64f
    private const val TRACED_SIZE = 1000f
    private const val TRACE_ERROR = 0.05f

    fun fontOf(words: Words): PaperFontStyle =
        PaperFontStyle.entries.firstOrNull { it.key == words.extra.font } ?: AppSettings.currentStyle.value

    fun isRightToLeft(text: String) = TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(text, 0, text.length)

    private fun paint(context: Context, size: Float, color: Int, words: Words): TextPaint {
        val font = fontOf(words)
        return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            this.color = color
            textSize = size * PaperTypefaces.scaleOf(font)
            typeface = PaperTypefaces.of(context, font, isBold = words.extra.isBold)
        }
    }

    fun layout(context: Context, words: Words, color: Int, isDark: Boolean): StaticLayout {
        val text = brandDrawn(context, words.text, isDark, PaperTypefaces.scaleOf(fontOf(words)))
        val width = ceil(words.wide / words.size * DRAWN_SIZE).coerceIn(1.0, 100_000.0).toInt() + 1
        return StaticLayout.Builder.obtain(text, 0, text.length, paint(context, DRAWN_SIZE, color, words), width)
            .setAlignment(when {
                words.isCentered && words.extra.side == Side.Start -> Layout.Alignment.ALIGN_CENTER
                words.extra.side == Side.Middle -> Layout.Alignment.ALIGN_CENTER
                words.extra.side == Side.End -> Layout.Alignment.ALIGN_OPPOSITE
                else -> Layout.Alignment.ALIGN_NORMAL
            })
            .setUseLineSpacingFromFallbacks(true)
            .setIncludePad(false)
            .build()
    }

    fun measured(context: Context, words: Words, widest: Double): Words {
        val layout = layout(context, words.copy(wide = widest), words.color, false)
        val used = (0 until layout.lineCount).maxOfOrNull { layout.getLineMax(it) } ?: 0f
        val unit = words.size / DRAWN_SIZE
        return words.copy(
            wide = if (words.extra.isWrapped) widest else max((ceil(used) + 2) * unit, words.size / 2),
            tall = layout.height * unit
        )
    }

    fun top(words: Words, layout: StaticLayout) =
        if (words.isCentered) words.y - layout.height * words.size / DRAWN_SIZE / 2 else words.y

    fun canBeTraced(layout: StaticLayout) = layout.text.let { text ->
        (text !is Spanned || text.getSpans(0, text.length, Any::class.java).isEmpty()) && text.none { it.isSurrogate() }
    }

    fun contours(words: Words, layout: StaticLayout): List<DoubleArray> = traced(words, layout).flatMap { it.second }

    fun traced(words: Words, layout: StaticLayout): List<Pair<Int, List<DoubleArray>>> {
        val grow = TRACED_SIZE / DRAWN_SIZE
        val unit = words.size / TRACED_SIZE
        val top = top(words, layout)
        val paint = TextPaint(layout.paint).apply { textSize = layout.paint.textSize * grow }
        val all = ArrayList<Pair<Int, List<DoubleArray>>>()
        val text = layout.text
        for (line in 0 until layout.lineCount) {
            val end = layout.getLineVisibleEnd(line)
            var at = layout.getLineStart(line)
            while (at < end) {
                val next = (text as? Spanned)?.nextSpanTransition(at, end, CharacterStyle::class.java) ?: end
                val spans = (text as? Spanned)?.getSpans(at, next, CharacterStyle::class.java).orEmpty()
                val look = TextPaint(paint).also { spans.forEach { span -> span.updateDrawState(it) } }
                val left = if (
                    spans.isEmpty() &&
                    at == layout.getLineStart(line) &&
                    next == end
                ) layout.getLineLeft(line) else layout.getPrimaryHorizontal(at)
                val piece = text.subSequence(at, next).toString()
                all += look.color to outlines(words, piece, look, left * grow, layout.getLineBaseline(line) * grow, top, unit)
                at = next
            }
        }
        return all
    }

    private fun outlines(
        words: Words,
        text: String,
        paint: TextPaint,
        left: Float,
        base: Float,
        top: Double,
        unit: Double
    ): List<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        val path = Path()
        paint.getTextPath(text, 0, text.length, left, base, path)
        val measure = PathMeasure(path, true)
        do {
            val length = measure.length
            if (length <= 0f) continue
            val one = Path()
            measure.getSegment(0f, length, one, true)
            val points = one.approximate(TRACE_ERROR)
            val count = points.size / 3
            if (count > 2) {
                out += DoubleArray(count * 2) { i ->
                    val value = points[i / 2 * 3 + 1 + i % 2] * unit
                    if (i % 2 == 0) words.x + value else top + value
                }
            }
        } while (measure.nextContour())
        return out
    }
}
