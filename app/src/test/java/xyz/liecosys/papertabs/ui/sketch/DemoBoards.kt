// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Spot

internal object DemoBoards {
    private val Colors = listOf(0xFF1A1A1A, 0xFFD93025, 0xFF0B57D0, 0xFF188038, 0xFFF9AB00, 0xFFA142F4).map { it.toInt() }
    private const val PHONE_WIDE = 720.0

    fun small() = made(420, 4_000.0)
    fun big() = made(5_000, 14_000.0)

    private fun made(count: Int, side: Double): Sketch {
        var seed = 7L
        fun rnd(): Double {
            seed = seed * 16_807 % 2_147_483_647
            return seed / 2_147_483_647.0
        }
        val items = ArrayList<SketchItem>()
        fun line(color: Int, wide: Double, count: Int, at: (Double) -> Pair<Double, Double>) {
            val points = DoubleArray(count * 2)
            repeat(count) { i -> at(i / (count - 1.0)).let { (x, y) -> points[i * 2] = x; points[i * 2 + 1] = y } }
            items += Ink(items.size + 1L, color, wide, false, points)
        }
        repeat(count) { i ->
            val isNear = i < 30
            val x = if (isNear) side / 2 + (rnd() - 0.5) * 160 else rnd() * side
            val y = if (isNear) side / 2 + (rnd() - 0.5) * 220 else rnd() * side
            val r = if (isNear) 6 + rnd() * 12 else 20 + rnd() * 70
            val kind = floor(rnd() * 4).toInt()
            val color = Colors[floor(rnd() * 6).toInt()]
            val a = rnd() * 6
            when (kind) {
                0 -> line(color, 0.12 * r, 48) { x + r * cos(it * 2 * PI) to y + r * sin(it * 2 * PI) }
                1 -> line(color, 0.12 * r, 48) { val q = it * 2 - 1; x + 1.3 * q * r to y + 0.4 * r * sin(7 * q + a) }
                2 -> line(color, 0.12 * r, 140) {
                    val g = it * 2 * PI
                    val d = r * (0.55 + 0.45 * cos(5 * g))
                    x + d * cos(g + a) to y + d * sin(g + a)
                }
                else -> repeat(4) { k ->
                    val level = y - 0.7 * r + 0.45 * k * r
                    line(color, 0.12 * r, 2) { x - r + it * (r + r * (if (k % 2 == 1) 0.5 else 0.95)) to level }
                }
            }
        }
        val spots = listOf(
            Spot(side / 2, side / 2, PHONE_WIDE / 85, 1, "Center"),
            Spot(side - 200, side - 250, PHONE_WIDE / 400, 2, "Far corner")
        )
        return Sketch(items, spots)
    }

    private const val DEEPER = 40.0
    private const val FLOORS = 8

    fun deep(): Sketch {
        val items = ArrayList<SketchItem>()
        var size = 4e6
        for (floor in 0 until FLOORS) {
            val ring = DoubleArray(242) { i -> (i / 2 * 3 * PI / 180).let { size * if (i % 2 == 0) cos(it) - 1 else sin(it) } }
            val color = listOf(0xFFD93025, 0xFF188038, 0xFF0B57D0, 0xFFFBBC04)[floor % 4].toInt()
            items += Ink(items.size + 1L, color, size / 45, false, ring)
            items += Ink(
                items.size + 1L,
                color,
                size / 160,
                floor % 2 == 1,
                DoubleArray(160) { i -> size * if (i % 2 == 0) i / 160.0 - 0.5 else 0.2 * sin(i / 9.0) }
            )
            items += Arrow(
                items.size + 1L,
                -size,
                size / 9,
                size / 2,
                -size / 7,
                0.2,
                true,
                true,
                color,
                size / 70,
                if (floor % 3 == 0) Dash.Dashed else Dash.Solid
            )
            size /= DEEPER
        }
        return Sketch(items)
    }

    fun deepSpots() = listOf(4e4, 1.0, 1e-5).map { size -> SketchView(0.0, 0.0, 300.0 / size) } + SketchView(-4e6 / 90, 0.0, 1e5)
}
