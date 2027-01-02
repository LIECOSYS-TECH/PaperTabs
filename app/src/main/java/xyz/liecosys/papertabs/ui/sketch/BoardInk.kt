// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.shownColor
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private val Wipe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
    xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
}
private val FirstPaint = Paint(Paint.FILTER_BITMAP_FLAG)
private val Under = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OVER) }

internal fun DrawScope.drawInk(session: SketchSession, films: SketchFilms, painter: SketchPainter, isDark: Boolean) =
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val view = session.view ?: return@drawIntoCanvas
        val crossing = session.crossing ?: return@drawIntoCanvas drawInk(native, view, session, films, painter, isDark)
        val share = (crossing.share.value * 255).roundToInt()
        native.saveLayerAlpha(null, 255 - share)
        films.drawWhole(native, crossing.from, crossing.view, size.width.toDouble(), size.height.toDouble())
        native.restore()
        native.saveLayerAlpha(null, share)
        drawInk(native, view, session, films, painter, isDark)
        native.restore()
    }

private fun DrawScope.drawInk(
    native: android.graphics.Canvas,
    view: SketchView,
    session: SketchSession,
    films: SketchFilms,
    painter: SketchPainter,
    isDark: Boolean
) {
    val items = session.sketch.items
    painter.board = session.sketch.board
    val now = films.shown
    val hidden = session.morphing?.hidden
    val live = session.trail
    val trails = if (live == null) session.trails else session.trails + live
    val pending = if (now == null) trails.filter { it === live } else trails.filter { it.revision > now.revision }
    if (live != null) session.trailSteps
    val lifted = session.liftedIds
    if (now == null) {
        session.firstLook?.takeIf { it.look.isDark == isDark && pending.isEmpty() }?.let {
            return it.film.draw(native, view, size.width.toDouble(), size.height.toDouble(), RectF(), FirstPaint)
        }
        if (pending.isNotEmpty()) native.saveLayer(null, null)
        painter.draw(
            native,
            session.items.filter { it.id != hidden && (it.id !in lifted || session.draft != null) },
            view,
            size.width,
            size.height,
            isDark
        )
    } else {
        val spreading = session.spreading?.takeIf { pending.isEmpty() && lifted.isEmpty() && now.lifted.isEmpty() }
        if (spreading != null) return films.drawSpreading(native, spreading, view, size.width.toDouble(), size.height.toDouble())
        val under = films.missing(items, now).filter {
            it is Fill && it.id !in lifted && it.id !in now.layered && !session.isOver(items, it)
        }
        if (under.isNotEmpty()) painter.draw(native, under, view, size.width, size.height, isDark)
        if (pending.isNotEmpty()) native.saveLayer(null, null)
        films.draw(native, now, view, size.width.toDouble(), size.height.toDouble(), painter)
        if (now.split != null) {
            session.live?.takeIf { it.isMarker }?.let { drawLive(native, session, it, painter, view, isDark) }
            val markers = films.missing(items, now).filter { it is Ink && it.isMarker }
            if (markers.isNotEmpty()) painter.draw(native, markers, view, size.width, size.height, isDark)
        }
        films.drawLayers(native, now, view, size.width, size.height, isDark, painter)
    }
    if (pending.isNotEmpty()) {
        pending.forEach { wipe(native, it, view, size.width, size.height) }
        native.saveLayer(null, Under)
        painter.drawKept(native, items, view, size.width, size.height, isDark)
        native.restore()
        native.restore()
    }
    if (now == null) return
    val missing = films.missing(items, now).filter {
        it.id !in lifted && it.id != hidden && it.id !in now.layered && it !is Fill && !(now.split != null && it is Ink && it.isMarker)
    }
    if (missing.isNotEmpty() && missing.sumOf { it.pointCount } < MOST_AT_ONCE) {
        painter.draw(native, missing, view, size.width, size.height, isDark)
    }
}

private fun DrawScope.drawLive(
    native: android.graphics.Canvas,
    session: SketchSession,
    pen: LivePen,
    painter: SketchPainter,
    view: SketchView,
    isDark: Boolean
) {
    session.liveSteps
    if (pen.isMarker) native.saveLayerAlpha(null, painter.markerAlpha(isDark))
    painter.draw(native, pen.inks(), view, size.width, size.height, isDark)
    if (pen.isMarker) native.restore()
}

