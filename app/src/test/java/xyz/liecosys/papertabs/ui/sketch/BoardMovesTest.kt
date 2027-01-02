// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.core.app.ApplicationProvider
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.PhoneMemory
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.StoredSketch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w424dp-h946dp-272dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardMovesTest {
    private val wide = 720
    private val tall = 1_608
    private val density = 1.7f
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Default + clock)
    private val tiny = Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
    private val live = SketchPainter(ApplicationProvider.getApplicationContext())
    private val truth = SketchPainter(ApplicationProvider.getApplicationContext())
    private lateinit var session: SketchSession
    private lateinit var films: SketchFilms
    private var now = 1_000_000_000L

    @After
    fun stop() = scope.cancel()

    private var liveNanos = 5_000_000L
    private var isShort = false

    private class Report(val name: String) {
        val sharp = ArrayList<Double>()
        var most = 0L
        var slowest = 0L
        var slow = 0
        var swaps = 0
        override fun toString() =
            "%-26s frames %3d  sharpest worst %.2f  below half %2d%%  swaps %2d  memory %3d MB  slowest draw %.1f ms  over 3 ms %d".format(
                name, sharp.size, sharp.minOrNull()
                    ?: 1.0, sharp.count { it < 0.45 } * 100 / sharp.size.coerceAtLeast(1), swaps, most shr 20, slowest / 1e6, slow
            )
    }

    private fun open(sketch: Sketch) {
        session = SketchSession(1, StoredSketch(sketch, false, null), null)
        session.resize(wide.toDouble(), tall.toDouble(), density)
        films = SketchFilms(ApplicationProvider.getApplicationContext(), session, LIMIT, liveNanos)
        scope.launch { films.run { false } }
        calm()
    }

    private fun look(report: Report?) {
        val folder = System.getenv("MOVES") ?: return
        if (report == null || report.sharp.size % 14 != 7 || session.sketch.items.size < 5_000) return
        val seen = picture { canvas ->
            canvas.drawColor(0xFFF5F1E4.toInt())
            films.draw(canvas, films.shown!!, session.view!!, wide.toDouble(), tall.toDouble(), live, now)
        }
        java.io.File(
            folder,
            "${report.name.replace(' ', '-')}-${report.sharp.size + 1_000}.png"
        ).outputStream().use { seen.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tick(report: Report? = null, real: Long = SLOWER_MS) {
        Snapshot.sendApplyNotifications()
        now += FRAME
        clock.sendFrame(now)
        val shown = films.shown
        val view = session.view!!
        if (shown != null) {
            val before = films.sourceNow() to films.isLiveNow()
            val begun = System.nanoTime()
            films.draw(tiny, shown, view, wide.toDouble(), tall.toDouble(), live, now)
            val took = System.nanoTime() - begun
            if (report != null) {
                val film = films.sourceNow()
                report.sharp += if (film == null) 1.0 else min(1.0, film.view.scale / view.scale)
                report.most = maxOf(report.most, films.keptBytes + shown.base.bytes)
                report.slowest = maxOf(report.slowest, took)
                if (took > 3_000_000) report.slow++
                if (before != films.sourceNow() to films.isLiveNow()) report.swaps++
                if (film != null && films.kept.none { it.isAll && it.film === film }) {
                    val seen = view.shown(wide.toDouble(), tall.toDouble())
                    val used = session.sketch.used!!
                    val pixel = 1.5 / view.scale
                    assertTrue("${report.name}: a picture with an edge in view", film.shown.left <= maxOf(seen.left, used.left) + pixel && film.shown.right >= min(seen.right, used.right) - pixel &&
                        film.shown.top <= maxOf(seen.top, used.top) + pixel && film.shown.bottom >= min(seen.bottom, used.bottom) - pixel || !seen.touches(used))
                }
            }
        }
        look(report)
        if (isShort && report != null && report.sharp.size % 20 == 0) PhoneMemory.giveBack()
        Thread.sleep(real)
    }

    private fun calm(least: Int = 60) {
        var still = 0
        val end = System.nanoTime() + 60_000_000_000L
        var before = films.kept
        while (still < least) {
            check(System.nanoTime() < end) { "It never came to rest: ${films.kept.size} pictures" }
            tick(real = 5)
            if (
                films.kept === before &&
                films.shown?.items === session.sketch.items &&
                films.shown?.base?.view == session.view
            ) still++ else still = 0
            before = films.kept
        }
    }

    private fun move(name: String, millis: Int, at: (Double) -> SketchView): Report {
        val report = Report(name)
        session.isZooming = true
        val frames = (millis / 16.7).toInt()
        for (i in 1..frames) {
            session.view = at(i / frames.toDouble())
            tick(report)
        }
        session.isZooming = false
        return report
    }

    private fun trip(name: String, to: SketchView): Report {
        val report = Report(name)
        val tour = session.view!!.tour(to, wide.toDouble(), tall.toDouble())
        val job = scope.launch { films.travel(false, to, tour.lasts, true, tour::at) { session.view = it } }
        val end = System.nanoTime() + 60_000_000_000L
        while (!job.isCompleted) {
            check(System.nanoTime() < end) { "$name never arrived" }
            tick(report)
        }
        assertEquals(to, session.view)
        return report
    }

    private fun picture(draw: (Canvas) -> Unit) = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    private fun off(): Int {
        val seen = picture { films.draw(it, films.shown!!, session.view!!, wide.toDouble(), tall.toDouble(), live, now + 1_000_000_000L) }
        val real = picture { truth.draw(it, session.sketch.items, session.view!!, wide.toFloat(), tall.toFloat(), false) }
        return (0 until tall step 3).sumOf { y ->
            (0 until wide step 3).count { x -> kotlin.math.abs(Color.alpha(seen.getPixel(x, y)) - Color.alpha(real.getPixel(x, y))) > 90 }
        }
    }

    private fun zoom(from: SketchView, to: Double, share: Double) =
        from.zoomed(exp(ln(from.scale) + (ln(to) - ln(from.scale)) * share) / from.scale, 300.0, 700.0, wide.toDouble(), tall.toDouble())

    private fun everyMove(name: String, sketch: Sketch) {
        val out = ArrayList<Report>()
        val begun = System.nanoTime()
        open(sketch)
        println(
            "$name: at rest after ${(System.nanoTime() - begun) / 1_000_000} ms, ${films.kept.size} pictures, ${films.keptBytes shr 20} MB"
        )
        val whole = session.view!!
        val (center, corner) = sketch.spots.map { SketchView(it.x, it.y, it.scale) }
        out += trip("trip to the center", center)
        calm()
        assertTrue("sharp at rest: ${off()}", off() < 400)
        val deep = session.view!!
        out += move("zoom out in 0.7 s", 700) { zoom(deep, whole.scale, it) }
        calm()
        val far = session.view!!
        out += move("zoom in in 0.7 s", 700) { zoom(far, far.scale * 12, it) }
        calm()
        out += move("zoom in in 0.3 s", 300) { zoom(far, far.scale * 12, it) }
        calm()
        out += trip("trip to the corner", corner)
        calm()
        val at = session.view!!
        out += move("slow swipe", 900) { at.moved(-700.0 * it, -300 * it) }
        calm()
        val next = session.view!!
        session.glideTo = next.moved(2_800.0, 1_500.0)
        out += move("fast flick", 600) { next.moved(2_800.0 * (1 - Math.pow(1 - it, 3.0)), 1_500 * (1 - Math.pow(1 - it, 3.0))) }
        session.glideTo = null
        calm()
        out += trip("corner to center", center)
        calm()
        out += trip("Show everything", whole)
        calm()
        out += trip("and back", center)
        calm()
        assertTrue("sharp at rest: ${off()}", off() < 400)
        session.commit(session.sketch.items.drop(3))
        val edit = System.nanoTime()
        while (films.shown!!.items !== session.sketch.items) tick(real = 1)
        val took = (System.nanoTime() - edit) / 1_000_000
        val left = session.view!!
        out += move("zoom out after an edit", 500) { zoom(left, left.scale / 6, it) }
        assertTrue("the edit is everywhere: ${off()}", off() < 1_500)
        calm()
        assertTrue("sharp at rest: ${off()}", off() < 400)
        println("$name: an edit shows after $took ms")
        out.forEach {
            println("$name: $it")
            assertTrue("$it", it.most <= LIMIT + 3 * 11L * 1024 * 1024)
        }
    }

    @Test
    fun theDemoBoardNeverLooksLikeItLoads() = everyMove("420", DemoBoards.small())

    @Test
    fun theBigDemoBoardNeverLooksLikeItLoads() = everyMove("5000", DemoBoards.big())

    private fun deepMoves(name: String) {
        val sketch = DemoBoards.deep()
        open(sketch)
        val whole = session.view!!
        val out = ArrayList<Report>()
        for (spot in DemoBoards.deepSpots()) {
            out += trip("trip down", spot)
            assertTrue("$name: right on arrival", off() < 400)
            calm()
            assertTrue("$name: right at rest", off() < 400)
        }
        val deep = session.view!!
        out += move("zoom out 1000x in 1 s", 1_000) { zoom(deep, deep.scale / 1_000, it) }
        out += move("zoom in 1000x in 1 s", 1_000) { zoom(deep, deep.scale / 1_000, 1 - it) }
        out += trip("Show everything", whole)
        out.forEach {
            println("$name: $it")
            assertTrue("$it", it.most <= LIMIT + 3 * 11L * 1024 * 1024)
        }
    }

    @Test
    fun aDeepBoardWithGiantLinesMoves() = deepMoves("deep")

    @Test
    fun aPhoneTooSlowToDrawLiveUsesItsPictures() {
        liveNanos = 0
        deepMoves("deep, slow phone")
    }

    @Test
    fun aBoardGoesOnWhenItsPicturesAreTakenAway() {
        open(DemoBoards.small())
        isShort = true
        val out = listOf(trip("to the corner", SketchView(3_800.0, 3_750.0, 2.0)), trip("back", SketchView(2_000.0, 2_000.0, 8.0)))
        assertTrue("right on arrival", off() < 400)
        isShort = false
        calm()
        assertTrue("right at rest", off() < 400)
        out.forEach { assertTrue("$it", it.sharp.size < 900) }
    }

    private companion object {
        const val FRAME = 16_700_000L
        const val SLOWER_MS = 4L
        const val LIMIT = 128L * 1024 * 1024
    }
}
