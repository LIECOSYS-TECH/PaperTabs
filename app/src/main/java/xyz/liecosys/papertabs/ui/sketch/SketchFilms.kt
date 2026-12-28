// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.core.graphics.ColorUtils
import kotlin.math.floor
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView

internal class Film(val bitmap: Bitmap, val view: SketchView, val wide: Int, val tall: Int) {
    val shown = view.shown(wide.toDouble(), tall.toDouble())
    private val from = Rect(0, 0, wide, tall)

    fun place(view: SketchView, width: Double, height: Double, into: RectF) = into.set(
        view.screenX(shown.left, width).toFloat(), view.screenY(shown.top, height).toFloat(),
        view.screenX(shown.right, width).toFloat(), view.screenY(shown.bottom, height).toFloat()
    )

    fun draw(canvas: Canvas, view: SketchView, width: Double, height: Double, into: RectF, paint: Paint) {
        place(view, width, height, into)
        if (view.scale == this.view.scale) into.offsetTo(into.left.roundToInt().toFloat(), into.top.roundToInt().toFloat())
        canvas.drawBitmap(bitmap, from, into, paint)
    }
}

internal class Shown(
    val base: Film, val lift: Film?, val items: List<SketchItem>, val lifted: Set<Long>, val held: Set<Long>, val revision: Long, val isDark: Boolean,
    val width: Int, val height: Int, val tookMs: Long
) {
    val drawn: Map<Long, SketchItem> = items.filter { it.id !in lifted }.associateBy { it.id }
}

private class Overview(val film: Film, val items: List<SketchItem>, val isDark: Boolean)

private class Want(
    val items: List<SketchItem>, val lifted: Set<Long>, val held: Set<Long>, val revision: Long, val isDark: Boolean, val view: SketchView, val width: Int, val height: Int
)

internal class SketchFilms(context: Context, private val session: SketchSession) {
    private val painter = SketchPainter(context.applicationContext)
    private var spare: Bitmap? = null
    private var overview by mutableStateOf<Overview?>(null)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val place = RectF()
    var shown by mutableStateOf<Shown?>(null)
        private set

    private var countedFor: Pair<List<SketchItem>, Shown>? = null
    private var counted: List<SketchItem> = emptyList()

    fun missing(items: List<SketchItem>, shown: Shown): List<SketchItem> {
        val known = countedFor
        if (known != null && known.first === items && known.second === shown) return counted
        countedFor = items to shown
        counted = if (items === shown.items && shown.lifted.isEmpty()) emptyList() else items.filter { it.id !in shown.drawn }
        return counted
    }

    private fun wanted(isDark: Boolean): Want? {
        val view = session.view ?: return null
        val width = session.width.toInt()
        val height = session.height.toInt()
        if (width <= 0 || height <= 0) return null
        val want = Want(session.sketch.items, session.liftedIds, session.carried?.ids.orEmpty(), session.revision, isDark, view, width, height)
        val now = shown ?: return want
        if (now.items !== want.items || now.lifted != want.lifted || now.isDark != isDark || now.width != width || now.height != height) return want
        if (now.base.view == view) return null
        if (!session.isMoving) return want
        val ratio = view.scale / now.base.view.scale
        val closest = if (now.tookMs <= QUICK_MS) 1.12 else 1.6
        return want.takeIf { ratio !in 1 / closest..closest || !now.base.shown.holds(view.shown(width.toDouble(), height.toDouble())) }
    }

    suspend fun run(isDarkNow: () -> Boolean) {
        while (true) {
            val want = snapshotFlow { wanted(isDarkNow()) ?: Unit.takeIf { isOverviewOld(isDarkNow()) } }.filterNotNull().first()
            if (want is Want) {
                val old = shown?.base?.bitmap
                shown = withContext(Dispatchers.Default) { made(want) }
                spare = old
                withFrameNanos {}
                withFrameNanos {}
            } else {
                val items = session.sketch.items
                val isDark = isDarkNow()
                overview = withContext(Dispatchers.Default) { overviewOf(items, isDark) }
            }
        }
    }

    private fun isOverviewOld(isDark: Boolean): Boolean {
        val items = session.sketch.items
        val known = overview
        return !session.isMoving && items.isNotEmpty() && session.live == null && session.trail == null && (known == null || known.items !== items || known.isDark != isDark)
    }

