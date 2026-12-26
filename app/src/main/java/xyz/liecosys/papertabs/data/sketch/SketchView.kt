// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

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

    companion object {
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
