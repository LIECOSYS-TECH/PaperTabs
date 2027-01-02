// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.hypot
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.Words

internal const val HOLD_MS = 420L
internal const val HANDLE_REACH = 22f
internal const val HOLD_SLOP = 6f
internal const val TAP_SLOP = 8f

internal abstract class SketchTouch(protected val session: SketchSession, protected val density: Float) {
    protected val view get() = checkNotNull(session.view)
    protected fun worldX(x: Float) = view.worldX(x.toDouble(), session.width)
    protected fun worldY(y: Float) = view.worldY(y.toDouble(), session.height)

    open val holdLeft: Long? get() = null
    open val isMarking get() = true
    open val canJoin get() = false
    open val takesSecond get() = false
    open fun second(isDown: Boolean) {}
    var pressure: Float? = null
    abstract fun begin(x: Float, y: Float, time: Long): Boolean
    abstract fun move(x: Float, y: Float, time: Long)
    open fun hold() {}
    abstract fun end(x: Float, y: Float, time: Long)
    open fun cancel() = session.dropLive()

    companion object {
        fun of(
            session: SketchSession,
            density: Float,
            onSnap: () -> Unit,
            onFull: () -> Unit,
            tool: SketchTool = session.tool
        ): SketchTouch = session.dropper?.let { DropTouch(session, density, it, onSnap) } ?: when (tool) {
            SketchTool.Pen -> PenTouch(session, density, false, onSnap, onFull)
            SketchTool.Highlighter -> PenTouch(session, density, true, onSnap, onFull)
            SketchTool.Rubber -> if (SketchTools.rubWay == RubWay.Part) RubTouch(session, density, onFull) else WholeTouch(session, density)
            SketchTool.Pick -> PickTouch(session, density, onSnap)
            SketchTool.Type -> TypeTouch(session, density)
            SketchTool.Bucket -> BucketTouch(session, density)
        }
    }
}

internal class MoveTouch(session: SketchSession, density: Float) : TapTouch(session, density) {
    override fun tapped(x: Double, y: Double) = Unit
}

internal abstract class TapTouch(session: SketchSession, density: Float) : SketchTouch(session, density) {
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var isMoving = false

    override val isMarking get() = false
    override val canJoin get() = true

    override fun cancel() = Unit

    abstract fun tapped(x: Double, y: Double)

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
        if (!isMoving) tapped(worldX(x), worldY(y))
    }
}

private class TypeTouch(session: SketchSession, density: Float) : TapTouch(session, density) {
    override fun tapped(x: Double, y: Double) {
        val words = session.items.lastOrNull { it is Words && !it.isLocked && SketchEdits.isInside(it.corners, x, y) }
        val item = words ?: SketchEdits.shapeAt(session.items, x, y)?.takeUnless { it.isLocked }
        if (item != null) session.edit(item) else session.typeAt(x, y, density)
    }
}
