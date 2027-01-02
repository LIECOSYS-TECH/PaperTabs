// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.app.Application
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchDeepTest {
    private val wide = 720.0
    private val tall = 1_608.0

    private fun scribble(random: Random, count: Int) = DoubleArray(count * 2) {
        val turn = it / 2 * 0.35
        val far = 60 + 40 * sin(turn * 0.31) + random.nextDouble(-4.0, 4.0)
        far * if (it % 2 == 0) cos(turn) else sin(turn)
    }

    private fun everyKind(): List<Pair<String, List<Trace>>> {
        val random = Random(7)
        val square = doubleArrayOf(-1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0)
        val weights = FloatArray(80) { 0.4f + 0.9f * (it % 10) / 10 }
        val out = ArrayList<Pair<String, List<Trace>>>()
        for (dash in Dash.entries) for (width in listOf(0.7, 9.0, 40.0)) {
            out += "pen $dash $width" to Ink(1, BLACK_INK, width, false, scribble(random, 80), weights, dash).traces
            out += "long pen $dash $width" to Ink(1, BLACK_INK, width, false, scribble(random, 1_500), null, dash).traces
            out += "arrow $dash $width" to Arrow(1, -90.0, -20.0, 80.0, 30.0, 0.3, true, true, BLACK_INK, width, dash).traces
            for (form in listOf(Form.Polygon, Form.Oval)) {
                val corners = if (form == Form.Polygon) square else doubleArrayOf()
                out += "$form $dash $width" to Shape(
                    1, form, 0.0, 0.0, 70.0, 10.0, -8.0, 50.0, corners, BLACK_INK, width, dash = dash
                ).traces
            }
        }
        out += "marker" to Ink(1, BLACK_INK, 30.0, true, scribble(random, 60)).traces
        out += "dot" to Ink(1, BLACK_INK, 30.0, false, doubleArrayOf(3.0, 4.0)).traces
        out += "erased" to Rub(scribble(random, 60), 25.0).let { listOf(Trace(Curves.through(it.points, null), it.width)) }
        return out
    }

    private fun spots(traces: List<Trace>, random: Random): List<Pair<Double, Double>> {
        val trace = traces[random.nextInt(traces.size)]
        val flat = trace.curves.flatten(trace.width / 50, null)
        val i = random.nextInt(max(1, flat.size - 1))
        val dx = if (flat.size > 1) flat.x(i + 1) - flat.x(i) else 1.0
        val dy = if (flat.size > 1) flat.y(i + 1) - flat.y(i) else 0.0
        val long = hypot(dx, dy).takeIf { it > 0 } ?: 1.0
        val half = trace.width / 2 * flat.weight(i)
        return listOf(0.0, 0.5, 0.98, 1.0, 1.3).map { flat.x(i) - dy / long * half * it to flat.y(i) + dx / long * half * it }
    }

    private fun isIn(contours: List<DoubleArray>, x: Double, y: Double): Boolean {
        var turns = 0
        for (points in contours) for (i in 0 until points.size / 2) {
            val j = (i + 1) % (points.size / 2)
            val y1 = points[i * 2 + 1]
            val y2 = points[j * 2 + 1]
            if ((y1 <= y) == (y2 <= y)) continue
            val at = points[i * 2] + (y - y1) / (y2 - y1) * (points[j * 2] - points[i * 2])
            if (at > x) turns += if (y2 > y1) 1 else -1
        }
        return turns != 0
    }

    @Test
    fun aGiantLineCostsNoMoreThanWhatIsInView() {
        val random = Random(11)
        for ((name, traces) in everyKind()) repeat(6) {
            for ((x, y) in spots(traces, random)) for (power in listOf(1e4, 1e6, 1e8, 1e10)) {
                val near = Bounds(x - wide / power, y - tall / power, x + wide / power, y + tall / power)
                val outline = Outline(0.18 / power, near)
                traces.forEach(outline::stroke)
                val points = outline.contours.sumOf { it.size / 2 }
                assertTrue("$name at ${power}x: $points points", points < 6_000)
            }
        }
    }

    @Test
    fun aGiantLineLooksTheSameAsWhenAllOfItIsBuilt() {
        val random = Random(5)
        var compared = 0
        for ((name, traces) in everyKind().filter { (name, _) -> "long" !in name && "0.7" !in name }) for ((x, y) in spots(traces, random)) {
            val scale = 400.0
            val near = Bounds(x - wide / scale / 2, y - tall / scale / 2, x + wide / scale / 2, y + tall / scale / 2)
            val part = Outline(0.18 / scale, near).also { traces.forEach(it::stroke) }.contours
            val whole = Outline(0.18 / scale, null).also { traces.forEach(it::stroke) }.contours
            repeat(25) {
                val px = near.left + near.width * random.nextDouble(0.01, 0.99)
                val py = near.top + near.height * random.nextDouble(0.01, 0.99)
                val step = 1.5 / scale
                val expected = isIn(whole, px, py)
                if (listOf(-step, step).all { isIn(whole, px + it, py) == expected && isIn(whole, px, py + it) == expected }) {
                    compared++
                    assertEquals("$name at $px $py", expected, isIn(part, px, py))
                }
            }
        }
        assertTrue("$compared", compared > 1_000)
    }
}
