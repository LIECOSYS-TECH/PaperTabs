// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.graphics.Canvas
import android.graphics.Paint
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

internal class PatternLine(
    private val x1: Double,
    private val y1: Double,
    private val x2: Double,
    private val y2: Double,
    private val width: Double,
    private val color: Int
) {
    fun draw(canvas: Canvas, view: SketchView, wide: Int, tall: Int) = canvas.drawLine(
        view.screenX(x1, wide.toDouble()).toFloat(), view.screenY(y1, tall.toDouble()).toFloat(),
        view.screenX(x2, wide.toDouble()).toFloat(), view.screenY(y2, tall.toDouble()).toFloat(),
        Paint(Paint.ANTI_ALIAS_FLAG).also {
            it.color = color
            it.strokeWidth = (width * view.scale).toFloat()
            it.strokeCap = Paint.Cap.ROUND
        }
    )

    fun svg(frame: Bounds, scale: Double) = String.format(
        Locale.ROOT,
        "<path d=\"M%.2f %.2fL%.2f %.2f\" stroke=\"#%06x\" stroke-opacity=\"%.2f\" stroke-width=\"%.2f\" stroke-linecap=\"round\"/>\n",
        (x1 - frame.left) * scale, (y1 - frame.top) * scale, (x2 - frame.left) * scale, (y2 - frame.top) * scale,
        color and 0xFFFFFF, (color ushr 24) / 255.0, width * scale
    )
}

internal object Pattern {
    private const val ACROSS = 24.0

    fun lines(sketch: Sketch, frame: Bounds): List<PatternLine> {
        if (sketch.paper == Paper.Plain) return emptyList()
        val step = max(frame.width, frame.height) / ACROSS
        val base = if (BoardColors.isDark(sketch.board)) WHITE_INK else BLACK_INK
        val out = ArrayList<PatternLine>()
        val left = ceil(frame.left / step).toLong()
        val right = floor(frame.right / step).toLong()
        val top = ceil(frame.top / step).toLong()
        val bottom = floor(frame.bottom / step).toLong()
        if (sketch.paper == Paper.Dots) {
            val color = (82 shl 24) or (base and 0xFFFFFF)
            for (row in top..bottom) for (column in left..right) out += PatternLine(
                column * step,
                row * step,
                column * step + step / 1_000,
                row * step,
                step * 0.09,
                color
            )
            return out
        }
        val color = (36 shl 24) or (base and 0xFFFFFF)
        for (row in top..bottom) out += PatternLine(frame.left, row * step, frame.right, row * step, step * 0.04, color)
        if (sketch.paper == Paper.Squares) {
            for (column in left..right) out += PatternLine(column * step, frame.top, column * step, frame.bottom, step * 0.04, color)
        }
        return out
    }
}
