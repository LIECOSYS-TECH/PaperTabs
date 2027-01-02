// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

data class SketchView(val x: Double, val y: Double, val scale: Double) {
    fun screenX(worldX: Double, width: Double) = (worldX - x) * scale + width / 2
    fun screenY(worldY: Double, height: Double) = (worldY - y) * scale + height / 2
    fun worldX(screenX: Double, width: Double) = (screenX - width / 2) / scale + x
    fun worldY(screenY: Double, height: Double) = (screenY - height / 2) / scale + y

    fun shown(width: Double, height: Double) =
        Bounds(x - width / 2 / scale, y - height / 2 / scale, x + width / 2 / scale, y + height / 2 / scale)

    fun moved(dx: Double, dy: Double) = kept(x - dx / scale, y - dy / scale, scale)

    fun zoomed(by: Double, atX: Double, atY: Double, width: Double, height: Double): SketchView {
        val next = (scale * by).coerceIn(FARTHEST, CLOSEST)
        val holdX = worldX(atX, width)
        val holdY = worldY(atY, height)
        return kept(holdX - (atX - width / 2) / next, holdY - (atY - height / 2) / next, next)
    }

    fun toward(to: SketchView, share: Double): SketchView {
        if (share <= 0.0) return this
        if (share >= 1.0) return to
        val next = exp(ln(scale) + (ln(to.scale) - ln(scale)) * share)
        val span = 1 / to.scale - 1 / scale
        val part = if (abs(ln(to.scale / scale)) < 1e-3) share else (1 / next - 1 / scale) / span
        return SketchView(x + (to.x - x) * part, y + (to.y - y) * part, next)
    }

    fun tour(to: SketchView, width: Double, height: Double): Tour {
        val here = shown(width, height)
        val there = to.shown(width, height)
        val all = here.joined(there)
        val both = min(width / all.width, height / all.height).coerceIn(FARTHEST, CLOSEST)
        val isTogether = both >= min(scale, to.scale) * 0.98 || here.holds(to.x, to.y)
        val zoomed = if (isTogether) abs(ln(to.scale / scale)) else ln(scale / both) + ln(to.scale / both)
        val moved = if (isTogether) hypot(to.x - x, to.y - y) * max(scale, to.scale).coerceAtMost(min(scale, to.scale) * 4) / width else 1.0
        return Tour(
            this,
            to,
            (width / both).takeUnless { isTogether },
            width,
            (NEAR_MS + FAR_MS * (zoomed / 9 + moved * 0.25).coerceAtMost(1.7)).toInt()
        )
    }

    companion object {
        private const val NEAR_MS = 1_500
        private const val FAR_MS = 1_700
        const val FARTHEST = 1e-5
        const val CLOSEST = 1e5
        private const val EDGE = 1e9

        private fun kept(x: Double, y: Double, scale: Double) = SketchView(x.coerceIn(-EDGE, EDGE), y.coerceIn(-EDGE, EDGE), scale)

        fun fitting(used: Bounds, width: Double, height: Double, margin: Double, most: Double = CLOSEST): SketchView {
            val roomX = (width - 2 * margin).coerceAtLeast(1.0)
            val roomY = (height - 2 * margin).coerceAtLeast(1.0)
            val scale = min(roomX / used.width.coerceAtLeast(1e-9), roomY / used.height.coerceAtLeast(1e-9))
            return SketchView(used.centerX, used.centerY, scale.coerceIn(FARTHEST, minOf(CLOSEST, most)))
        }
    }
}

class Tour(private val from: SketchView, private val to: SketchView, widest: Double?, private val width: Double, val lasts: Int) {
    private val far = hypot(to.x - from.x, to.y - from.y)
    private val start = width / from.scale
    private val end = width / to.scale
    private val bend = if (widest == null) 0.0 else 2 * widest / far
    private val rise = -asinh((end * end - start * start + bend * bend * far * far) / (2 * start * bend * far))
    private val fall = -asinh((end * end - start * start - bend * bend * far * far) / (2 * end * bend * far))

    fun at(share: Double): SketchView {
        if (share <= 0.0) return from
        if (share >= 1.0) return to
        val gone = eased(share)
        if (bend == 0.0) return from.toward(to, gone)
        val now = rise + (fall - rise) * gone
        val part = (start / bend * cosh(rise) * (tanh(now) - tanh(rise)) / far).coerceIn(0.0, 1.0)
        return SketchView(from.x + (to.x - from.x) * part, from.y + (to.y - from.y) * part, width / (start * cosh(rise) / cosh(now)))
    }

    private fun eased(share: Double): Double = if (share > 0.5) 1 - eased(1 - share) else {
        val t = (share / RAMP).coerceAtMost(1.0)
        (RAMP * t * t * t * (1 - t / 2) + (share - RAMP).coerceAtLeast(0.0)) / (1 - RAMP)
    }

    private companion object {
        const val RAMP = 0.4
    }
}