    private fun made(want: Want): Shown {
        val from = System.nanoTime()
        val wide = (want.width * ROOM).toInt() / 2 * 2 + want.width % 2
        val tall = (want.height * ROOM).toInt() / 2 * 2 + want.height % 2
        val bitmap = spare?.takeIf { it.width == wide && it.height == tall }?.also { it.eraseColor(Color.TRANSPARENT) }
            ?: Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
        val base = Film(bitmap, want.view, wide, tall)
        painter.draw(Canvas(bitmap), if (want.lifted.isEmpty()) want.items else want.items.filter { it.id !in want.lifted }, want.view, wide.toFloat(), tall.toFloat(), want.isDark)
        val lift = if (want.held.isEmpty()) null else liftOf(want, base.shown)
        return Shown(base, lift, want.items, want.lifted, want.held, want.revision, want.isDark, want.width, want.height, (System.nanoTime() - from) / 1_000_000L)
    }

    private fun liftOf(want: Want, room: Bounds): Film? {
        val known = shown
        if (known?.lift != null && known.held == want.held && known.items === want.items && known.isDark == want.isDark) return known.lift
        val held = want.items.filter { it.id in want.held }
        val used = Bounds.of(held)?.grown(2 / want.view.scale) ?: return null
        val box = Bounds(max(used.left, room.left), max(used.top, room.top), min(used.right, room.right), min(used.bottom, room.bottom))
        if (box.width <= 0 || box.height <= 0) return null
        val wide = (box.width * want.view.scale).toInt().coerceIn(1, MOST_SIDE)
        val tall = (box.height * want.view.scale).toInt().coerceIn(1, MOST_SIDE)
        val view = SketchView(box.centerX, box.centerY, want.view.scale)
        val bitmap = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
        painter.draw(Canvas(bitmap), held, view, wide.toFloat(), tall.toFloat(), want.isDark)
        return Film(bitmap, view, wide, tall)
    }

    private val small = SketchPainter(context.applicationContext)

    private fun overviewOf(items: List<SketchItem>, isDark: Boolean): Overview? {
        val used = Bounds.of(items) ?: return null
        val scale = OVERVIEW_SIDE / max(used.width, used.height).coerceAtLeast(1e-9)
        val wide = (used.width * scale).toInt().coerceIn(1, OVERVIEW_SIDE)
        val tall = (used.height * scale).toInt().coerceIn(1, OVERVIEW_SIDE)
        val view = SketchView(used.centerX, used.centerY, scale)
        val bitmap = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888)
        small.draw(Canvas(bitmap), items, view, wide.toFloat(), tall.toFloat(), isDark)
        return Overview(Film(bitmap, view, wide, tall), items, isDark)
    }

    fun draw(canvas: Canvas, now: Shown, view: SketchView, width: Double, height: Double) {
        if (!now.base.shown.holds(view.shown(width, height))) overview?.takeIf { it.isDark == now.isDark }?.let {
            canvas.save()
            now.base.place(view, width, height, place)
            canvas.clipOutRect(place)
            it.film.draw(canvas, view, width, height, place, paint)
            canvas.restore()
        }
        now.base.draw(canvas, view, width, height, place, paint)
    }

    fun colorAt(x: Float, y: Float, paper: Int): Int {
        val now = shown ?: return paper
        val view = session.view ?: return paper
        val base = now.base
        val column = floor(base.view.screenX(view.worldX(floor(x) + 0.5, session.width), base.wide.toDouble())).toInt()
        val row = floor(base.view.screenY(view.worldY(floor(y) + 0.5, session.height), base.tall.toDouble())).toInt()
        if (column !in 0 until base.wide || row !in 0 until base.tall) return paper
        return ColorUtils.compositeColors(base.bitmap.getPixel(column, row), paper)
    }

    fun drawLift(canvas: Canvas, film: Film, view: SketchView, width: Double, height: Double) = film.draw(canvas, view, width, height, place, paint)

    private companion object {
        const val ROOM = 1.3
        const val QUICK_MS = 12L
        const val MOST_SIDE = 4_096
        const val OVERVIEW_SIDE = 900
    }
}
