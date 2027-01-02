// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.BoardColors
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Change
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Guess
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.ShapeGuess
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.Turn

internal const val ATTACH_REACH = 22f
private const val SMOOTHING = 0.5f
private const val STEADY = 0.16f
private const val LIVE_PART = 48
private const val WEIGHT_EASING = 0.2f
private const val HEAVIEST = 1.25f
private const val LIGHTEST = 0.6f
private const val SPEED_THINNING = 0.4f
private const val PRESSURE_EASING = 0.35f
private const val HARDEST = 1.4f
private const val MARKER_CHECK = 12
private const val LEAST_SHAPE = 24
private const val CATCH_STEP = PI / 12
internal const val CATCH_REACH = PI / 45
private const val STRAIGHT_REACH = PI / 36
private const val LIVE_ID = -1L

internal class PenTouch(
    session: SketchSession, density: Float, override val isMarker: Boolean, private val onSnap: () -> Unit, private val onFull: () -> Unit
) : SketchTouch(session, density), LivePen {
    private val points = Points()
    private var weights = FloatArray(256)
    private val varies = !isMarker && BoardOption.Speed.isOn
    private var hasWeights = varies
    private val ease = if (BoardOption.Steady.isOn) STEADY else SMOOTHING
    private val parts = ArrayList<Ink>()
    private var tail: Ink? = null
    private var tailSize = 0
    private var parted = 0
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
    private var isStraight = false
    private var isBlocked = false
    private var startX = 0f
    private var startY = 0f
    private var snap: Snapped? = null
    private val color = if (isMarker) SketchTools.markerColor else BoardColors.onBoard(SketchTools.color, session.sketch.board)

    private var restTime = 0L
    private var now = 0L
    private var isTried = false

    override val isMarking get() = !isDone && !isBlocked
    override val takesSecond get() = snap != null

    override val holdLeft get() = if (
        (!isMarker && !BoardOption.Snap.isOn) ||
        isDone ||
        isTried ||
        isStraight ||
        isBlocked ||
        far <= 24f * density
    ) null else (HOLD_MS - (now - restTime)).coerceAtLeast(1L)

    private val width get() = (if (isMarker) SketchTools.marker else SketchTools.pen) * density / view.scale

    private fun ink(id: Long) = Ink(
        id, color, width, isMarker, points.all(), if (hasWeights) weights.copyOf(points.size) else null,
        if (isMarker) Dash.Solid else SketchTools.dash
    )

    private fun part(from: Int, to: Int) = Ink(
        LIVE_ID, color, width, false, points.part(from, to),
        if (hasWeights) weights.copyOfRange(from, to) else null, if (isMarker) Dash.Solid else SketchTools.dash
    )

    override fun inks(): List<SketchItem> {
        if (points.size == 0) return emptyList()
        if (tail != null && tailSize == points.size) return parts + listOfNotNull(tail)
        if (isMarker || SketchTools.dash == Dash.Solid) {
            while (points.size - parted > LIVE_PART * 2) {
                parts += part((parted - 2).coerceAtLeast(0), parted + LIVE_PART + 2)
                parted += LIVE_PART
            }
        }
        tailSize = points.size
        return parts + part((parted - 2).coerceAtLeast(0), points.size).also { tail = it }
    }

    override fun begin(x: Float, y: Float, time: Long): Boolean {
        isBlocked = session.isFull
        startX = x
        startY = y
        pressure?.let {
            hasWeights = true
            weight = strengthOf(it)
        }
        smoothX = x
        smoothY = y
        restX = x
        restY = y
        restTime = time
        now = time
        lastTime = time
        if (isBlocked) return true
        add(x, y)
        session.live = this
        if (isMarker) session.markerAt = SketchEdits.markerPlace(session.sketch.items, ink(LIVE_ID))
        return true
    }

    private fun strengthOf(pressure: Float) = LIGHTEST + (HARDEST - LIGHTEST) * pressure.coerceIn(0f, 1f)

    private fun block() {
        isDone = true
        onFull()
    }

    private fun add(x: Float, y: Float) {
        if (points.size == weights.size) weights = weights.copyOf(points.size * 2)
        weights[points.size] = weight
        points.add(worldX(x), worldY(y))
        lastX = x
        lastY = y
    }

    override fun move(x: Float, y: Float, time: Long) = move(x, y, time, ease)

    private fun move(x: Float, y: Float, time: Long, ease: Float) {
        if (snap != null) return adjust(x, y)
        if (isDone) return
        if (isBlocked) {
            if (hypot(x - startX, y - startY) >= TAP_SLOP * density) block()
            return
        }
        now = time
        if (isStraight) return stretch(x, y)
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
        val hard = pressure
        weight = if (hard != null) weight + (strengthOf(hard) - weight) * PRESSURE_EASING
        else weight + ((HEAVIEST - speed * SPEED_THINNING).coerceIn(LIGHTEST, HEAVIEST) - weight) * WEIGHT_EASING
        lastTime = time
        add(smoothX, smoothY)
        if (isMarker && points.size % MARKER_CHECK == 0) session.markerAt = SketchEdits.markerPlace(session.sketch.items, ink(LIVE_ID))
        session.liveSteps++
    }

    private fun stretch(x: Float, y: Float) {
        val fromX = points.x(0)
        val fromY = points.y(0)
        var toX = worldX(x)
        var toY = worldY(y)
        val angle = atan2(toY - fromY, toX - fromX)
        val near = (angle / (PI / 2)).roundToInt() * PI / 2
        val isCaught = abs(angle - near) < STRAIGHT_REACH
        if (isCaught) if (abs(cos(near)) > 0.5) toY = fromY else toX = fromX
        if (isCaught && !wasCaught) onSnap()
        wasCaught = isCaught
        points.clear()
        parts.clear()
        tail = null
        parted = 0
        points.add(fromX, fromY)
        points.add(toX, toY)
        session.markerAt = SketchEdits.markerPlace(session.sketch.items, ink(LIVE_ID))
        session.liveSteps++
    }

    private var wasCaught = false
    private var isPerfect = false
    private var fingerX = 0f
    private var fingerY = 0f

    private class Snapped(
        val item: SketchItem,
        val items: List<SketchItem>,
        val x: Float,
        val y: Float,
        val isAtStart: Boolean,
        val morphs: Morphing
    ) {
        var isMoved = false
    }

    override fun second(isDown: Boolean) {
        isPerfect = isDown
        val now = snap ?: return
        now.isMoved = true
        adjust(fingerX, fingerY)
    }

    private fun caught(angle: Double, isStrict: Boolean): Double {
        val near = (angle / CATCH_STEP).roundToInt() * CATCH_STEP
        val isCaught = isStrict || abs(angle - near) < CATCH_REACH
        if (isCaught && !wasCaught && !isStrict) onSnap()
        wasCaught = isCaught
        return if (isCaught) near else angle
    }

    private fun adjust(x: Float, y: Float) {
        val now = snap ?: return
        fingerX = x
        fingerY = y
        if (!now.isMoved && hypot(x - now.x, y - now.y) < HOLD_SLOP * density) return
        now.isMoved = true
        session.morphing = null
        val next = when (val item = now.item) {
            is Arrow -> {
                val fixX = if (now.isAtStart) item.x2 else item.x1
                val fixY = if (now.isAtStart) item.y2 else item.y1
                val far = hypot(worldX(x) - fixX, worldY(y) - fixY)
                val angle = caught(atan2(worldY(y) - fixY, worldX(x) - fixX), isPerfect)
                val toX = fixX + far * cos(angle)
                val toY = fixY + far * sin(angle)
                val free = if (now.isAtStart) item.copy(x1 = toX, y1 = toY, from = 0) else item.copy(x2 = toX, y2 = toY, to = 0)
                val tied = SketchEdits.attached(free, now.items.filter { it.id != item.id }, ATTACH_REACH * density / view.scale)
                if ((tied.from != 0L || tied.to != 0L) != isTied) {
                    isTied = !isTied
                    if (isTied) onSnap()
                }
                tied
            }
            is Shape -> {
                val dx = worldX(x) - item.x
                val dy = worldY(y) - item.y
                val fromX = worldX(now.x) - item.x
                val fromY = worldY(now.y) - item.y
                val grown = (hypot(dx, dy) / max(hypot(fromX, fromY), 1e-12)).coerceAtLeast(
                    LEAST_SHAPE * density / view.scale / max(max(item.bounds.width, item.bounds.height), 1e-12)
                )
                val angle = caught(atan2(dy, dx) - atan2(fromY, fromX), isPerfect)
                val sized = item.stretched(Change(item.x, item.y, item.x, item.y, grown, grown))
                val turned = (if (angle == 0.0) sized else sized.turned(Turn(item.x, item.y, angle)) as Shape)
                if (isPerfect) turned.even() else turned
            }
            else -> return
        }
        session.draft = SketchEdits.settled(now.items.map { if (it.id == next.id) next else it })
    }

    private var isTied = false

    override fun hold() {
        isTried = true
        if (session.isFull) return
        if (isMarker) {
            isStraight = true
            val lastX = lastX
            val lastY = lastY
            onSnap()
            wasCaught = true
            stretch(lastX, lastY)
            return
        }
        val rough = points.all()
        val size = Bounds.of(rough)
        if (max(size.width, size.height) * view.scale < LEAST_SHAPE * density) return
        val guess = ShapeGuess.of(rough) ?: return
        val items = session.sketch.items
        val id = session.sketch.nextId
        val reach = ATTACH_REACH * density / view.scale
        val made: SketchItem
        val next: List<SketchItem>
        when (guess) {
            is Guess.Head -> {
                val arrow = items.lastOrNull {
                    it is Arrow && SketchEdits.withHead(it, guess.x, guess.y, reach) != null
                } as? Arrow ?: return
                made = checkNotNull(SketchEdits.withHead(arrow, guess.x, guess.y, reach))
                next = items.map { if (it.id == arrow.id) made else it }
            }
            is Guess.Line -> {
                val line = Arrow(
                    id, guess.x1, guess.y1, guess.x2, guess.y2, guess.bend, guess.hasStart, guess.hasEnd, color, width, SketchTools.dash
                )
                made = SketchEdits.attached(line, items, reach)
                next = items + made
            }
            is Guess.Closed -> {
                made = Shape(
                    id, guess.form, guess.x, guess.y, guess.ax, guess.ay, guess.bx, guess.by, guess.corners, color,
                    width, dash = SketchTools.dash
                )
                next = items + made
            }
        }
        isDone = true
        session.live = null
        session.commit(items + ink(id))
        val settled = SketchEdits.settled(next)
        session.commit(settled)
        session.morphing = morphOf(rough, settled.first { it.id == made.id }, color, width)
        onSnap()
        val done = settled.first { it.id == made.id }
        val isAtStart = done is Arrow &&
            hypot(done.x1 - worldX(lastX), done.y1 - worldY(lastY)) < hypot(done.x2 - worldX(lastX), done.y2 - worldY(lastY))
        isTied = done is Arrow && (done.from != 0L || done.to != 0L)
        wasCaught = true
        snap = Snapped(done, settled, lastX, lastY, isAtStart, checkNotNull(session.morphing))
    }

    override fun end(x: Float, y: Float, time: Long) {
        if (snap != null) {
            adjust(x, y)
            val next = session.draft
            session.draft = null
            snap = null
            if (next != null) session.extend(next)
            return
        }
        if (isBlocked && !isDone) return block()
        if (isDone) return
        if (isStraight) {
            stretch(x, y)
            return keep()
        }
        if (ease == STEADY) repeat(8) { move(x, y, time + it, 0.35f) }
        move(x, y, time, 1f)
        keep()
    }

    private fun keep() {
        val done = ink(session.sketch.nextId)
        session.live = null
        session.addInk(done)
        session.markerAt = null
        if (!isMarker && BoardColors.isHardToSee(done.color, session.seenBoard)) session.sayOnce(R.string.hard_to_see)
    }

    override fun cancel() {
        session.draft = null
        snap = null
        if (isDone) return
        session.live = null
        session.markerAt = null
    }
}
