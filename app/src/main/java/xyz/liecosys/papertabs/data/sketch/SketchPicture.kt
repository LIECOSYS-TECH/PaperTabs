// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object SketchPicture {
    const val LIGHT_PAPER = 0xFFF5F1E4.toInt()
    const val DARK_PAPER = 0xFF191714.toInt()
    const val NOMINAL_SIDE = 2_560
    private const val MARGIN = 0.05
    private const val LONGEST = 3.0

    fun framed(sketch: Sketch, look: ExportLook = ExportLook()): Bounds {
        look.window?.let { return it }
        val used = sketch.used ?: return Bounds(-200.0, -150.0, 200.0, 150.0)
        val side = max(max(used.width, used.height), 1e-9)
        val wide = max(used.width, side / LONGEST)
        val tall = max(used.height, side / LONGEST)
        val margin = side * MARGIN
        return Bounds(
            used.centerX - wide / 2 - margin,
            used.centerY - tall / 2 - margin,
            used.centerX + wide / 2 + margin,
            used.centerY + tall / 2 + margin
        )
    }

    fun sizeOf(sketch: Sketch, side: Int = NOMINAL_SIDE, look: ExportLook = ExportLook()): Pair<Int, Int> {
        val frame = framed(sketch, look)
        val scale = side / max(frame.width, frame.height)
        return (frame.width * scale).roundToInt().coerceAtLeast(1) to (frame.height * scale).roundToInt().coerceAtLeast(1)
    }

    fun drawn(context: Context, sketch: Sketch, side: Int, isDark: Boolean, look: ExportLook = ExportLook()): Bitmap {
        val frame = framed(sketch, look)
        val (width, height) = sizeOf(sketch, side, look)
        return drawn(
            context,
            sketch,
            SketchView(frame.centerX, frame.centerY, min(width / frame.width, height / frame.height)),
            width,
            height,
            isDark,
            look
        )
    }

    fun drawn(
        context: Context,
        sketch: Sketch,
        view: SketchView,
        width: Int,
        height: Int,
        isDark: Boolean,
        look: ExportLook = ExportLook()
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        if (look.hasBackground) bitmap.eraseColor(if (sketch.board != 0) sketch.board else if (isDark) DARK_PAPER else LIGHT_PAPER)
        if (look.hasPattern) {
            Pattern.lines(sketch, view.shown(width.toDouble(), height.toDouble())).forEach { it.draw(Canvas(bitmap), view, width, height) }
        }
        val painter = SketchPainter(context, 0).also { it.board = sketch.board }
        val canvas = Canvas(bitmap)
        for (item in sketch.items) painter.draw(
            canvas,
            listOf(item.loose()),
            view,
            width.toFloat(),
            height.toFloat(),
            isDark && sketch.board == 0
        )
        return bitmap
    }
}
