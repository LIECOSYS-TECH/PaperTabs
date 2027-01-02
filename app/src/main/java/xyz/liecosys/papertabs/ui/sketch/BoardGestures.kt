// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.data.sketch.Opening
import xyz.liecosys.papertabs.data.sketch.SketchClipboard
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchView

private const val UNDER_WAY_DP = 24f
private const val UNDER_WAY_MS = 150L
private const val START_HOLD_MS = 450L
private const val HOLD_AWAY = 6f
private const val HOLD_PATH = 12f
private const val HOLD_REACH = 4
private const val READY_SLOP = 2f
private const val PEN_REST_MS = 300L
private const val FLICK_DP = 900f
private const val FASTEST = 16_000f
private const val LEAVE_SLOP = 8f
private const val TAP_MS = 260L
private const val TAP_STRAY = 10f

internal class BoardCalls(
    val onSnap: () -> Unit,
    val onFull: () -> Unit,
    val onOpen: (Opening?, Pour) -> Unit,
    val onTick: () -> Unit,
    val onLocked: () -> Unit,
    val onStylus: () -> Unit
)

internal class Fate {
    var isTakenAway = false
}

internal suspend fun PointerInputScope.followFingers(session: SketchSession, fate: Fate, isReduced: Boolean, calls: () -> BoardCalls) {
    val pens = PenHabits()
    awaitEachGesture {
        val down = awaitFirstDown()
        if (session.view == null) return@awaitEachGesture
        val wasGliding = session.glide != null || session.flight != null
        session.stopMoving()
        if (isPen(down)) {
            pens.lastPen = down.uptimeMillis
            if (!SketchTools.knowsStylus) {
                SketchTools.knowsStylus = true
                calls().onStylus()
            }
        }
        down.consume()
        if (wasGliding || (!isPen(down) && down.uptimeMillis - pens.lastPen < PEN_REST_MS)) return@awaitEachGesture letGo()
        val gesture = BoardGesture(session, density, pens, fate, calls, down)
        with(gesture) { follow() }
        gesture.finish(isReduced)
    }
}

private fun SketchSession.stopMoving() {
    glide = null
    flight = null
    crossing = null
    morphing = null
    opening = null
    offer = null
}

private fun isPen(change: PointerInputChange) = change.type == PointerType.Stylus || change.type == PointerType.Eraser

private suspend fun AwaitPointerEventScope.letGo() {
    do {
        val event = awaitPointerEvent()
        val pen = event.changes.firstOrNull { it.changedToDown() && isPen(it) }
        event.changes.forEach { it.consume() }
    } while (pen == null && event.changes.any { it.pressed })
}

