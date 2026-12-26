// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Change
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Guess
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Outline
import xyz.liecosys.papertabs.data.sketch.Rub
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.ShapeGuess
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.Words

internal const val HOLD_MS = 420L
internal const val HANDLE_REACH = 22f
private const val HOLD_SLOP = 6f
private const val TAP_SLOP = 8f
private const val ATTACH_REACH = 22f
private const val SMOOTHING = 0.5f
private const val WEIGHT_EASING = 0.2f
private const val HEAVIEST = 1.25f
private const val LIGHTEST = 0.6f
private const val SPEED_THINNING = 0.4f
private const val MOST_IN_ONE = 4_000
private const val LIVE_ID = -1L

internal abstract class SketchTouch(protected val session: SketchSession, protected val density: Float) {
    protected val view get() = checkNotNull(session.view)
    protected fun worldX(x: Float) = view.worldX(x.toDouble(), session.width)
    protected fun worldY(y: Float) = view.worldY(y.toDouble(), session.height)

    open val holdLeft: Long? get() = null
    abstract fun begin(x: Float, y: Float, time: Long): Boolean
    abstract fun move(x: Float, y: Float, time: Long)
    open fun hold() {}
    abstract fun end(x: Float, y: Float, time: Long)
    open fun cancel() = session.dropLive()

    companion object {
        fun of(session: SketchSession, density: Float, onSnap: () -> Unit, onFull: () -> Unit): SketchTouch = when (session.tool) {
            SketchTool.Pen -> PenTouch(session, density, false, onSnap, onFull)
            SketchTool.Highlighter -> PenTouch(session, density, true, onSnap, onFull)
            SketchTool.Rubber -> RubTouch(session, density, onFull)
            SketchTool.Pick -> PickTouch(session, density)
            SketchTool.Type -> TypeTouch(session, density)
        }
    }
}

private class PenTouch(
    session: SketchSession, density: Float, private val isMarker: Boolean, private val onSnap: () -> Unit, private val onFull: () -> Unit
) : SketchTouch(session, density) {
    private val points = ArrayList<Double>()
    private val weights = ArrayList<Float>()
    private var smoothX = 0f
    private var smoothY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastTime = 0L
    private var weight = 1f
    private var restX = 0f
    private var restY = 0f
    private var far = 0f
    private var isDone = false

    private var restTime = 0L
    private var now = 0L
    private var isTried = false

    override val holdLeft get() = if (isMarker || isDone || isTried || far <= 24f * density) null else (HOLD_MS - (now - restTime)).coerceAtLeast(1L)

    private val width get() = (if (isMarker) SketchTools.marker else SketchTools.pen) * density / view.scale

    private fun ink(id: Long) = Ink(
        id, if (isMarker) SketchTools.markerColor else SketchTools.color, width, isMarker, points.toDoubleArray(), if (isMarker) null else weights.toFloatArray(),
        if (isMarker) Dash.Solid else SketchTools.dash
    )

    override fun begin(x: Float, y: Float, time: Long): Boolean {
        if (session.isFull) {
            onFull()
            return false
        }
        smoothX = x
        smoothY = y
        restX = x
        restY = y
        restTime = time
        now = time
        lastTime = time
        add(x, y)
        session.live = ink(LIVE_ID)
        return true
    }

    private fun add(x: Float, y: Float) {
        points += worldX(x)
        points += worldY(y)
        weights += weight
        lastX = x
        lastY = y
    }

    override fun move(x: Float, y: Float, time: Long) = move(x, y, time, SMOOTHING)

    private fun move(x: Float, y: Float, time: Long, ease: Float) {
        if (isDone) return
        now = time
        if (hypot(x - restX, y - restY) > HOLD_SLOP * density) {
            restX = x
            restY = y
            restTime = time
            isTried = false
        }
        smoothX += (x - smoothX) * ease
        smoothY += (y - smoothY) * ease
        val step = hypot(smoothX - lastX, smoothY - lastY)
        if (step < 2f) return
        far += step
        val speed = step / density / (time - lastTime).coerceAtLeast(1L)
        weight += ((HEAVIEST - speed * SPEED_THINNING).coerceIn(LIGHTEST, HEAVIEST) - weight) * WEIGHT_EASING
        lastTime = time
        add(smoothX, smoothY)
        if (points.size / 2 >= MOST_IN_ONE) {
            session.commit(session.sketch.items + ink(session.sketch.nextId))
            points.clear()
            weights.clear()
            add(smoothX, smoothY)
        }
        session.live = ink(LIVE_ID)
    }

    override fun hold() {
        isTried = true
        val rough = points.toDoubleArray()
        val guess = ShapeGuess.of(rough) ?: return
        val items = session.sketch.items
        val id = session.sketch.nextId
        val reach = ATTACH_REACH * density / view.scale
        val made: SketchItem
        val next: List<SketchItem>
        when (guess) {
            is Guess.Head -> {
                val arrow = items.lastOrNull { it is Arrow && SketchEdits.withHead(it, guess.x, guess.y, reach) != null } as? Arrow ?: return
                made = checkNotNull(SketchEdits.withHead(arrow, guess.x, guess.y, reach))
                next = items.map { if (it.id == arrow.id) made else it }
            }
            is Guess.Line -> {
                val line = Arrow(
                    id, guess.x1, guess.y1, guess.x2, guess.y2, guess.bend, guess.hasStart, guess.hasEnd, SketchTools.color, width, SketchTools.dash
                )
                made = SketchEdits.attached(line, items, reach)
                next = items + made
            }
            is Guess.Closed -> {
                made = Shape(
                    id, guess.form, guess.x, guess.y, guess.ax, guess.ay, guess.bx, guess.by, guess.corners, SketchTools.color, width, dash = SketchTools.dash
                )
                next = items + made
            }
        }
        isDone = true
        session.live = null
        session.commit(items + ink(id))
        val settled = SketchEdits.settled(next)
        session.commit(settled)
        session.morphing = morphOf(rough, settled.first { it.id == made.id }, SketchTools.color, width)
        onSnap()
    }

    override fun end(x: Float, y: Float, time: Long) {
        if (isDone) return
        move(x, y, time, 1f)
        val done = ink(session.sketch.nextId)
        session.live = null
        session.commit(session.sketch.items + done)
    }

    override fun cancel() {
        if (!isDone) session.live = null
    }
}