private fun wipe(canvas: android.graphics.Canvas, trail: Trail, view: SketchView, width: Float, height: Float) {
    val points = trail.points
    val path = android.graphics.Path()
    for (i in 0 until points.size) {
        val x = view.screenX(points.x(i), width.toDouble()).toFloat()
        val y = view.screenY(points.y(i), height.toDouble()).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    Wipe.strokeWidth = (trail.radius * 2 * view.scale).toFloat()
    canvas.drawPath(path, Wipe)
}

internal fun DrawScope.drawMoving(
    session: SketchSession, films: SketchFilms, painter: SketchPainter, isDark: Boolean, accent: Color, paperColor: Color, morphed: Float
) {
    val view = session.view ?: return
    val typing = session.typing
    val morphing = session.morphing
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        session.typedItem?.takeIf { it.id == SketchSession.TYPED_ID || films.shown == null }?.let {
            painter.draw(native, listOf(it), view, size.width, size.height, isDark)
        }
        session.live?.takeUnless { it.isMarker && films.shown?.split != null }?.let { drawLive(native, session, it, painter, view, isDark) }
    }
    if (session.guides.isNotEmpty()) session.guides.forEach { line ->
        drawLine(
            accent, Offset(view.screenX(line.x1, size.width.toDouble()).toFloat(), view.screenY(line.y1, size.height.toDouble()).toFloat()),
            Offset(
                view.screenX(line.x2, size.width.toDouble()).toFloat(),
                view.screenY(line.y2, size.height.toDouble()).toFloat()
            ), 1.dp.toPx()
        )
    }
    fun at(x: Double, y: Double) =
        Offset(view.screenX(x, size.width.toDouble()).toFloat(), view.screenY(y, size.height.toDouble()).toFloat())
    if (morphing != null) {
        val share = PaperMotion.soft(morphed)
        val path = Path()
        for (i in 0 until morphing.from.size / 2) {
            val x = morphing.from[i * 2] + (morphing.to[i * 2] - morphing.from[i * 2]) * share
            val y = morphing.from[i * 2 + 1] + (morphing.to[i * 2 + 1] - morphing.from[i * 2 + 1]) * share
            at(x, y).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) }
        }
        if (morphing.isClosed && share > 0.6f) path.close()
        drawPath(
            path, Color(shownColor(morphing.color, isDark)),
            style = Stroke((morphing.width * view.scale).toFloat(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
    session.lasso?.let { loop ->
        val path = Path()
        for (i in 0 until loop.size / 2) at(loop[i * 2], loop[i * 2 + 1]).let {
            if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y)
        }
        path.close()
        drawPath(path, accent.copy(alpha = 0.1f))
        drawPath(
            path,
            accent,
            style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
        )
    }
    if (typing != null) {
        val item = session.typedItem
        val box = item?.bounds
        if (item !is Shape) {
            val x = if (box != null) at(box.right, box.top) else at(typing.x, typing.y)
            val bottom = if (box != null) at(box.right, box.bottom).y else at(typing.x, typing.y + typing.size * 1.3).y
            drawLine(accent, x + Offset(2.dp.toPx(), 0f), Offset(x.x + 2.dp.toPx(), bottom), 2.dp.toPx(), StrokeCap.Round)
        }
    }
    if (session.tool == SketchTool.Pick) drawChosen(session, view, accent, paperColor)
    session.rubbing?.let { (x, y) -> drawCircle(accent, SketchTools.rubber.dp.toPx(), Offset(x, y), style = Stroke(1.5.dp.toPx())) }
}

private fun DrawScope.drawChosen(session: SketchSession, view: SketchView, accent: Color, paper: Color) {
    val picked = session.picked
    if (picked.isEmpty()) return
    val carried = session.carried
    val frame = frameOf(session, picked, density, carried?.change) ?: return
    val turn = carried?.turn
    val middle = if (turn == null) Offset.Zero else Offset(
        view.screenX(turn.x, size.width.toDouble()).toFloat(),
        view.screenY(turn.y, size.height.toDouble()).toFloat()
    )
    rotate(if (turn == null) 0f else Math.toDegrees(turn.angle).toFloat(), middle) {
        val turnAt = frame.handles.firstOrNull { it.first == Handle.Turn }?.second
        if (turnAt != null) {
            val from = Offset(frame.left.toFloat(), frame.top.toFloat())
            drawRoundRect(
                accent, from, Size((frame.right - frame.left).toFloat(), (frame.bottom - frame.top).toFloat()), CornerRadius(4.dp.toPx()),
                Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
            )
            drawLine(
                accent,
                turnAt,
                Offset(
                    turnAt.x,
                    (if (turnAt.y <= frame.top) frame.top else if (turnAt.y >= frame.bottom) frame.bottom else frame.top).toFloat()
                ),
                1.5.dp.toPx()
            )
        }
        frame.handles.forEach { (handle, spot) ->
            when (handle) {
                Handle.Turn -> {
                    drawCircle(paper, 10.dp.toPx(), spot)
                    drawCircle(accent, 10.dp.toPx(), spot, style = Stroke(1.5.dp.toPx()))
                    val round = 4.5.dp.toPx()
                    drawArc(
                        accent,
                        -60f,
                        280f,
                        false,
                        Offset(spot.x - round, spot.y - round),
                        Size(round * 2, round * 2),
                        style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Handle.Wide -> {
                    val half = Size(6.dp.toPx(), 18.dp.toPx())
                    drawRoundRect(paper, Offset(spot.x - half.width / 2, spot.y - half.height / 2), half, CornerRadius(3.dp.toPx()))
                    drawRoundRect(
                        accent,
                        Offset(spot.x - half.width / 2, spot.y - half.height / 2),
                        half,
                        CornerRadius(3.dp.toPx()),
                        Stroke(1.5.dp.toPx())
                    )
                }
                else -> {
                    drawCircle(if (handle == Handle.Bend) accent else paper, 6.5.dp.toPx(), spot)
                    drawCircle(accent, 6.5.dp.toPx(), spot, style = Stroke(2.dp.toPx()))
                }
            }
        }
    }
}

private const val GRID_DP = 24.0
private const val MOST_AT_ONCE = 30_000
private const val GRID_INK = 0.2f

internal fun DrawScope.drawPaper(paper: Paper, view: SketchView, ink: Color, density: Float, strength: Float = 1f) {
    if (paper == Paper.Plain || strength < 0.02f) return
    val zoom = log2(view.scale / density)
    val level = floor(zoom)
    val near = (zoom - level).toFloat()
    val step = GRID_DP / 2.0.pow(level)
    val shown = view.shown(size.width.toDouble(), size.height.toDouble())
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        fun rows(step: Double): Pair<Double, Double> = floor(shown.top / step) to floor(shown.bottom / step) + 1
        fun columns(step: Double): Pair<Double, Double> = floor(shown.left / step) to floor(shown.right / step) + 1
        fun draw(step: Double, alpha: Float, onlyOdd: Boolean) {
            if (alpha < 0.02f) return
            paint.color = ink.copy(alpha = strength * alpha * if (paper == Paper.Dots) 1.6f * GRID_INK else GRID_INK * 0.7f).toArgb()
            val (top, bottom) = rows(step)
            val (left, right) = columns(step)
            if (paper == Paper.Dots) {
                paint.strokeWidth = 2.2f * density
                val points = FloatArray(((bottom - top + 1) * (right - left + 1) * 2).toInt())
                var size = 0
                var row = top
                while (row <= bottom) {
                    var column = left
                    while (column <= right) {
                        if (!onlyOdd || row % 2 != 0.0 || column % 2 != 0.0) {
                            points[size++] = view.screenX(column * step, this.size.width.toDouble()).toFloat()
                            points[size++] = view.screenY(row * step, this.size.height.toDouble()).toFloat()
                        }
                        column++
                    }
                    row++
                }
                native.drawPoints(points, 0, size, paint)
                return
            }
            paint.strokeWidth = density
            var row = top
            while (row <= bottom) {
                if (!onlyOdd || row % 2 != 0.0) {
                    val y = view.screenY(row * step, size.height.toDouble()).toFloat()
                    native.drawLine(0f, y, size.width, y, paint)
                }
                row++
            }
            if (paper == Paper.Lines) return
            var column = left
            while (column <= right) {
                if (!onlyOdd || column % 2 != 0.0) {
                    val x = view.screenX(column * step, size.width.toDouble()).toFloat()
                    native.drawLine(x, 0f, x, size.height, paint)
                }
                column++
            }
        }
        draw(step, 1f, false)
        draw(step / 2, near * near, true)
    }
}