private class BoardGesture(
    private val session: SketchSession,
    private val density: Float,
    private val pens: PenHabits,
    private val fate: Fate,
    private val calls: () -> BoardCalls,
    private var down: PointerInputChange
) {
    private val thumbs = HashSet<PointerId>()
    private var touch: SketchTouch? = null
    private var isWaiting = false
    private var canHold = false
    private var isReady = false
    private var isBoardMove = false
    private var isEdgeCaught = false
    private val catcher = ZoomCatch(density)
    private var isZooming = false
    private var isOver = false
    private var isLost = false
    private val before = session.view
    private var most = 1
    private var strayed = 0f
    private var swelled = 1f
    private var walked = 0f
    private var last = down.position
    private var time = down.uptimeMillis
    private val speed = VelocityTracker()

    private fun take(next: SketchTouch) {
        next.pressure = if (isPen(down) && BoardOption.Pressure.isOn) down.pressure else null
        if (next.begin(down.position.x, down.position.y, down.uptimeMillis)) {
            touch = next
            session.running = next
        }
    }

    private fun start(event: PointerEvent?) {
        val isErasing = down.type == PointerType.Eraser ||
            (isPen(down) && event?.buttons?.let { it.isSecondaryPressed || it.isTertiaryPressed } == true)
        if (!isPen(down) && BoardOption.FingersMove.isOn && session.dropper == null) return take(MoveTouch(session, density))
        val tool = if (isErasing) SketchTool.Rubber else session.tool
        canHold = tool != SketchTool.Rubber && session.dropper == null
        take(SketchTouch.of(session, density, { calls().onSnap() }, { calls().onFull() }, tool))
    }

    private fun begin(event: PointerEvent?) {
        isWaiting = session.typing != null
        if (session.isViewOnly) return
        if (isWaiting) canHold = !(!isPen(down) && BoardOption.FingersMove.isOn) else start(event)
    }

    private fun let(isKept: Boolean) {
        val now = touch
        touch = null
        session.running = null
        if (isKept) now?.end(last.x, last.y, time) else now?.cancel()
    }

    private fun held() {
        canHold = false
        val view = session.view ?: return
        val x = view.worldX(down.position.x.toDouble(), session.width)
        val y = view.worldY(down.position.y.toDouble(), session.height)
        calls().onTick()
        if (isWaiting) {
            isWaiting = false
            session.finishTyping()
            isReady = true
            return
        }
        val thing = SketchEdits.seenAt(session.items, x, y, HOLD_REACH * density / view.scale)
        if (thing == null) {
            isReady = true
            return
        }
        if (touch != null) let(isKept = false)
        val isPicking = session.tool == SketchTool.Pick
        val chosen = session.chosen
        val pixel = 1 / view.scale
        val letsGo = isPicking && thing.id in chosen
        val ids = if (letsGo) SketchEdits.chosenBy(session.items, thing, pixel).intersect(chosen) else setOf(thing.id)
        if (!letsGo) {
            session.pickUp(chosen.takeIf { isPicking }.orEmpty() + thing.id)
            session.choose(thing, pixel, chosen.takeIf { isPicking }.orEmpty())
        }
        take(PickTouch(session, density, { calls().onSnap() }, ids, letsGo))
    }

    private fun offerWhatIsThere() {
        if (!isReady) return
        val view = session.view ?: return
        if (session.tool != SketchTool.Pick) return
        val x = view.worldX(down.position.x.toDouble(), session.width)
        val y = view.worldY(down.position.y.toDouble(), session.height)
        val locked = SketchEdits.lockedAt(session.items, x, y, HOLD_REACH * density / view.scale)
        val offer = when {
            locked != null -> Offer(Offered.Unlock, x, y, locked.id)
            SketchClipboard.items.isNotEmpty() -> Offer(Offered.Paste, x, y)
            else -> return
        }
        if (touch != null) let(isKept = false)
        session.offer = offer
    }

    suspend fun AwaitPointerEventScope.follow() {
        begin(currentEvent)
        try {
            while (next()) Unit
        } catch (problem: CancellationException) {
            if (touch != null) let(isKept = true)
            throw problem
        } finally {
            session.isZooming = false
            session.under = 0
        }
    }

    private suspend fun AwaitPointerEventScope.next(): Boolean {
        val rest = if (canHold) (START_HOLD_MS - (time - down.uptimeMillis)).coerceAtLeast(1L) else null
        val left = listOfNotNull(touch?.holdLeft, rest).minOrNull()
        val event = if (left == null) awaitPointerEvent() else withTimeoutOrNull(left) { awaitPointerEvent() }
        if (event == null) {
            time += left ?: 0L
            if (canHold && rest != null && rest <= checkNotNull(left)) held() else touch?.hold()
            return true
        }
        if (touch != null && session.running !== touch) {
            touch = null
            isOver = true
        }
        if (fate.isTakenAway || event.changes.any { !it.pressed && it.isConsumed }) isLost = true
        val pen = event.changes.firstOrNull { it.changedToDown() && isPen(it) }
        if (pen != null && !isPen(down)) {
            penTakesOver(pen, event)
            return true
        }
        if (isPen(down)) {
            pens.lastPen = event.changes.maxOf { it.uptimeMillis }
            event.changes.forEach { if (!isPen(it)) thumbs += it.id }
        }
        val mine = event.changes.firstOrNull { it.id == down.id }
        val now = event.changes.maxOf { it.uptimeMillis }
        val pressed = event.changes.count { it.pressed && it.id !in thumbs }
        if (!isAlone(event, pressed, now) && !isOver && pressed > (if (session.isViewOnly || isBoardMove) 0 else 1)) {
            pinched(event, pressed, now)
        } else if (!isZooming && !isOver && mine != null) {
            if (mine.pressed) moved(mine, event) else if (mine.previousPressed) lifted(mine)
        }
        event.changes.forEach { it.consume() }
        time = now
        return event.changes.any { it.pressed }
    }

    private fun penTakesOver(pen: PointerInputChange, event: PointerEvent) {
        if (touch != null) let(isKept = false)
        event.changes.forEach { if (it.id != pen.id) thumbs += it.id }
        down = pen
        last = pen.position
        time = pen.uptimeMillis
        walked = 0f
        isOver = false
        isZooming = false
        isReady = false
        isBoardMove = false
        session.isZooming = false
        begin(event)
        event.changes.forEach { it.consume() }
    }

    private fun isAlone(event: PointerEvent, pressed: Int, now: Long): Boolean {
        val running = touch ?: return false
        val isUnderWay = walked >= UNDER_WAY_DP * density && now - down.uptimeMillis >= UNDER_WAY_MS
        if (!running.takesSecond) return isUnderWay && !running.canJoin
        if (event.changes.any { it.changedToDown() }) running.second(true)
        if (pressed == 1 && event.changes.any { it.changedToUp() && it.id != down.id }) running.second(false)
        return true
    }

    private fun pinched(event: PointerEvent, pressed: Int, now: Long) {
        if (touch != null) let(isKept = false)
        if (isWaiting) session.finishTyping()
        isWaiting = false
        canHold = false
        isReady = false
        if (pressed > 1) isBoardMove = false
        if (pressed > 1) isZooming = true
        if (isZooming && pressed == 1 && !session.isViewOnly) isOver = true
        most = maxOf(most, pressed)
        val middle = event.calculateCentroid(useCurrent = false)
        val view = session.view
        if (!middle.isSpecified || view == null || isOver) return
        val pan = event.calculatePan()
        val zoom = event.calculateZoom()
        strayed += pan.getDistance()
        swelled *= zoom
        session.isZooming = true
        session.pinchAt = view.worldX(middle.x.toDouble(), session.width) to view.worldY(middle.y.toDouble(), session.height)
        session.wayBack = null
        val factor = catcher.factor(view.scale, zoom.toDouble()) { calls().onTick() }
        session.view = view
            .zoomed(factor, middle.x.toDouble(), middle.y.toDouble(), session.width, session.height)
            .moved(pan.x.toDouble(), pan.y.toDouble())
        val isAtEnd = session.view!!.scale.let { it <= SketchView.FARTHEST * 1.0001 || it >= SketchView.CLOSEST * 0.9999 }
        if (isAtEnd && !isEdgeCaught) calls().onTick()
        isEdgeCaught = isAtEnd
        event.calculateCentroid().let { if (it.isSpecified) speed.addPosition(now, it - Offset.Zero) }
    }

    private fun moved(mine: PointerInputChange, event: PointerEvent) {
        val step = (mine.position - last).getDistance()
        walked += step
        last = mine.position
        time = mine.uptimeMillis
        val away = (last - down.position).getDistance()
        if (canHold && (away > HOLD_AWAY * density || walked >= HOLD_PATH * density)) canHold = false
        if (isReady && away >= READY_SLOP * density) {
            isReady = false
            if (touch != null) let(isKept = false)
            isBoardMove = true
            session.isZooming = true
            session.view = session.view?.moved((last.x - down.position.x).toDouble(), (last.y - down.position.y).toDouble())
        } else if (isWaiting && away >= LEAVE_SLOP * density) {
            isWaiting = false
            canHold = false
            session.finishTyping()
            start(event)
            canHold = false
        }
        touch?.let { running ->
            running.pressure = if (isPen(mine) && BoardOption.Pressure.isOn) mine.pressure else null
            mine.historical.forEach { running.move(it.position.x, it.position.y, it.uptimeMillis) }
            running.move(last.x, last.y, time)
            val zone = when {
                !running.isMarking -> 0
                last.y < session.coveredTop - 40 * density -> 1
                last.y > session.height - session.coveredBottom + 40 * density -> 2
                else -> 0
            }
            if (zone != session.under) session.under = zone
        }
    }

    private fun lifted(mine: PointerInputChange) {
        last = mine.position
        time = mine.uptimeMillis
        if (isWaiting && !isLost) session.finishTyping()
        isWaiting = false
        if (!isLost) offerWhatIsThere()
        if (touch != null) let(isKept = !isLost)
        isOver = true
    }

    fun finish(isReduced: Boolean) {
        val isStill = strayed < TAP_STRAY * density && swelled in 0.94f..1.06f && time - down.uptimeMillis < TAP_MS
        if (isZooming && isStill && !isLost && !isPen(down) && !session.isViewOnly && BoardOption.TapUndo.isOn) {
            session.view = before
            if (most == 2) session.undo() else session.redo()
        } else if ((isZooming || isBoardMove || session.isViewOnly) && !isLost && !isReduced && time - down.uptimeMillis > TAP_MS / 2) {
            val flick = speed.calculateVelocity()
            if (hypot(flick.x, flick.y) > FLICK_DP * density) {
                session.glide = flick.x.coerceIn(-FASTEST, FASTEST) to flick.y.coerceIn(-FASTEST, FASTEST)
            }
        }
    }
}

private class PenHabits {
    var lastPen = Long.MIN_VALUE / 2
}

private class ZoomCatch(density: Float) {
    private val whole = density.toDouble()
    private var isCaught = false
    private var beyond = 1.0

    fun factor(scale: Double, zoom: Double, onCaught: () -> Unit): Double {
        if (zoom == 1.0) return 1.0
        if (isCaught) {
            beyond *= zoom
            if (beyond in 1 / LEAVES..LEAVES) return whole / scale
            isCaught = false
            return whole * (if (beyond > 1) beyond / LEAVES else beyond * LEAVES) / scale
        }
        val next = scale * zoom
        if (abs(scale / whole - 1) > 1e-6 && (scale < whole) != (next < whole)) {
            isCaught = true
            beyond = 1.0
            onCaught()
            return whole / scale
        }
        return zoom
    }

    private companion object {
        const val LEAVES = 1.06
    }
}