private const val MORPH_POINTS = 96

internal fun morphOf(rough: DoubleArray, made: SketchItem, color: Int, width: Double): Morphing {
    val isClosed = made is Shape
    val target = when (made) {
        is Shape -> made.body
        is Arrow -> made.shaft.flat(made.length / 200)
        else -> rough
    }
    val from = evenly(rough, MORPH_POINTS)
    var to = evenly(target, MORPH_POINTS)
    if (isClosed) {
        val clockwise = Outline.area(from) >= 0
        if (clockwise != Outline.area(to) >= 0) to = reversed(to)
        val near = (0 until MORPH_POINTS).minBy { hypot(to[it * 2] - from[0], to[it * 2 + 1] - from[1]) }
        to = DoubleArray(to.size) { to[(it + near * 2) % to.size] }
    } else if (hypot(to[0] - from[0], to[1] - from[1]) > hypot(to[to.size - 2] - from[0], to[to.size - 1] - from[1])) {
        to = reversed(to)
    }
    return Morphing(from, to, isClosed, made.id, color, width)
}

private fun reversed(points: DoubleArray) = DoubleArray(points.size) { points[points.size - 2 - (it - it % 2) + it % 2] }

private fun evenly(points: DoubleArray, count: Int): DoubleArray {
    val n = points.size / 2
    val along = DoubleArray(n)
    for (i in 1 until n) along[i] = along[i - 1] + hypot(points[i * 2] - points[i * 2 - 2], points[i * 2 + 1] - points[i * 2 - 1])
    val out = DoubleArray(count * 2)
    var at = 0
    for (k in 0 until count) {
        val want = along.last() * k / (count - 1)
        while (at < n - 2 && along[at + 1] < want) at++
        val span = along[minOf(at + 1, n - 1)] - along[at]
        val share = if (span > 0) ((want - along[at]) / span).coerceIn(0.0, 1.0) else 0.0
        val next = minOf(at + 1, n - 1)
        out[k * 2] = points[at * 2] + (points[next * 2] - points[at * 2]) * share
        out[k * 2 + 1] = points[at * 2 + 1] + (points[next * 2 + 1] - points[at * 2 + 1]) * share
    }
    return out
}

private class RubTouch(session: SketchSession, density: Float, private val onFull: () -> Unit) : SketchTouch(session, density) {
    private class Mark(val points: ArrayList<Double>, var lastStep: Int)

    private val marks = HashMap<Long, ArrayList<Mark>>()
    private val touched = HashSet<Long>()
    private var base = session.sketch.items
    private var lastX = 0f
    private var lastY = 0f
    private var step = 0

    override fun begin(x: Float, y: Float, time: Long): Boolean {
        if (session.isFull) {
            onFull()
            return false
        }
        lastX = x
        lastY = y
        rub(x, y)
        session.rubbing = x to y
        return true
    }

