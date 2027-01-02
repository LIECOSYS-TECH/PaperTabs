// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.hypot
import xyz.liecosys.papertabs.data.sketch.BoardColors

private const val MOST_POURS = 10
private const val SWEEP_STEP = 8f

internal class BucketTouch(session: SketchSession, density: Float) : SketchTouch(session, density) {
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var sweep: Sweep? = null

    override val isMarking get() = false

    private val color get() = BoardColors.onBoard(SketchTools.bucket, session.sketch.board)

    override fun begin(x: Float, y: Float, time: Long): Boolean {
        startX = x
        startY = y
        return true
    }

    override fun move(x: Float, y: Float, time: Long) {
        val now = sweep
        if (now == null) {
            if (hypot(x - startX, y - startY) < TAP_SLOP * density) return
            sweep = Sweep().also { add(startX, startY, it) }
        } else if (hypot(x - lastX, y - lastY) >= SWEEP_STEP * density) {
            val steps = (hypot(x - lastX, y - lastY) / (SWEEP_STEP * 2 * density)).toInt().coerceIn(1, 40)
            val fromX = lastX
            val fromY = lastY
            for (i in 1..steps) add(fromX + (x - fromX) * i / steps, fromY + (y - fromY) * i / steps, now)
        }
    }

    private fun add(x: Float, y: Float, sweep: Sweep) {
        lastX = x
        lastY = y
        session.pours += Pour(worldX(x), worldY(y), view, color, sweep)
    }

    override fun end(x: Float, y: Float, time: Long) {
        if (sweep != null) return
        val wx = worldX(x)
        val wy = worldY(y)
        val waiting = session.pours
        val first = waiting.firstOrNull()?.takeIf { it.isSlow && hypot(it.x - wx, it.y - wy) * view.scale < HANDLE_REACH * density }
        if (first != null) session.pours = waiting - first
        else if (waiting.count { it.sweep == null } < MOST_POURS) session.pours = waiting + Pour(wx, wy, view, color)
    }

    override fun cancel() {
        val now = sweep ?: return
        session.pours = session.pours.filter { it.sweep !== now }
        if (now.isBegun && session.sketch === now.made) session.undo()
    }
}
