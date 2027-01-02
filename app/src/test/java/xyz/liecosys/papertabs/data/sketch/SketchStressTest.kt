// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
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
class SketchStressTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val rounds = System.getenv("STRESS")?.toInt() ?: 1
    private val png = ByteArrayOutputStream().also {
        Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()
    private val image = SketchImage(png, 40, 30)

    private inner class Hand(seed: Int) {
        val random = Random(seed)
        var items: List<SketchItem> = emptyList()
        var slowest = 0L
        var fills = 0

        private val nextId get() = (items.maxOfOrNull { it.id } ?: 0) + 1
        private fun some(from: Double, to: Double) = random.nextDouble(from, to)
        private fun color() = random.nextInt() or (0xFF shl 24)

        private fun line(x: Double, y: Double, size: Double): DoubleArray = when (random.nextInt(4)) {
            0 -> doubleArrayOf(x, y)
            1 -> DoubleArray(2 * random.nextInt(2, 90)).also { p ->
                p[0] = x
                p[1] = y
                for (i in 2 until p.size) p[i] = p[i - 2] + some(-size, size) * 0.2
            }
            else -> {
                val turn = some(4.0, 6.6)
                val steps = random.nextInt(6, 70)
                DoubleArray(steps * 2) { i -> (i / 2 * turn / steps).let { if (i % 2 == 0) x + size * cos(it) else y + size * sin(it) } }
            }
        }

        fun step() {
            val size = 10.0.pow(some(-2.0, 3.0))
            val near = items.randomOrNull(random)?.takeIf { random.nextInt(3) > 0 }?.bounds
            val x = near?.let { it.left + it.width * some(-0.1, 1.1) } ?: some(-500.0, 500.0)
            val y = near?.let { it.top + it.height * some(-0.1, 1.1) } ?: some(-500.0, 500.0)
            val someIds = items.filter { random.nextInt(3) == 0 }.mapTo(HashSet()) { it.id }
            when (random.nextInt(16)) {
                0, 1, 2 -> {
                    val points = line(x, y, size)
                    val weights = if (random.nextBoolean()) FloatArray(points.size / 2) { random.nextFloat() * 1.6f + 0.2f } else null
                    items = items + Ink(
                        nextId,
                        color(),
                        size * some(0.01, 0.4),
                        random.nextInt(4) == 0,
                        points,
                        weights,
                        Dash.entries.random(random)
                    )
                }
                3 -> items = items + Shape(
                    nextId, Form.entries.random(random), x, y, size, some(-size, size), some(-size, size), size * some(0.0, 1.0),
                    doubleArrayOf(
                        -1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0
                    ), color(), size * some(0.0, 0.2), if (random.nextBoolean()) color() else 0,
                    random.nextBoolean(), Dash.entries.random(random),
                    if (random.nextBoolean()) "Label <&> \u0645\u0631\u062D\u0628\u0627" else "", size * 0.2
                )
                4 -> items = SketchEdits.settled(items + SketchEdits.attached(
                    Arrow(
                        nextId,
                        x,
                        y,
                        x + some(-size, size),
                        y + some(-size, size),
                        some(-1.0, 1.0),
                        random.nextBoolean(),
                        true,
                        color(),
                        size * 0.05,
                        Dash.Solid,
                        0,
                        0
                    ), items, size * 0.2
                ))
                5 -> items = items + SketchText.measured(
                    context,
                    Words(nextId, x, y, "Text \u4F60\u597D \uD83C\uDFA8 $size", size * 0.3, color(), size * 4, 0.0),
                    size * 4
                )
                6 -> items = items + Photo(nextId, x, y, size, size * 0.75, image)
                7, 8, 9 -> {
                    val wide = size * some(0.5, 6.0)
                    val from = System.nanoTime()
                    val done = SketchBucket.pour(
                        items,
                        x,
                        y,
                        Bounds(x - wide, y - wide * 2, x + wide, y + wide * 2),
                        wide / 180,
                        color(),
                        nextId
                    )
                    slowest = maxOf(slowest, (System.nanoTime() - from) / 1_000_000)
                    if (done?.made != null) {
                        fills++
                        assertEquals(items.map { it.id }.toSet() + done.made!!.id, done.items.map { it.id }.toSet())
                        assertEquals(items.map { it.id }, done.items.map { it.id }.filter { it != done.made!!.id })
                    }
                    items = done?.items ?: items
                }
                10, 11 -> items = SketchEdits.rubbed(items, line(x, y, size), size * some(0.02, 0.6))
                12 -> items = SketchEdits.changed(
                    items,
                    someIds,
                    Change(x, y, x + some(-size, size), y + some(-size, size), some(0.2, 3.0), some(0.2, 3.0))
                )
                13 -> items = SketchEdits.settled(items + SketchEdits.copies(items.filter { it.id in someIds }.take(5), nextId, size, size))
                14 -> items = if (random.nextInt(3) == 0) SketchEdits.without(
                    items,
                    someIds.take(3).toSet()
                ) else items.map { if (it.id in someIds) it.colored(color()) else it }
                15 -> {
                    val seen = SketchEdits.itemAt(items, x, y, size * 0.1)
                    if (seen != null) assertTrue(seen.id in SketchEdits.wholeThing(items, seen))
                    SketchEdits.inLasso(items, line(x, y, size * 3))
                }
            }
        }
    }

    @Test
    fun randomDrawingsStayWhole() {
        var slowest = 0L
        var fills = 0
        for (seed in 1..6 * rounds) {
            val hand = Hand(seed)
            repeat(70) { step ->
                try {
                    hand.step()
                } catch (problem: Throwable) {
                    throw AssertionError("seed $seed step $step", problem)
                }
                assertEquals("seed $seed step $step", hand.items.size, hand.items.distinctBy { it.id }.size)
            }
            slowest = maxOf(slowest, hand.slowest)
            fills += hand.fills
            if (hand.items.isEmpty()) continue
            val sketch = Sketch(
                hand.items,
                listOf(Spot(1.0, 2.0, 3.0, 1)),
                Paper.entries.random(hand.random),
                if (seed % 2 == 0) 0xFF203040.toInt() else 0
            )
            val file = SketchFile.write(sketch)
            val back = SketchFile.read(file).sketch
            assertArrayEquals("seed $seed", SketchFile.write(back), SketchFile.write(SketchFile.read(SketchFile.write(back)).sketch))
            assertEquals("seed $seed", file.size, SketchFile.write(back).size)
            assertEquals("seed $seed", sketch.items.map { it::class to it.id }, back.items.map { it::class to it.id })
            assertTrue("seed $seed can be shared", SketchShare.isSafe(back))
            val used = sketch.used!!
            for (scale in listOf(1e-5, 1e-3, 0.1, 1.0, 40.0, 1e5)) {
                SketchPicture.drawn(
                    context,
                    sketch,
                    SketchView(used.centerX, used.centerY, scale),
                    160,
                    300,
                    hand.random.nextBoolean()
                ).recycle()
            }
            val svg = SketchExport.write(context, sketch, SketchFormat.Svg)
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.inputStream())
            assertTrue("seed $seed", !String(svg).contains("NaN") && !String(svg).contains("Infinity"))
            val page = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            SketchExport.page(context, Canvas(page), sketch, used, 200 / maxOf(used.width, used.height, 1e-6))
        }
        println("slowest pour $slowest ms, $fills fills")
        assertTrue(fills > 0)
    }

    @Test
    fun aFullBoardStaysUsable() {
        val items = (0 until 780).map { n ->
            val x = n % 26 * 60.0
            val y = n / 26 * 60.0
            Ink(
                n + 1L,
                BLACK_INK,
                2.0,
                false,
                DoubleArray(1_000) { i ->
                    (i / 2 * 0.05).let { if (i % 2 == 0) x + (20 + i * 0.01) * cos(it) else y + (20 + i * 0.01) * sin(it) }
                }
            )
        }
        val sketch = Sketch(items)
        fun <T> timed(name: String, work: () -> T): T {
            val from = System.nanoTime()
            val done = work()
            val took = (System.nanoTime() - from) / 1_000_000
            println("$name $took ms")
            assertTrue("$name took $took ms", took < 15_000)
            return done
        }
        repeat(2) {
            timed("picture") { SketchPicture.drawn(context, sketch, SketchView(780.0, 900.0, 0.7), 1_400, 3_000, false).recycle() }
            timed("pour between") { SketchBucket.pour(items, 750.0, 930.0, Bounds(600.0, 600.0, 960.0, 1_380.0), 1.0, 1, 9_999) }
            timed("pour inside") { SketchBucket.pour(items, 780.0, 900.0, Bounds(600.0, 600.0, 960.0, 1_380.0), 1.0, 1, 9_999) }
            timed("pour from very near") {
                SketchBucket.pour(items, 780.0, 900.0, Bounds(779.99, 899.99, 780.01, 900.03), 0.00005, 1, 9_999)
            }
            val file = timed("write") { SketchShare.write(sketch, null) }
            assertEquals(items.size, timed("read") { SketchShare.read(file, null).sketch }.items.size)
            val locked = timed("write locked") { SketchShare.write(sketch, "river lamp stone") }
            timed("read locked") { SketchShare.read(locked, "river lamp stone") }
            timed("erase") { SketchEdits.rubbed(items, DoubleArray(200) { i -> if (i % 2 == 0) i * 7.0 else i * 6.0 }, 10.0) }
        }
    }

    @Test
    fun brokenFilesNeverBreakAnything() {
        var kept = 0
        for (seed in 1..3 * rounds) {
            val hand = Hand(100 + seed)
            repeat(40) { hand.step() }
            val good = SketchFile.write(Sketch(hand.items, board = 0xFF203040.toInt()))
            repeat(150) { turn ->
                val bad = good.copyOf(if (turn % 10 == 0) hand.random.nextInt(good.size) else good.size)
                repeat(1 + hand.random.nextInt(4)) {
                    if (bad.isNotEmpty()) bad[hand.random.nextInt(bad.size)] = hand.random.nextInt().toByte()
                }
                val from = System.nanoTime()
                val sketch = runCatching { SketchFile.read(bad).sketch }.getOrNull()
                if (sketch != null && runCatching { SketchShare.isSafe(sketch) }.getOrDefault(false)) {
                    kept++
                    val used = sketch.used!!
                    try {
                        SketchPicture.drawn(context, sketch, 300, false).recycle()
                        SketchPicture.drawn(context, sketch, SketchView(used.centerX, used.centerY, 1e5), 160, 300, true).recycle()
                    } catch (problem: Throwable) {
                        throw AssertionError("seed $seed turn $turn", problem)
                    }
                }
                val took = (System.nanoTime() - from) / 1_000_000
                assertTrue("seed $seed turn $turn took $took ms", took < 8_000)
            }
        }
        println("$kept changed files were still drawings")
        assertTrue(kept > 0)
    }
}
