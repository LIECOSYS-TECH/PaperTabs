// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.runtime.SideEffect
import xyz.liecosys.papertabs.data.sketch.SketchBucket
import xyz.liecosys.papertabs.data.sketch.Fill
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.snapshotFlow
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
import xyz.liecosys.papertabs.data.sketch.MARKER_ALPHA
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.shownColor
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val MORPH_MS = 260
private const val SPREAD_MS = 320

@Composable
internal fun boardIsDark(session: SketchSession) = PaperPalette.isDarkMode && session.sketch.board == 0

@Composable
internal fun SketchCanvas(session: SketchSession, onSnap: () -> Unit, onFull: () -> Unit, onNothing: () -> Unit, modifier: Modifier = Modifier) {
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
    val nothing by rememberUpdatedState(onNothing)
    LaunchedEffect(session.pouring) {
        val (x, y) = session.pouring ?: return@LaunchedEffect
        val view = session.view
        val color = SketchTools.bucket
        while (view != null) {
            val from = session.sketch
            val shown = view.shown(session.width, session.height)
            val done = withContext(Dispatchers.Default) { SketchBucket.pour(from.items, x, y, shown, density / view.scale, color, from.nextId) }
            if (from !== session.sketch) continue
            if (done == null) nothing() else session.poured(done, x, y)
            break
        }
        session.pouring = null
    }
    val spread = remember { Animatable(1f) }
    LaunchedEffect(session.spreading) {
        if (session.spreading == null) return@LaunchedEffect
        if (!isReduced) {
            spread.snapTo(0f)
            spread.animateTo(1f, tween(SPREAD_MS))
        }
        session.spreading = null
    }
    val snapped by rememberUpdatedState(onSnap)
    val full by rememberUpdatedState(onFull)
    val isDark = boardIsDark(session)
    val board = session.sketch.board
    val accent = PaperPalette.AccentTint
    val grid = if (board == 0) PaperPalette.PrimaryInk else tickOn(Color(board))
    val paperColor = if (board == 0) PaperPalette.BoardCanvas else Color(board)
    val description = pluralStringResource(R.plurals.drawing_holds, session.sketch.items.size, session.sketch.items.size)

    val films = remember(session, context) { SketchFilms(context, session) }
    val darkNow by rememberUpdatedState(isDark)
    SideEffect { session.colorAt = { x, y -> films.colorAt(x, y, paperColor.toArgb()) } }
    LaunchedEffect(films) { films.run { darkNow } }
    LaunchedEffect(films) { snapshotFlow { films.shown?.revision }.collect { if (it != null) session.filmed(it) } }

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
                    var isDrawing = !session.isViewOnly && touch.begin(down.position.x, down.position.y, down.uptimeMillis)
                    var isZooming = false
                    val before = session.view
                    var most = 1
                    var strayed = 0f
                    var swelled = 1f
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
                        if (event.changes.count { it.pressed } > if (session.isViewOnly) 0 else 1) {
                            if (isDrawing) touch.cancel()
                            isDrawing = false
                            isZooming = true
                            most = maxOf(most, event.changes.count { it.pressed })
                            val middle = event.calculateCentroid(useCurrent = false)
                            val now = session.view
                            if (middle.isSpecified && now != null) {
                                val pan = event.calculatePan()
                                val zoom = event.calculateZoom()
                                strayed += pan.getDistance()
                                swelled *= zoom
                                session.isZooming = true
                                session.view = now
                                    .zoomed(zoom.toDouble(), middle.x.toDouble(), middle.y.toDouble(), session.width, session.height)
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
                        time = event.changes.maxOf { it.uptimeMillis }
                        if (event.changes.none { it.pressed }) break
                    }
                    session.isZooming = false
                    val isStill = strayed < TAP_STRAY * density && swelled in 0.94f..1.06f && time - down.uptimeMillis < TAP_MS
                    if (isZooming && isStill && BoardOption.TapUndo.isOn) {
                        session.view = before
                        if (most == 2) session.undo() else session.redo()
                    }
                    if (isDrawing) touch.end(last.x, last.y, time)
                }
            }
    ) {
        Canvas(Modifier.matchParentSize()) {
            val view = session.view ?: return@Canvas
            drawRect(paperColor)
            drawPaper(session.sketch.paper, view, grid, density)
        }
        Canvas(Modifier.matchParentSize()) {
            decoded
            drawInk(session, films, painter, isDark, spread.value)
        }
        Canvas(Modifier.matchParentSize()) { drawMoving(session, films, painter, isDark, accent, paperColor, morph.value) }
        Magnifier(session, Modifier.matchParentSize())
    }
}

private const val TAP_MS = 260L
private const val TAP_STRAY = 10f

private val Wipe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
    xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
}
private val Under = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OVER) }

