// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Change
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.Turn
import xyz.liecosys.papertabs.data.sketch.Words

private const val PUSH_EDGE = 32
private const val FARTHEST_MOVE = 1e9

internal class PickTouch(
    session: SketchSession,
    density: Float,
    private val onSnap: () -> Unit = {},
    private val held: Set<Long> = emptySet(),
    private val letsGo: Boolean = false
) :
    SketchTouch(session, density) {
    private var handle: Handle? = null
    private var isOnPicked = false
    private var startX = 0f
    private var startY = 0f
    private var fromX = 0.0
    private var fromY = 0.0
    private var isMoving = false
    private var isEven = false
    private var lastX = 0f
    private var lastY = 0f
    private var caughtX: Double? = null
    private var caughtY: Double? = null
    private var isTurnCaught = true
    private val loop = Points()

    override val isMarking get() = isMoving
    override val takesSecond get() = isMoving && isCorner && session.sketch.items.any { it is Shape && it.id in session.chosen } &&
        session.chosen.size == 1
    private val isCorner get() = handle.let {
        it == Handle.TopLeft || it == Handle.TopRight || it == Handle.BottomLeft || it == Handle.BottomRight
    }

    override fun second(isDown: Boolean) {
        isEven = isDown
        move(lastX, lastY, 0L)
    }

    override fun begin(x: Float, y: Float, time: Long): Boolean {
        startX = x
        startY = y
        lastX = x
        lastY = y
        fromX = worldX(x)
        fromY = worldY(y)
        val picked = session.picked
        if (picked.isEmpty()) return true
        if (held.isNotEmpty()) {
            isOnPicked = true
            return true
        }
        handle = frameOf(session, picked, density)?.handles?.map { (handle, at) -> handle to hypot(at.x - x, at.y - y) }
            ?.minBy { it.second }?.takeIf { it.second < HANDLE_REACH * density }?.first
        if (handle != null) return true
        isOnPicked = SketchEdits.itemAt(picked, fromX, fromY, reach) != null ||
            (picked.singleOrNull() !is Arrow && pickBox(picked, room)?.holds(fromX, fromY) == true)
        return true
    }

    private val room get() = PICK_ROOM * density / view.scale
    private val reach get() = 12 * density / view.scale

    override fun move(x: Float, y: Float, time: Long) {
        lastX = x
        lastY = y
        if (!isMoving) {
            if (hypot(x - startX, y - startY) < TAP_SLOP * density) return
            isMoving = true
            if (handle == null && !isOnPicked) loop.add(fromX, fromY) else session.isDragging = true
        }
        val now = handle
        when {
            now == Handle.Turn -> turn(x, y)
            now == Handle.Wide -> widen(x)
            now != null -> pull(now, x, y)
            isOnPicked -> drag(x, y)
            else -> {
                loop.add(worldX(x), worldY(y))
                session.lasso = loop.all()
            }
        }
        if (now == null) {
            val edge = PUSH_EDGE * density
            val pushX = if (x < edge) x - edge else if (x > session.width - edge) x - (session.width.toFloat() - edge) else 0f
            val pushY = if (y < edge) y - edge else if (y > session.height - edge) y - (session.height.toFloat() - edge) else 0f
            val push = if (pushX == 0f && pushY == 0f) null else (pushX / edge).coerceIn(-1f, 1f) to (pushY / edge).coerceIn(-1f, 1f)
            if (push != session.edgePush) session.edgePush = push
        }
    }

    fun again() = move(lastX, lastY, 0L)

    private fun drag(x: Float, y: Float) {
        val box = Bounds.of(session.sketch.items.filter { it.id in session.chosen }) ?: return
        var dx = (worldX(x) - fromX).coerceIn(-FARTHEST_MOVE - box.left, FARTHEST_MOVE - box.right)
        var dy = (worldY(y) - fromY).coerceIn(-FARTHEST_MOVE - box.top, FARTHEST_MOVE - box.bottom)
        if (BoardOption.Guides.isOn) {
            val shown = view.shown(session.width, session.height)
            val others = session.sketch.items.asReversed().asSequence().filter { it.id !in session.chosen && it.bounds.touches(shown) }
                .take(MOST_GUIDES).map { it.bounds }
                .filter { max(it.width, it.height) * view.scale > LEAST_GUIDE * density }.toList()
            val lines = ArrayList<GuideLine>()
            val nextX =
                catch(listOf(box.left, box.centerX, box.right), dx, others.flatMap { listOf(it.left, it.centerX, it.right) }, caughtX)
            val nextY =
                catch(listOf(box.top, box.centerY, box.bottom), dy, others.flatMap { listOf(it.top, it.centerY, it.bottom) }, caughtY)
            if ((nextX != null && nextX.second != caughtX) || (nextY != null && nextY.second != caughtY)) onSnap()
            caughtX = nextX?.second
            caughtY = nextY?.second
            if (nextX != null) {
                dx = nextX.first
                val along = others.filter { b ->
                    listOf(b.left, b.centerX, b.right).any { abs(it - nextX.second) < 1e-9 + abs(nextX.second) * 1e-12 }
                }
                lines += GuideLine(
                    nextX.second,
                    min(box.top + dy, along.minOf { it.top }),
                    nextX.second,
                    max(box.bottom + dy, along.maxOf { it.bottom })
                )
            }
            if (nextY != null) {
                dy = nextY.first
                val along = others.filter { b ->
                    listOf(b.top, b.centerY, b.bottom).any { abs(it - nextY.second) < 1e-9 + abs(nextY.second) * 1e-12 }
                }
                lines += GuideLine(
                    min(box.left + dx, along.minOf { it.left }),
                    nextY.second,
                    max(box.right + dx, along.maxOf { it.right }),
                    nextY.second
                )
            }
            session.guides = lines
        }
        session.carry(Change.move(dx, dy))
    }

    private fun catch(mine: List<Double>, by: Double, theirs: List<Double>, known: Double?): Pair<Double, Double>? {
        var best: Pair<Double, Double>? = null
        var least = Double.MAX_VALUE
        for (line in theirs) for (side in mine) {
            val away = abs(side + by - line)
            val most = (if (line == known) LEAVES_AT else CATCHES_AT) * density / view.scale
            if (away <= most && away < least) {
                least = away
                best = line - side to line
            }
        }
        return best
    }

    private fun turn(x: Float, y: Float) {
        val picked = session.sketch.items.filter { it.id in session.chosen }
        val box = Bounds.of(picked) ?: return
        val start = atan2(fromY - box.centerY, fromX - box.centerX)
        val raw = atan2(worldY(y) - box.centerY, worldX(x) - box.centerX) - start
        val own = picked.singleOrNull()?.extra?.angle ?: 0.0
        val near = (((raw + own) / (PI / 4)).roundToInt() * PI / 4 - own)
        fun apart(a: Double, b: Double) = abs(atan2(sin(a - b), cos(a - b)))
        val angle = if (apart(raw, 0.0) < CATCH_REACH) 0.0 else if (apart(raw, near) < CATCH_REACH) near else raw
        val isCaught = angle != raw
        if (isCaught && !isTurnCaught) onSnap()
        isTurnCaught = isCaught
        session.degrees = ((Math.toDegrees(angle + own).roundToInt() % 360) + 360) % 360
        session.carry(Change.move(0.0, 0.0), Turn(box.centerX, box.centerY, angle))
    }

    private fun widen(x: Float) {
        val words = session.sketch.items.firstOrNull { it.id in session.chosen } as? Words ?: return
        val wide = (words.wide + worldX(x) - fromX).coerceAtLeast(words.size * 1.2)
        val next = session.measure(words.copy(wide = wide, extra = words.extra.copy(isWrapped = true)), wide)
        session.draft = SketchEdits.settled(session.sketch.items.map { if (it.id == words.id) next else it })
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
                    val bend = (
                        (wy - (only.y1 + only.y2) / 2) * (only.x2 - only.x1) - (wx - (only.x1 + only.x2) / 2) * (only.y2 - only.y1)
                    ) /
                        max(only.length * only.length, 1e-300)
                    only.copy(bend = if (abs(bend) < 0.03) 0.0 else bend.coerceIn(-1.5, 1.5))
                }
            }
            session.draft = SketchEdits.settled(session.sketch.items.map { if (it.id == only.id) next else it })
            return
        }
        val box = pickBox(picked, room) ?: return
        val isLeft = handle == Handle.TopLeft || handle == Handle.BottomLeft
        val isTop = handle == Handle.TopLeft || handle == Handle.TopRight
        val fixX = if (isLeft) box.right else box.left
        val fixY = if (isTop) box.bottom else box.top
        val dx = (worldX(x) - fromX) * if (isLeft) -1 else 1
        val dy = (worldY(y) - fromY) * if (isTop) -1 else 1
        val least = LEAST_SIDE * density / view.scale
        fun grow(side: Double, by: Double) = max(side + by, minOf(least, side)) / side.coerceAtLeast(1e-300)
        val isStraight = only is Shape && abs(sin(only.extra.angle * 2)) < 1e-6
        if (only is Shape && isStraight && !isEven) {
            val change = Change(fixX, fixY, fixX, fixY, grow(box.width, dx), grow(box.height, dy))
            session.carried = null
            session.draft = SketchEdits.settled(session.sketch.items.map { if (it.id == only.id) only.stretched(change) else it })
            return
        }
        session.draft = null
        val by = max(grow(box.width.coerceAtLeast(least), dx), grow(box.height.coerceAtLeast(least), dy)).takeIf { dx + dy > 0 }
            ?: ((grow(box.width.coerceAtLeast(least), dx) + grow(box.height.coerceAtLeast(least), dy)) / 2)
        session.carry(Change(fixX, fixY, fixX, fixY, by, by))
    }

    private fun settle() {
        session.guides = emptyList()
        session.degrees = null
        session.isDragging = false
        session.edgePush = null
    }

    override fun cancel() {
        settle()
        super.cancel()
    }

    override fun end(x: Float, y: Float, time: Long) {
        if (!isMoving) return tapped(time)
        move(x, y, time)
        settle()
        val loop = session.lasso
        if (loop != null) {
            session.lasso = null
            session.home = null
            session.chosen = SketchEdits.withFills(session.sketch.items, SketchEdits.inLasso(session.sketch.items, loop), 1 / view.scale)
            return
        }
        if (session.carried != null) return session.dropCarried()
        val arrow = session.draft?.singleOrNull { it.id in session.chosen } as? Arrow
        if (arrow != null && (handle == Handle.Start || handle == Handle.End)) {
            val items = session.draft.orEmpty()
            val tied = SketchEdits.attached(arrow, items.filter { it.id != arrow.id }, ATTACH_REACH * density / view.scale)
            if (tied.from != 0L || tied.to != 0L) onSnap()
            session.draft = SketchEdits.settled(items.map { if (it.id == arrow.id) tied else it })
        }
        session.keepDraft()
    }

    private fun tapped(time: Long) {
        if (held.isNotEmpty()) {
            if (letsGo) (session.chosen - held).let { if (it.isEmpty()) session.letGo() else session.chosen = it }
            return
        }
        val item = SketchEdits.itemAt(session.items, fromX, fromY, reach)
        if (item == null) {
            if (handle == null && !session.isAdding) session.letGo()
            return
        }
        if (session.isAdding) {
            val whole = SketchEdits.chosenBy(session.items, item, 1 / view.scale)
            (if (item.id in session.chosen) session.chosen - whole else session.chosen + whole).let {
                if (it.isEmpty()) session.letGo() else session.chosen = it
            }
            return
        }
        val isDouble = session.lastTap == item.id && time - session.lastTapTime < DOUBLE_MS
        session.lastTap = item.id
        session.lastTapTime = time
        if (isDouble && (item is Words || item is Shape)) return session.edit(item)
        if (item.id in session.chosen && session.chosen.size > 1) session.chosen = SketchEdits.piecesOf(session.items, item)
        else session.choose(item, 1 / view.scale)
    }

    private companion object {
        const val LEAST_SIDE = 12
        const val DOUBLE_MS = 350L
        const val MOST_GUIDES = 200
        const val LEAST_GUIDE = 8
        const val CATCHES_AT = 6
        const val LEAVES_AT = 10
    }
}
