package xyz.liecosys.papertabs.data.sketch

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapeGuessTest {
    private class Hand(seed: Int) {
        val random = Random(seed)
        fun near(by: Double) = random.nextDouble(-by, by)
    }

    private fun line(vararg corners: Double): DoubleArray {
        val out = ArrayList<Double>()
        for (i in 0 until corners.size / 2 - 1) {
            val steps = (hypot(corners[i * 2 + 2] - corners[i * 2], corners[i * 2 + 3] - corners[i * 2 + 1]) / 6).toInt().coerceAtLeast(2)
            for (s in 0 until steps) {
                out += corners[i * 2] + (corners[i * 2 + 2] - corners[i * 2]) * s / steps
                out += corners[i * 2 + 1] + (corners[i * 2 + 3] - corners[i * 2 + 1]) * s / steps
            }
        }
        out += corners[corners.size - 2]
        out += corners[corners.size - 1]
        return out.toDoubleArray()
    }

    private fun arc(x: Double, y: Double, rx: Double, ry: Double, from: Double, sweep: Double, steps: Int = 60) =
        DoubleArray((steps + 1) * 2) {
            val angle = from + sweep * (it / 2) / steps
            if (it % 2 == 0) x + rx * cos(angle) else y + ry * sin(angle)
        }

    private fun closed(corners: DoubleArray, hand: Hand): DoubleArray {
        val n = corners.size / 2
        val start = hand.random.nextInt(n)
        val moved = DoubleArray(corners.size) { corners[(it + start * 2) % corners.size] + hand.near(5.0) }
        return line(*moved, moved[0] + hand.near(9.0), moved[1] + hand.near(9.0))
    }

    private fun rough(points: DoubleArray, hand: Hand, lean: Double = 0.09): DoubleArray {
        val angle = hand.near(lean)
        val wobble = List(3) { Triple(hand.near(2.6), hand.near(2.6), hand.random.nextDouble(PI * 2)) }
        val n = points.size / 2
        val drawn = DoubleArray(points.size) { i ->
            val x = points[i - i % 2]
            val y = points[i - i % 2 + 1]
            val t = (i / 2) / n.toDouble() * 2 * PI
            val off = wobble.withIndex().sumOf { (k, w) -> (if (i % 2 == 0) w.first else w.second) * sin(t * (k + 1) + w.third) }
            (if (i % 2 == 0) x * cos(angle) - y * sin(angle) else x * sin(angle) + y * cos(angle)) + off + hand.near(0.8)
        }
        return if (hand.random.nextBoolean()) drawn else DoubleArray(drawn.size) { drawn[drawn.size - 2 - (it - it % 2) + it % 2] }
    }

    private fun polygon(n: Int, r: Double = 100.0) = DoubleArray(n * 2) {
        val angle = -PI / 2 + 2 * PI * (it / 2) / n
        if (it % 2 == 0) r * cos(angle) else r * sin(angle)
    }

    private fun star(n: Int, inner: Double) = DoubleArray(n * 4) {
        val r = if (it / 2 % 2 == 0) 100.0 else 100 * inner
        val angle = -PI / 2 + PI * (it / 2) / n
        if (it % 2 == 0) r * cos(angle) else r * sin(angle)
    }

    private fun nameOf(guess: Guess?): String = when (guess) {
        null -> "nothing"
        is Guess.Head -> "head"
        is Guess.Line -> (if (guess.bend != 0.0) "bent " else "") + when {
            guess.hasStart && guess.hasEnd -> "double"
            guess.hasStart || guess.hasEnd -> "arrow"
            else -> "line"
        }
        is Guess.Closed -> if (guess.form == Form.Polygon) "polygon ${guess.corners.size / 2}" else guess.form.name
    }

    private fun check(name: String, wanted: String, least: Int = 95, draw: (Hand) -> DoubleArray): String? {
        val seen = (0 until 100).groupingBy { seed -> nameOf(ShapeGuess.of(draw(Hand(seed)))) }.eachCount()
        if ((seen[wanted] ?: 0) < 100) println("%-18s %s".format(name, seen.entries.sortedByDescending { it.value }))
        return if ((seen[wanted] ?: 0) >= least) null else "$name: $seen"
    }

    @Test
    fun roughDrawingsBecomeTheShapeThatWasMeant() {
        fun head(x: Double, y: Double, angle: Double, size: Double) = doubleArrayOf(
            x + size * cos(angle + PI - 0.5), y + size * sin(angle + PI - 0.5), x, y, x + size * cos(angle + PI + 0.5),
            y + size * sin(angle + PI + 0.5)
        )
        val problems = listOfNotNull(
            check("line", "line") { rough(line(-100.0, it.near(40.0), 100.0, 0.0), it) },
            check("arrow", "arrow") { rough(line(-100.0, 0.0, 100.0, 0.0, *head(100.0, 0.0, 0.0, 35 + it.near(10.0))), it, 3.0) },
            check("short head", "arrow") { rough(line(-150.0, 0.0, 150.0, 0.0, *head(150.0, 0.0, 0.0, 30.0)), it, 3.0) },
            check("double arrow", "double") { h ->
                val first = head(-100.0, 0.0, PI, 34.0)
                rough(line(*first, -100.0, 0.0, 100.0, 0.0, *head(100.0, 0.0, 0.0, 34.0)), h, 3.0)
            },
            check("curved arrow", "bent arrow") { h ->
                val c = arc(0.0, 60.0, 110.0, 100.0, PI, PI)
                val end = head(110.0, 60.0, PI / 2 - 0.35, 36.0)
                rough(c + end, h, 3.0)
            },
            check("curve", "bent line") { rough(arc(0.0, 60.0, 120.0, 70.0, PI + 0.2, PI - 0.4), it, 3.0) },
            check("circle", "Oval") { rough(arc(0.0, 0.0, 90.0, 90.0, it.near(3.0), 2 * PI + it.near(0.25)), it) },
            check("oval", "Oval") { rough(arc(0.0, 0.0, 120.0, 65.0, it.near(3.0), 2 * PI + it.near(0.25)), it, 1.5) },
            check("small oval", "Oval") { rough(arc(0.0, 0.0, 60.0, 45.0, it.near(3.0), 2 * PI + it.near(0.2)), it) },
            check("box", "polygon 4") { rough(closed(doubleArrayOf(-110.0, -60.0, 110.0, -60.0, 110.0, 60.0, -110.0, 60.0), it), it) },
            check("square", "polygon 4") { rough(closed(doubleArrayOf(-80.0, -80.0, 80.0, -80.0, 80.0, 80.0, -80.0, 80.0), it), it, 0.8) },
            check("diamond", "polygon 4") { rough(closed(polygon(4), it), it) },
            check("triangle", "polygon 3") { rough(closed(polygon(3), it), it) },
            check("wide triangle", "polygon 3") { rough(closed(doubleArrayOf(-120.0, 50.0, 120.0, 50.0, -120.0, -60.0), it), it) },
            check("pentagon", "polygon 5", 90) { rough(closed(polygon(5), it), it) },
            check("hexagon", "polygon 6", 85) { rough(closed(polygon(6), it), it) },
            check("octagon", "polygon 8", 60) { rough(closed(polygon(8), it), it) },
            check("tilted oval", "Oval") { h ->
                rough(
                    arc(0.0, 0.0, 120.0, 60.0, h.near(3.0), 2 * PI).let { p ->
                        DoubleArray(p.size) { i ->
                            val x = p[i - i % 2]
                            val y = p[i - i % 2 + 1]
                            if (i % 2 == 0) x * 0.8 - y * 0.6 else x * 0.6 + y * 0.8
                        }
                    },
                    h
                )
            },
            check("thin box", "polygon 4") { rough(closed(doubleArrayOf(-150.0, -30.0, 150.0, -30.0, 150.0, 30.0, -150.0, 30.0), it), it) },
            check("cylinder body first", "Cylinder") { h ->
                rough(
                    line(60.0, -80.0, 60.0, 80.0) + arc(
                        0.0,
                        80.0,
                        60.0,
                        17.0,
                        0.0,
                        PI,
                        30
                    ) + line(-60.0, 80.0, -60.0, -80.0) + arc(0.0, -80.0, 60.0, 17.0, PI, 2 * PI),
                    h,
                    0.05
                )
            },
            check("star", "polygon 10") { rough(closed(star(5, 0.42), it), it) },
            check("crossed star", "polygon 10") { h ->
                rough(closed(polygon(5).let { p -> DoubleArray(10) { i -> p[(i / 2 * 2 % 5) * 2 + i % 2] } }, h), h)
            },
            check("six star", "polygon 12", 90) { rough(closed(star(6, 0.55), it), it) },
            check("bubble", "Bubble") { h ->
                val body = arc(0.0, 0.0, 110.0, 75.0, 2.35, 2 * PI - 0.5)
                rough(body + line(-40.0, 68.0, -75.0, 125.0, body[0], body[1]), h)
            },
            check("box bubble", "Bubble", 90) { h ->
                rough(line(-60.0, 60.0, -110.0, 60.0, -110.0, -60.0, 110.0, -60.0, 110.0, 60.0, -20.0, 60.0, -60.0, 115.0, -60.0, 60.0), h)
            },
            check("cloud", "Cloud") { h ->
                val n = 6 + h.random.nextInt(4)
                var all = DoubleArray(0)
                for (i in 0 until n) {
                    val a = 2 * PI * i / n
                    val b = 2 * PI * (i + 1) / n
                    val x1 = 90 * cos(a)
                    val y1 = 60 * sin(a)
                    val x2 = 90 * cos(b)
                    val y2 = 60 * sin(b)
                    val r = hypot(x2 - x1, y2 - y1) / 2
                    all += arc((x1 + x2) / 2, (y1 + y2) / 2, r, r, kotlin.math.atan2(y1 - y2, x1 - x2), PI, 16)
                }
                rough(all, h)
            },
            check("cylinder", "Cylinder") { h ->
                val top = arc(0.0, -80.0, 60.0, 17.0, PI, 2 * PI)
                rough(
                    top + line(-60.0, -80.0, -60.0, 80.0) + arc(0.0, 80.0, 60.0, 17.0, PI, -PI, 30) + line(60.0, 80.0, 60.0, -80.0),
                    h,
                    0.05
                )
            },
            check("head", "head", 90) { rough(line(-40.0, -40.0, 0.0, 0.0, -40.0, 40.0), it, 3.0) },
            check("scribble S", "nothing") {
                rough(arc(0.0, -50.0, 50.0, 50.0, 0.0, -1.5 * PI) + arc(0.0, 50.0, 50.0, 50.0, -PI / 2, 1.5 * PI), it)
            },
            check("zigzag", "nothing") { rough(line(-100.0, 0.0, -60.0, 60.0, -20.0, 0.0, 20.0, 60.0, 60.0, 0.0, 100.0, 60.0), it) },
            check("wave", "nothing") { h -> rough(DoubleArray(160) { if (it % 2 == 0) it * 2.0 else 40 * sin(it / 12.0) }, h) }
        )
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