private fun DrawScope.drawInk(session: SketchSession, films: SketchFilms, painter: SketchPainter, isDark: Boolean, spread: Float) = drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    val view = session.view ?: return@drawIntoCanvas
    val items = session.sketch.items
    val now = films.shown
    val hidden = session.morphing?.hidden
    val live = session.trail
    val trails = if (live == null) session.trails else session.trails + live
    val pending = if (now == null) trails.filter { it === live } else trails.filter { it.revision > now.revision }
    if (live != null) session.trailSteps
    val spreading = session.spreading
    fun spread() {
        val fill = spreading?.fill ?: return
        val x = view.screenX(spreading.x, size.width.toDouble()).toFloat()
        val y = view.screenY(spreading.y, size.height.toDouble()).toFloat()
        val far = listOf(fill.bounds.left, fill.bounds.right).maxOf { abs(it - spreading.x) } + listOf(fill.bounds.top, fill.bounds.bottom).maxOf { abs(it - spreading.y) }
        native.save()
        native.clipPath(android.graphics.Path().apply {
            addCircle(x, y, (far * view.scale).coerceAtMost((size.width + size.height) * 2.0).toFloat() * PaperMotion.soft(spread), android.graphics.Path.Direction.CW)
        })
        painter.draw(native, listOf(fill), view, size.width, size.height, isDark)
        native.restore()
    }
    if (spreading?.isOver == false) spread()
    val under = if (now == null) emptyList() else films.missing(items, now).filter { it is Fill && it.id != spreading?.fill?.id && it.id !in session.liftedIds && !session.isOver(items, it) }
    if (under.isNotEmpty()) painter.draw(native, under, view, size.width, size.height, isDark)
    if (pending.isNotEmpty()) native.saveLayer(null, null)
    if (now == null) {
        val lifted = session.liftedIds
        painter.draw(native, items.filter { it.id !in lifted && it.id != hidden }, view, size.width, size.height, isDark)
    } else {
        films.draw(native, now, view, size.width.toDouble(), size.height.toDouble())
    }
    if (pending.isNotEmpty()) {
        pending.forEach { wipe(native, it, view, size.width, size.height) }
        native.saveLayer(null, Under)
        painter.drawKept(native, items, view, size.width, size.height, isDark)
        native.restore()
        native.restore()
    }
    if (spreading?.isOver == true) spread()
    if (now == null) return@drawIntoCanvas
    val lifted = session.liftedIds
    val dropped = session.dropped?.takeIf { it.revision > now.revision }?.carried?.ids.takeIf { now.lift != null }.orEmpty()
    val missing = films.missing(items, now).filter { it.id !in lifted && it.id != hidden && it.id !in dropped && it !in under }
    if (missing.isNotEmpty()) painter.draw(native, missing, view, size.width, size.height, isDark)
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

private fun DrawScope.drawMoving(
    session: SketchSession, films: SketchFilms, painter: SketchPainter, isDark: Boolean, accent: Color, paperColor: Color, morphed: Float
) {
    val view = session.view ?: return
    val typing = session.typing
    val morphing = session.morphing
    val now = films.shown
    val drawn = now?.drawn.orEmpty()
    val held = session.carried ?: session.dropped?.takeIf { now != null && it.revision > now.revision }?.carried
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        if (held != null && held.ids.none { it in drawn }) {
            val by = held.change
            val moved = SketchView(
                by.fromX + (view.x - by.toX) / by.scaleX, by.fromY + (view.y - by.toY) / by.scaleY, view.scale * by.scaleX
            )
            val lift = now?.lift?.takeIf { now.held == held.ids }
            if (lift != null) films.drawLift(native, lift, moved, size.width.toDouble(), size.height.toDouble())
            else if (session.carried != null) painter.draw(native, session.sketch.items.filter { it.id in held.ids }, moved, size.width, size.height, isDark)
            if (session.carried != null) painter.draw(native, held.arrows, view, size.width, size.height, isDark)
        }
        session.draft?.let { next ->
            val lifted = session.liftedIds
            painter.draw(native, next.filter { it.id in lifted && it.id !in drawn }, view, size.width, size.height, isDark)
        }
        session.typedItem?.takeIf { it.id !in drawn }?.let { painter.draw(native, listOf(it), view, size.width, size.height, isDark) }
        session.live?.let { pen ->
            session.liveSteps
            if (pen.isMarker) native.saveLayerAlpha(null, MARKER_ALPHA)
            painter.draw(native, pen.inks(), view, size.width, size.height, isDark)
            if (pen.isMarker) native.restore()
        }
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
    val least = PICK_ROOM.dp.toPx() / view.scale
    val handles = handlesOf(picked, least)
    if (handles.size == 4) {
        val box = pickBox(picked, least) ?: return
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