    override fun move(x: Float, y: Float, time: Long) {
        if (hypot(x - lastX, y - lastY) >= 2f) rub(x, y)
        session.rubbing = x to y
    }

    private fun rub(x: Float, y: Float) {
        val radius = SketchTools.rubber * density / view.scale
        val x1 = worldX(lastX)
        val y1 = worldY(lastY)
        val x2 = worldX(x)
        val y2 = worldY(y)
        val box = Bounds(minOf(x1, x2), minOf(y1, y2), max(x1, x2), max(y1, y2)).grown(radius)
        step++
        val changed = HashSet<Long>()
        base.forEach { item ->
            if (item !is Ink && item !is Shape && item !is Arrow) return@forEach
            if (!item.bounds.touches(box)) return@forEach
            val list = marks.getOrPut(item.id) { ArrayList() }
            val last = list.lastOrNull()
            if (last != null && last.lastStep == step - 1) {
                last.points += x2
                last.points += y2
                last.lastStep = step
            } else {
                list += Mark(arrayListOf(x1, y1, x2, y2), step)
            }
            if (item.id in touched || SketchEdits.isTouched(item, x1, y1, x2, y2, radius)) {
                touched += item.id
                changed += item.id
            }
        }
        lastX = x
        lastY = y
        if (changed.isEmpty()) return
        val before = session.draft ?: base
        session.draft = before.mapIndexed { index, item ->
            if (item.id !in changed) item else base[index].rubbed(base[index].rubs + marks.getValue(item.id).map { Rub(it.points.toDoubleArray(), radius * 2) })
        }
    }

    override fun end(x: Float, y: Float, time: Long) {
        move(x, y, time)
        session.rubbing = null
        val now = session.draft ?: return
        session.draft = null
        val gone = now.filter { it.id in touched && SketchEdits.isRubbedOut(it) }.mapTo(HashSet()) { it.id }
        session.commit(if (gone.isEmpty()) now else SketchEdits.without(now, gone))
    }
}

internal enum class Handle { TopLeft, TopRight, BottomLeft, BottomRight, Start, End, Bend }

internal fun handlesOf(items: List<SketchItem>): List<Pair<Handle, Pair<Double, Double>>> {
    val only = items.singleOrNull()
    if (only is Arrow) return listOf(Handle.Start to (only.x1 to only.y1), Handle.End to (only.x2 to only.y2), Handle.Bend to (only.middleX to only.middleY))
    val box = Bounds.of(items) ?: return emptyList()
    return listOf(
        Handle.TopLeft to (box.left to box.top), Handle.TopRight to (box.right to box.top),
        Handle.BottomLeft to (box.left to box.bottom), Handle.BottomRight to (box.right to box.bottom)
    )
}

private object LastTap {
    var id = 0L
    var time = 0L
}

private class PickTouch(session: SketchSession, density: Float) : SketchTouch(session, density) {
    private var handle: Handle? = null
    private var hit: SketchItem? = null
    private var startX = 0f
    private var startY = 0f
    private var isMoving = false
    private val loop = ArrayList<Double>()

    override fun begin(x: Float, y: Float, time: Long): Boolean {
        startX = x
        startY = y
        val picked = session.picked
        if (picked.isNotEmpty()) {
            handle = handlesOf(picked).map { (handle, at) ->
                handle to hypot(view.screenX(at.first, session.width) - x, view.screenY(at.second, session.height) - y)
            }.minBy { it.second }.takeIf { it.second < HANDLE_REACH * density }?.first
        }
        if (handle == null) {
            val reach = 12 * density / view.scale
            hit = SketchEdits.itemAt(picked, worldX(x), worldY(y), reach) ?: SketchEdits.itemAt(session.items, worldX(x), worldY(y), reach)
            if (hit == null && picked.size > 1 && Bounds.of(picked)?.holds(worldX(x), worldY(y)) == true) hit = picked.first()
        }
        return true
    }

    override fun move(x: Float, y: Float, time: Long) {
        if (!isMoving) {
            if (hypot(x - startX, y - startY) < TAP_SLOP * density) return
            isMoving = true
            val item = hit
            if (item != null && item.id !in session.chosen) session.chosen = setOf(item.id)
            if (item == null && handle == null) loop += listOf(worldX(startX), worldY(startY))
        }
        val now = handle
        when {
            now != null -> pull(now, x, y)
            hit != null -> session.carry(Change.move(worldX(x) - worldX(startX), worldY(y) - worldY(startY)))
            else -> {
                loop += worldX(x)
                loop += worldY(y)
                session.lasso = loop.toDoubleArray()
            }
        }
    }

