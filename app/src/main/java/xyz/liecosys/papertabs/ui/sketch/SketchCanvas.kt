// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.shownColor
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val MORPH_MS = 260

@Composable
internal fun SketchCanvas(session: SketchSession, onSnap: () -> Unit, onFull: () -> Unit, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var decoded by remember { mutableIntStateOf(0) }
    val painter = remember(session, context) {
        SketchPainter(context) { work ->
            scope.launch {
                withContext(Dispatchers.Default) { work() }
                decoded++
            }
        }
    }
    val isReduced = rememberReducedMotion()
    val morph = remember { Animatable(1f) }
    LaunchedEffect(session.morphing) {
        if (session.morphing == null) return@LaunchedEffect
        if (!isReduced) {
            morph.snapTo(0f)
            morph.animateTo(1f, tween(MORPH_MS))
        }
        session.morphing = null
    }
    LaunchedEffect(session.flight) {
        val to = session.flight ?: return@LaunchedEffect
        val from = session.view
        if (from == null || isReduced) {
            session.view = to
        } else {
            val far = abs(ln(to.scale / from.scale))
            Animatable(0f).animateTo(1f, tween((320 + far * 60).toInt().coerceAtMost(1_100))) { session.view = from.toward(to, PaperMotion.soft(value).toDouble()) }
        }
        session.flight = null
    }
    val snapped by rememberUpdatedState(onSnap)
    val full by rememberUpdatedState(onFull)
    val isDark = PaperPalette.isDarkMode
    val accent = PaperPalette.AccentTint
    val grid = PaperPalette.PrimaryInk
    val paperColor = PaperPalette.BoardCanvas
    val description = pluralStringResource(R.plurals.drawing_holds, session.sketch.items.size, session.sketch.items.size)

    val hidden by remember(session) {
        derivedStateOf {
            buildSet {
                session.carried?.let { carried ->
                    addAll(carried.ids)
                    carried.arrows.forEach { add(it.id) }
                }
                session.morphing?.let { add(it.hidden) }
                session.typing?.id?.let { add(it) }
            }
        }
    }

    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { session.resize(it.width.toDouble(), it.height.toDouble(), density) }
            .semantics { contentDescription = description }
            .pointerInput(session) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (session.view == null) return@awaitEachGesture
                    session.flight = null
                    session.morphing = null
                    if (session.typing != null && session.tool != SketchTool.Type) session.finishTyping()
                    val touch = SketchTouch.of(session, density, { snapped() }, { full() })
                    var isDrawing = touch.begin(down.position.x, down.position.y, down.uptimeMillis)
                    var isZooming = false
                    var last = down.position
                    var time = down.uptimeMillis
                    down.consume()
                    while (true) {
                        val left = if (isDrawing) touch.holdLeft else null
                        val event = if (left == null) awaitPointerEvent() else withTimeoutOrNull(left) { awaitPointerEvent() }
                        if (event == null) {
                            touch.hold()
                            continue
                        }
                        if (event.changes.count { it.pressed } > 1) {
                            if (isDrawing) touch.cancel()
                            isDrawing = false
                            isZooming = true
                            val middle = event.calculateCentroid(useCurrent = false)
                            val now = session.view
                            if (middle.isSpecified && now != null) {
                                val pan = event.calculatePan()
                                session.view = now
                                    .zoomed(event.calculateZoom().toDouble(), middle.x.toDouble(), middle.y.toDouble(), session.width, session.height)
                                    .moved(pan.x.toDouble(), pan.y.toDouble())
                            }
                        } else if (!isZooming && isDrawing) {
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change != null) {
                                last = change.position
                                time = change.uptimeMillis
                                if (change.pressed) {
                                    change.historical.forEach { touch.move(it.position.x, it.position.y, it.uptimeMillis) }
                                    touch.move(last.x, last.y, time)
                                }
                            }
                        }
                        event.changes.forEach { it.consume() }
                        if (event.changes.none { it.pressed }) break
                    }
                    if (isDrawing) touch.end(last.x, last.y, time)
                }
            }
    ) {
        Canvas(Modifier.matchParentSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
            decoded
            val view = session.view ?: return@Canvas
            drawRect(paperColor)
            drawPaper(session.sketch.paper, view, grid, density)
            val items = session.items
            drawIntoCanvas { canvas ->
                painter.draw(canvas.nativeCanvas, if (hidden.isEmpty()) items else items.filter { it.id !in hidden }, view, size.width, size.height, isDark)
            }
        }
        Canvas(Modifier.matchParentSize()) { drawMoving(session, painter, isDark, accent, paperColor, morph.value) }
    }
}

private fun DrawScope.drawMoving(
    session: SketchSession, painter: SketchPainter, isDark: Boolean, accent: Color, paperColor: Color, morphed: Float
) {
    val view = session.view ?: return
    val typing = session.typing
    val carried = session.carried
    val morphing = session.morphing
    val items = session.items
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        if (carried != null) {
            val by = carried.change
            val moved = SketchView(
                by.fromX + (view.x - by.toX) / by.scaleX, by.fromY + (view.y - by.toY) / by.scaleY, view.scale * by.scaleX
            )
            painter.draw(native, items.filter { it.id in carried.ids }, moved, size.width, size.height, isDark)
            painter.draw(native, carried.arrows, view, size.width, size.height, isDark)
        }
        session.typedItem?.let { painter.draw(native, listOf(it), view, size.width, size.height, isDark) }
        session.live?.let { painter.draw(native, listOf(it), view, size.width, size.height, isDark) }
    }
    fun at(x: Double, y: Double) = Offset(view.screenX(x, size.width.toDouble()).toFloat(), view.screenY(y, size.height.toDouble()).toFloat())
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
        for (i in 0 until loop.size / 2) at(loop[i * 2], loop[i * 2 + 1]).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) }
        path.close()
        drawPath(path, accent.copy(alpha = 0.1f))
        drawPath(path, accent, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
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
    val by = session.carried?.change
    fun at(x: Double, y: Double) = Offset(
        view.screenX(by?.x(x) ?: x, size.width.toDouble()).toFloat().coerceIn(-1e6f, 1e6f),
        view.screenY(by?.y(y) ?: y, size.height.toDouble()).toFloat().coerceIn(-1e6f, 1e6f)
    )
    val handles = handlesOf(picked)
    if (handles.size == 4) {
        val box = Bounds.of(picked) ?: return
        val from = at(box.left, box.top)
        val to = at(box.right, box.bottom)
        drawRoundRect(
            accent, from, Size(to.x - from.x, to.y - from.y), CornerRadius(4.dp.toPx()),
            Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
        )
    }
    handles.forEach { (handle, place) ->
        val spot = at(place.first, place.second)
        drawCircle(if (handle == Handle.Bend) accent else paper, 6.5.dp.toPx(), spot)
        drawCircle(accent, 6.5.dp.toPx(), spot, style = Stroke(2.dp.toPx()))
    }
}

private const val GRID_DP = 24.0
private const val GRID_INK = 0.2f

private fun DrawScope.drawPaper(paper: Paper, view: SketchView, ink: Color, density: Float) {
    if (paper == Paper.Plain) return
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
            paint.color = ink.copy(alpha = alpha * if (paper == Paper.Dots) 1.6f * GRID_INK else GRID_INK * 0.7f).toArgb()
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
