// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.hypot
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.Words

internal class RubTouch(session: SketchSession, density: Float, private val onFull: () -> Unit) : SketchTouch(session, density) {
    private var lastX = 0f
    private var lastY = 0f

    override fun begin(x: Float, y: Float, time: Long): Boolean {
        if (session.isOverfull) {
            onFull()
            return false
        }
        val trail = Trail(SketchTools.rubber * density / view.scale)
        trail.points.add(worldX(x), worldY(y))
        trail.points.add(worldX(x), worldY(y))
        session.trail = trail
        lastX = x
        lastY = y
        session.rubbing = x to y
        return true
    }

    override fun move(x: Float, y: Float, time: Long) {
        if (hypot(x - lastX, y - lastY) >= 2f) {
            session.trail?.points?.add(worldX(x), worldY(y))
            session.trailSteps++
            lastX = x
            lastY = y
        }
        session.rubbing = x to y
    }

    override fun end(x: Float, y: Float, time: Long) {
        move(x, y, time)
        session.rubbing = null
        val path = session.trail?.points?.all()
        val radius = session.trail?.radius ?: 0.0
        session.endTrail()
        if (path != null && session.sketch.items.any { (it is Words || it is Photo) && !it.isLocked && isOver(it, path, radius) }) {
            session.sayOnce(R.string.rub_text_stays)
        }
    }

    private fun isOver(item: SketchItem, path: DoubleArray, radius: Double): Boolean {
        val box = SketchEdits.boxOf(item)
        val room = item.bounds.grown(radius)
        return (0 until path.size / 2).any { i ->
            room.holds(path[i * 2], path[i * 2 + 1]) && SketchEdits.isInside(box, path[i * 2], path[i * 2 + 1])
        }
    }
}

internal class WholeTouch(session: SketchSession, density: Float) : SketchTouch(session, density) {
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var isTap = true
    private var hasMissed = false
    private val onlyMarkers = SketchTools.rubWay == RubWay.Highlighter

    override fun begin(x: Float, y: Float, time: Long): Boolean {
        startX = x
        startY = y
        lastX = x
        lastY = y
        take(x, y)
        session.rubbing = x to y
        return true
    }

    private fun take(x: Float, y: Float) {
        val radius = SketchTools.rubber * density / view.scale
        val known = session.wiped
        val more = session.sketch.items.filter {
            it !is Fill && it.id !in known && SketchEdits.isTouched(it, worldX(lastX), worldY(lastY), worldX(x), worldY(y), radius)
        }
        val taken = if (onlyMarkers) more.filter { it is Ink && it.isMarker } else more
        if (taken.size < more.size) hasMissed = true
        if (taken.isNotEmpty()) session.wiped = known + taken.map { it.id }
        lastX = x
        lastY = y
    }

    override fun move(x: Float, y: Float, time: Long) {
        if (hypot(x - startX, y - startY) >= TAP_SLOP * density) isTap = false
        if (hypot(x - lastX, y - lastY) >= 2f) take(x, y)
        session.rubbing = x to y
    }

    override fun end(x: Float, y: Float, time: Long) {
        move(x, y, time)
        session.rubbing = null
        var gone = session.wiped
        if (gone.isEmpty() && isTap && !onlyMarkers) {
            val under = SketchEdits.seenAt(session.sketch.items, worldX(x), worldY(y), 0.0)
            if (under is Fill || under is Words || under is Photo) gone = setOf(under.id)
        }
        session.wiped = emptySet()
        if (gone.isNotEmpty()) session.commit(SketchEdits.without(session.sketch.items, gone))
        else if (onlyMarkers && hasMissed) session.sayOnce(R.string.rub_marker_only)
    }
}