    private fun pull(handle: Handle, x: Float, y: Float) {
        val picked = session.sketch.items.filter { it.id in session.chosen }
        val only = picked.singleOrNull()
        if (only is Arrow) {
            val wx = worldX(x)
            val wy = worldY(y)
            val next = when (handle) {
                Handle.Start -> only.copy(x1 = wx, y1 = wy, from = 0)
                Handle.End -> only.copy(x2 = wx, y2 = wy, to = 0)
                else -> {
                    val bend = ((wy - (only.y1 + only.y2) / 2) * (only.x2 - only.x1) - (wx - (only.x1 + only.x2) / 2) * (only.y2 - only.y1)) /
                        max(only.length * only.length, 1e-300)
                    only.copy(bend = if (abs(bend) < 0.03) 0.0 else bend.coerceIn(-1.5, 1.5))
                }
            }
            session.draft = SketchEdits.settled(session.sketch.items.map { if (it.id == only.id) next else it })
            return
        }
        val box = Bounds.of(picked) ?: return
        val isLeft = handle == Handle.TopLeft || handle == Handle.BottomLeft
        val isTop = handle == Handle.TopLeft || handle == Handle.TopRight
        val fixX = if (isLeft) box.right else box.left
        val fixY = if (isTop) box.bottom else box.top
        val dx = (worldX(x) - worldX(startX)) * if (isLeft) -1 else 1
        val dy = (worldY(y) - worldY(startY)) * if (isTop) -1 else 1
        val least = LEAST_SIDE * density / view.scale
        fun grow(side: Double, by: Double) = max(side + by, minOf(least, side)) / side.coerceAtLeast(1e-300)
        if (only is Shape) {
            val change = Change(fixX, fixY, fixX, fixY, grow(box.width, dx), grow(box.height, dy))
            session.draft = SketchEdits.settled(session.sketch.items.map { if (it.id == only.id) only.stretched(change) else it })
            return
        }
        val by = max(grow(box.width.coerceAtLeast(least), dx), grow(box.height.coerceAtLeast(least), dy)).takeIf { dx + dy > 0 }
            ?: ((grow(box.width.coerceAtLeast(least), dx) + grow(box.height.coerceAtLeast(least), dy)) / 2)
        session.carry(Change(fixX, fixY, fixX, fixY, by, by))
    }

    override fun end(x: Float, y: Float, time: Long) {
        if (!isMoving) return tapped(time)
        move(x, y, time)
        val loop = session.lasso
        if (loop != null) {
            session.lasso = null
            session.chosen = SketchEdits.inLasso(session.sketch.items, loop)
            return
        }
        if (session.carried != null) return session.dropCarried()
        val arrow = session.draft?.singleOrNull { it.id in session.chosen } as? Arrow
        if (arrow != null && (handle == Handle.Start || handle == Handle.End)) {
            val items = session.draft.orEmpty()
            val tied = SketchEdits.attached(arrow, items.filter { it.id != arrow.id }, ATTACH_REACH * density / view.scale)
            session.draft = SketchEdits.settled(items.map { if (it.id == arrow.id) tied else it })
        }
        session.keepDraft()
    }

    private fun tapped(time: Long) {
        val item = hit
        if (item == null) {
            if (handle == null) session.chosen = emptySet()
            return
        }
        val isDouble = LastTap.id == item.id && time - LastTap.time < DOUBLE_MS
        LastTap.id = item.id
        LastTap.time = time
        if (isDouble && (item is Words || item is Shape)) session.edit(item) else session.chosen = setOf(item.id)
    }

    private companion object {
        const val LEAST_SIDE = 12
        const val DOUBLE_MS = 350L
    }
}

private class TypeTouch(session: SketchSession, density: Float) : SketchTouch(session, density) {
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var isMoving = false

    override fun begin(x: Float, y: Float, time: Long): Boolean {
        startX = x
        startY = y
        lastX = x
        lastY = y
        return true
    }

    override fun move(x: Float, y: Float, time: Long) {
        if (!isMoving && hypot(x - startX, y - startY) < TAP_SLOP * density) return
        isMoving = true
        session.view = view.moved((x - lastX).toDouble(), (y - lastY).toDouble())
        lastX = x
        lastY = y
    }

    override fun end(x: Float, y: Float, time: Long) {
        if (isMoving) return
        if (session.typing != null) return session.finishTyping()
        val wx = worldX(x)
        val wy = worldY(y)
        val words = session.items.lastOrNull { it is Words && it.bounds.holds(wx, wy) }
        val item = words ?: SketchEdits.shapeAt(session.items, wx, wy)
        if (item != null) session.edit(item) else session.typeAt(wx, wy, density)
    }
}
