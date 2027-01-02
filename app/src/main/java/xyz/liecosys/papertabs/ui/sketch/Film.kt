// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.runtime.getValue
import kotlin.math.roundToInt
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchView

internal class Film(private val soft: Bitmap?, val view: SketchView, val wide: Int, val tall: Int, private val onChip: Bitmap? = null) {
    val shown = view.shown(wide.toDouble(), tall.toDouble())
    val bytes = wide * tall * 4L
    private val from = Rect(0, 0, wide, tall)
    val bitmap: Bitmap by lazy { soft ?: checkNotNull(onChip).copy(Bitmap.Config.ARGB_8888, false) }

    fun place(view: SketchView, width: Double, height: Double, into: RectF) = into.set(
        view.screenX(shown.left, width).toFloat(), view.screenY(shown.top, height).toFloat(),
        view.screenX(shown.right, width).toFloat(), view.screenY(shown.bottom, height).toFloat()
    )

    fun draw(canvas: Canvas, view: SketchView, width: Double, height: Double, into: RectF, paint: Paint) {
        place(view, width, height, into)
        if (view.scale == this.view.scale) into.offsetTo(into.left.roundToInt().toFloat(), into.top.roundToInt().toFloat())
        canvas.drawBitmap(onChip?.takeIf { canvas.isHardwareAccelerated } ?: bitmap, from, into, paint)
    }
}

internal class Shown(
    val base: Film, val lift: Film?, val items: List<SketchItem>, val lifted: Set<Long>, val held: Set<Long>, val revision: Long, val isDark: Boolean,
    val width: Int, val height: Int, val tookMs: Long, val above: Film? =
        null, val layers: List<SketchItem> = emptyList(), val between: Film? = null, val split: Int? = null,
    val board: Int = 0
) {
    val layered: Set<Long> = if (layers.isEmpty()) emptySet() else layers.mapTo(HashSet()) { it.id }.also { it.retainAll(lifted) }
    val drawn: Map<Long, SketchItem> = items.filter { it.id !in lifted }.associateBy { it.id }
    val isWhole get() = lifted.isEmpty() && split == null
}

internal class Look(val board: Int, val isDark: Boolean, val width: Int, val height: Int) {
    fun isLike(other: Look) = board == other.board && isDark == other.isDark && width == other.width && height == other.height
}

internal class Kept(val film: Film, val items: List<SketchItem>, val look: Look, val tookMs: Long, val isAll: Boolean)

internal class Leg(val view: SketchView, val from: Double, val to: Double, val isGoal: Boolean)

internal class Job(val view: SketchView, val wide: Int, val tall: Int, val isAll: Boolean, val patches: Kept?)

internal class Want(
    val items: List<SketchItem>, val lifted: Set<Long>, val held: Set<Long>, val split: Int?, val board: Int, val revision: Long, val isDark: Boolean,
    val view: SketchView, val width: Int, val height: Int
)

internal class Source(val kept: Kept?)
