// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.core.app.ApplicationProvider
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchBucket
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchImage
import xyz.liecosys.papertabs.data.sketch.SketchPainter
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.StoredSketch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchFilmsTest {
    private val wide = 360
    private val tall = 700
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Default + clock)

    private fun wave(id: Long, color: Int, top: Double) = Ink(
        id, color, 14.0, false, DoubleArray(120) { i -> if (i % 2 == 0) 20 + i / 2 * 5.0 else top + 18 * sin(i / 2 * 0.7) }
    )

    private val session = SketchSession(
        1, StoredSketch(Sketch(List(8) { wave(it + 1L, if (it % 2 == 0) Color.BLUE else Color.RED, 40.0 + it * 60) }), false, null), null
    ).also { it.resize(wide.toDouble(), tall.toDouble(), 1f) }
    private val films = SketchFilms(ApplicationProvider.getApplicationContext(), session)

    private val livePainter = SketchPainter(ApplicationProvider.getApplicationContext())

    @After
    fun stop() = scope.cancel()

    private fun settle(session: SketchSession = this.session, films: SketchFilms = this.films) {
        val end = System.nanoTime() + 60_000_000_000L
        while (films.shown.let { it?.items !== session.sketch.items || it.base.view != session.view || it.lifted != session.liftedIds }) {
            check(System.nanoTime() < end) { "The picture was never made." }
            Snapshot.sendApplyNotifications()
            clock.sendFrame(System.nanoTime())
            Thread.sleep(5)
        }
    }

    private fun picture(draw: (Canvas) -> Unit) = Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    private fun assertLikeThePainter() {
        val fast = picture {
            films.draw(it, films.shown!!, session.view!!, wide.toDouble(), tall.toDouble(), livePainter, Long.MAX_VALUE / 2)
        }
        val slow = picture {
            SketchPainter(ApplicationProvider.getApplicationContext()).draw(
                it,
                session.sketch.items,
                session.view!!,
                wide.toFloat(),
                tall.toFloat(),
                false
            )
        }
        var different = 0
        for (y in 0 until tall) for (x in 0 until wide) if (abs(Color.alpha(fast.getPixel(x, y)) - Color.alpha(slow.getPixel(x, y))) > 60) different++
        assertTrue("$different pixels differ", different < wide * tall / 200)
    }

    @Test
    fun thePictureIsWhatThePainterDrawsAndErasingNeverMakesItAgain() {
        scope.launch { films.run { false } }
        settle()
        assertLikeThePainter()
        val made = films.shown
        SketchTools.rubWay = RubWay.Part
        session.use(SketchTool.Rubber)
        val touch = SketchTouch.of(session, 1f, {}, {})
        touch.begin(60f, 100f, 0)
        for (i in 1..60) touch.move(60f + i * 3, 100f + i * 6, i * 8L)
        repeat(20) {
            Snapshot.sendApplyNotifications()
            clock.sendFrame(System.nanoTime())
            Thread.sleep(5)
        }
        assertSame("nothing is drawn again while the finger moves", made, films.shown)
        assertEquals(0, session.sketch.items.sumOf { it.rubs.size })
        touch.end(240f, 460f, 500)
        assertTrue(session.sketch.items.size > 8)
        settle()
        assertLikeThePainter()
        session.undo()
        settle()
        assertLikeThePainter()
    }

    @Test
    fun aStrokeErasedAwayInTheMiddleIsNoLongerPickedThere() {
        val line = Ink(1, Color.BLACK, 6.0, false, doubleArrayOf(0.0, 0.0, 200.0, 0.0))
        val rubbed = SketchEdits.rubbed(listOf(line), doubleArrayOf(100.0, -30.0, 100.0, 30.0), 20.0)
        assertEquals(null, SketchEdits.itemAt(rubbed, 100.0, 0.0, 5.0))
        assertEquals(1L, SketchEdits.itemAt(rubbed, 20.0, 0.0, 5.0)!!.id)
        assertTrue(SketchEdits.rubbed(listOf(line), doubleArrayOf(-30.0, 0.0, 230.0, 0.0), 20.0).isEmpty())
    }

    @Test
    fun aSmallThingOnABigOneIsPickedWhole() {
        val sand = Ink(1, Color.YELLOW, 80.0, false, doubleArrayOf(0.0, 0.0, 300.0, 0.0))
        val one = Ink(2, Color.WHITE, 4.0, false, doubleArrayOf(100.0, 0.0, 110.0, 8.0))
        val two = Ink(3, Color.WHITE, 4.0, false, doubleArrayOf(110.0, 8.0, 120.0, 0.0))
        val far = Ink(4, Color.WHITE, 4.0, false, doubleArrayOf(200.0, 0.0, 210.0, 0.0))
        val items = listOf(sand, one, two, far)
        val hit = SketchEdits.itemAt(items, 104.0, 7.0, 12.0)!!
        assertEquals(2L, hit.id)
        assertEquals(setOf(2L, 3L), SketchEdits.wholeThing(items, hit))
        assertEquals(1L, SketchEdits.itemAt(items, 20.0, 0.0, 12.0)!!.id)
    }

    @Test
    fun aVeryLongLineIsOneStepOfUndo() {
        session.use(SketchTool.Pen)
        val before = session.sketch.items
        val touch = SketchTouch.of(session, 1f, {}, {})
        assertTrue(touch.begin(0f, 0f, 0L))
        repeat(9_000) { n -> touch.move(if (n % 2 == 0) 40f else 0f, n / 100f, n * 8L + 8) }
        touch.end(0f, 90f, 80_000L)
        assertEquals("one line, however long", before.size + 1, session.sketch.items.size)
        assertTrue((session.sketch.items.last() as Ink).points.size > 16_000)
        session.undo()
        assertEquals(before, session.sketch.items)
    }

    private fun boardOf(items: List<xyz.liecosys.papertabs.data.sketch.SketchItem>, view: xyz.liecosys.papertabs.data.sketch.SketchView) =
        SketchSession(1, StoredSketch(Sketch(items), false, null), null).also {
            it.resize(wide.toDouble(), tall.toDouble(), 1f)
            it.view = view
        }

    @Test
    fun aVeryLongLineIsDroppedWhole() {
        session.commit(session.sketch.items.drop(1))
        session.undo()
        val before = session.sketch
        for (isUndone in listOf(false, true)) {
            val touch = SketchTouch.of(session, 1f, {}, {})
            touch.begin(0f, 0f, 0L)
            session.running = touch
            repeat(9_000) { n -> touch.move(if (n % 2 == 0) 40f else 0f, n / 100f, n * 8L + 8) }
            assertSame("nothing is stored before the finger lifts", before, session.sketch)
            if (isUndone) session.undo() else touch.cancel()
            session.running = null
            assertSame(before, session.sketch)
            assertEquals(null, session.live)
            assertTrue("what was undone can still be redone", session.canRedo && !session.canUndo)
        }
    }

    @Test
    fun aPhotoBehindInkStaysBehindItWhileItIsDragged() {
        val bytes = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.LTGRAY) }
            .let { made -> java.io.ByteArrayOutputStream().also { made.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() }
        val photo = Photo(2, 100.0, 200.0, 160.0, 160.0, SketchImage(bytes, 8, 8))
        val bed = Ink(1, Color.GREEN, 40.0, false, doubleArrayOf(20.0, 300.0, 340.0, 300.0))
        val ink = Ink(3, Color.BLACK, 12.0, false, doubleArrayOf(20.0, 280.0, 340.0, 280.0))
        val view = session.view!!
        val session = boardOf(listOf(bed, photo, ink), view)
        val films = SketchFilms(ApplicationProvider.getApplicationContext(), session)
        val job = scope.launch { films.run { false } }
        settle(session, films)
        val painter = SketchPainter(ApplicationProvider.getApplicationContext())
        fun frame() = picture {
            films.draw(it, films.shown!!, view, wide.toDouble(), tall.toDouble(), livePainter, Long.MAX_VALUE / 2)
            films.drawLayers(it, films.shown!!, view, wide.toFloat(), tall.toFloat(), false, painter)
        }
        fun at(frame: Bitmap, x: Double, y: Double) =
            frame.getPixel(view.screenX(x, wide.toDouble()).toInt(), view.screenY(y, tall.toDouble()).toInt())
        for (dy in listOf(0.0, 10.0, 60.0)) {
            session.carried = Carried(setOf(2L), xyz.liecosys.papertabs.data.sketch.Change.move(0.0, dy), emptyList())
            settle(session, films)
            val frame = frame()
            assertEquals("ink at $dy", Color.BLACK, at(frame, 180.0, 280.0))
            assertEquals("photo at $dy", Color.LTGRAY, at(frame, 180.0, 305.0))
            assertEquals("bed at $dy", Color.GREEN, at(frame, 60.0, 305.0))
        }
        job.cancel()
    }

    private fun ring(id: Long, r: Double) = Ink(
        id,
        Color.BLACK,
        10.0,
        false,
        DoubleArray(122) { i -> (i / 2 * 6 * Math.PI / 180).let { if (i % 2 == 0) 180 + r * kotlin.math.cos(it) else 350 + r * sin(it) } }
    )

    @Test
    fun aFillGrowsUnderItsOutlineFromTheFirstFrame() {
        val photo = android.graphics.Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.LTGRAY) }
            .let { made -> java.io.ByteArrayOutputStream().also { made.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() }
        val beds = mapOf(
            "empty" to emptyList(),
            "beside a fill" to listOf(Fill(20, Color.GREEN, listOf(doubleArrayOf(20.0, 340.0, 170.0, 340.0, 170.0, 360.0, 20.0, 360.0)))),
            "a photo" to listOf(Photo(21, 0.0, 100.0, 360.0, 500.0, SketchImage(photo, 8, 8))),
            "a thick line" to listOf(Ink(22, Color.YELLOW, 300.0, false, doubleArrayOf(0.0, 350.0, 360.0, 350.0)))
        )
        val painter = SketchPainter(ApplicationProvider.getApplicationContext())
        val view = session.view!!
        val px = view.screenX(180.0, wide.toDouble()).toInt()
        val py = view.screenY(350.0, tall.toDouble()).toInt()
        for ((name, bed) in beds) {
            val items = bed + listOf(ring(1, 100.0))
            val done = SketchBucket.pour(items, 180.0, 350.0, view.shown(wide.toDouble(), tall.toDouble()), 1.0, Color.RED, 99)!!
            val before = picture { painter.draw(it, items, view, wide.toFloat(), tall.toFloat(), false) }
            val after = picture { painter.draw(it, done.items, view, wide.toFloat(), tall.toFloat(), false) }
            val session = boardOf(items, view)
            val films = SketchFilms(ApplicationProvider.getApplicationContext(), session)
            val job = scope.launch { films.run { false } }
            settle(session, films)
            session.poured(done, 180.0, 350.0)
            val spreading = checkNotNull(session.spreading)
            settle(session, films)
            job.cancel()
            for (step in listOf(0f, 0.1f, 0.5f, 0.9f, 1f)) {
                kotlinx.coroutines.runBlocking { spreading.grown.snapTo(step) }
                val frame = picture { films.drawSpreading(it, spreading, view, wide.toDouble(), tall.toDouble()) }
                val circle = android.graphics.RectF().also {
                    circleOf(spreading, view, wide.toDouble(), tall.toDouble()).computeBounds(it, true)
                }
                var wrong = 0
                fun differs(a: Int, b: Int) =
                    abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) > 90
                for (y in 0 until tall) for (x in 0 until wide) {
                    if (abs(kotlin.math.hypot(x - circle.centerX(), y - circle.centerY()) - circle.width() / 2) < 2) continue
                    val now = frame.getPixel(x, y)
                    val isOutline = before.getPixel(x, y) == Color.BLACK && after.getPixel(x, y) == Color.BLACK
                    if (if (isOutline) now != Color.BLACK else differs(now, before.getPixel(x, y)) && differs(now, after.getPixel(x, y))) {
                        wrong++
                    }
                }
                assertTrue("$name at $step: $wrong", wrong < 40)
                if (step == 0f) assertEquals(name, before.getPixel(px, py), frame.getPixel(px, py))
                if (step == 1f) assertEquals(name, Color.RED, frame.getPixel(px, py))
            }
        }
    }

    private fun frame() {
        Snapshot.sendApplyNotifications()
        clock.sendFrame(System.nanoTime())
        Thread.sleep(15)
    }

    @Test
    fun aSwipeNeverRunsOutOfThePictureAndAPinchChangesItSoftly() {
        val running = scope.launch { films.run { false } }
        settle()
        session.isZooming = true
        repeat(40) {
            session.view = session.view!!.moved(if (it < 20) -wide * 0.025 else wide * 0.025, 0.0)
            val seen = inked(
                picture { canvas -> films.draw(canvas, films.shown!!, session.view!!, wide.toDouble(), tall.toDouble(), livePainter) }
            )
            val real = inked(
                picture { canvas -> livePainter.draw(canvas, session.sketch.items, session.view!!, wide.toFloat(), tall.toFloat(), false) }
            )
            assertTrue("step $it shows $seen of $real", seen >= real * 0.7)
            repeat(4) { frame() }
        }
        session.isZooming = false
        settle()
        assertEquals(session.view, films.shown!!.base.view)
        assertLikeThePainter()
        val before = films.shown
        fun ink() = picture {
            films.draw(it, films.shown!!, session.view!!, wide.toDouble(), tall.toDouble(), livePainter, Long.MAX_VALUE / 2)
        }.let { seen ->
            (0 until tall step 3).sumOf { y -> (0 until wide step 3).sumOf { x -> Color.alpha(seen.getPixel(x, y)) } }
        }
        session.view = session.view!!.let { SketchView(it.x, it.y, it.scale * 1.1) }
        val full = ink()
        var least = full
        repeat(30) {
            frame()
            least = minOf(least, ink())
        }
        assertTrue("a new picture came", films.shown !== before)
        assertTrue("it never gets paler, $least of $full", least > full * 0.9)
        settle()
        assertLikeThePainter()
        running.cancel()
    }

    private fun full(count: Int) = List(count) { n ->
        val r = java.util.Random(n.toLong())
        var x = r.nextDouble() * 1_500
        var y = r.nextDouble() * 1_500
        var turn = r.nextDouble() * 6
        Ink(n + 1L, if (n % 3 == 0) Color.RED else Color.BLUE, 5.0, false, DoubleArray(600) { i ->
            if (i % 2 == 0) {
                turn += r.nextGaussian() * 0.3
                x += kotlin.math.cos(turn) * 3
                x
            } else {
                y += sin(turn) * 3
                y
            }
        })
    }

    private fun inked(of: Bitmap) = (0 until tall step 4).sumOf { y ->
        (0 until wide step 4).count { x -> Color.alpha(of.getPixel(x, y)) > 60 }
    }

    private class Step(val at: Long, val view: SketchView)

    private fun trip(
        session: SketchSession,
        films: SketchFilms,
        to: SketchView,
        gap: (Int) -> Long = { 16 },
        check: (Int) -> Unit = {}
    ): List<Step> {
        val tour = session.view!!.tour(to, wide.toDouble(), tall.toDouble())
        val steps = java.util.Collections.synchronizedList(ArrayList<Step>())
        var now = 1_000_000_000L
        val job = scope.launch { films.travel(false, to, tour.lasts, true, tour::at) { session.view = it; steps += Step(now, it) } }
        val end = System.nanoTime() + 60_000_000_000L
        var n = 0
        while (!job.isCompleted) {
            check(System.nanoTime() < end) { "It never arrived." }
            Snapshot.sendApplyNotifications()
            now += gap(n++) * 1_000_000
            clock.sendFrame(now)
            Thread.sleep(6)
            if (films.isTravelling) check(n)
        }
        return steps
    }

    @Test
    fun aTripOnAFullBoardIsNeverEmptyAndArrivesOnlyWhenTheGoalIsReady() {
        val session = boardOf(full(500), SketchView(200.0, 200.0, 2.0))
        val films = SketchFilms(ApplicationProvider.getApplicationContext(), session)
        val running = scope.launch { films.run { false } }
        session.view = session.sketch.used!!.let { SketchView.fitting(it, wide.toDouble(), tall.toDouble(), 10.0) }
        settle(session, films)
        val painter = SketchPainter(ApplicationProvider.getApplicationContext())
        for (to in listOf(SketchView(1_300.0, 1_300.0, 3.0), SketchView(200.0, 1_300.0, 9.0), SketchView(1_100.0, 300.0, 5.0))) {
            var looks = 0
            val steps = trip(session, films, to) { n ->
                val view = session.view!!
                val isNear = view.scale > to.scale * 0.8 && kotlin.math.abs(view.x - to.x) * to.scale < 20 &&
                    kotlin.math.abs(view.y - to.y) * to.scale < 20
                if (n % 8 == 0 || (isNear && looks < 6)) {
                    val fast = picture { films.draw(it, films.shown!!, view, wide.toDouble(), tall.toDouble(), livePainter) }
                    val slow = picture { painter.draw(it, session.sketch.items, view, wide.toFloat(), tall.toFloat(), false) }
                    assertTrue("it shows ${inked(fast)} of ${inked(slow)}", inked(fast) >= inked(slow) * 0.6)
                    if (isNear) {
                        looks++
                        val off = (0 until tall step 3).sumOf { y ->
                            (0 until wide step 3).count { x ->
                                abs(Color.alpha(fast.getPixel(x, y)) - Color.alpha(slow.getPixel(x, y))) > 130
                            }
                        }
                        assertTrue("sharp before it arrives, $off off", off < wide * tall / 9 / 60)
                    }
                }
            }
            assertTrue(looks > 0)
            assertEquals(to, steps.last().view)
            assertEquals(to, films.shown!!.base.view)
            settle(session, films)
            assertEquals(to, films.shown!!.base.view)
        }
        running.cancel()
    }

    @Test
    fun aTripIsCalmAlsoWhenFramesComeLate() {
        val running = scope.launch { films.run { false } }
        settle()
        val from = session.view!!
        val to = SketchView(from.x + 900, from.y + 700, from.scale * 2)
        val steps = trip(session, films, to, gap = { if (it % 9 == 0) 180 else 16 })
        assertTrue("it takes ${steps.last().at - steps.first().at}", (steps.last().at - steps.first().at) / 1_000_000 > 1_500)
        steps.zipWithNext { a, b ->
            val moved = kotlin.math.hypot(b.view.x - a.view.x, b.view.y - a.view.y) * minOf(a.view.scale, b.view.scale)
            assertTrue("no jump: $moved, ${b.view.scale / a.view.scale}", moved < wide * 0.06 && b.view.scale / a.view.scale in 0.93..1.07)
        }
        running.cancel()
    }

    @Test
    fun aSpotOnTheOpenListIsReadyBeforeTheTrip() {
        val session = boardOf(full(300), SketchView(200.0, 200.0, 2.0))
        val films = SketchFilms(ApplicationProvider.getApplicationContext(), session)
        val running = scope.launch { films.run { false } }
        settle(session, films)
        val to = SketchView(1_300.0, 1_300.0, 3.0)
        session.lookedAt = listOf(to)
        val end = System.nanoTime() + 60_000_000_000L
        while (!films.kept.any { it.film.view == to } && System.nanoTime() < end) frame()
        assertTrue(films.kept.any { it.film.view == to })
        running.cancel()
    }

    @Test
    fun aStoppedTripLetsTheBoardGoOnAtOnce() {
        val session = boardOf(full(500), SketchView(200.0, 200.0, 2.0))
        val films = SketchFilms(ApplicationProvider.getApplicationContext(), session)
        val running = scope.launch { films.run { false } }
        settle(session, films)
        val to = SketchView(1_300.0, 1_300.0, 3.0)
        val tour = session.view!!.tour(to, wide.toDouble(), tall.toDouble())
        val waits = List(5) {
            val trip = scope.launch { films.travel(false, to, 60_000, true, tour::at) { session.view = it } }
            repeat(3) { frame() }
            assertTrue(films.isTravelling)
            trip.cancel()
            val asked = System.nanoTime()
            while (films.isTravelling && System.nanoTime() - asked < 20_000_000_000L) Thread.sleep(1)
            (System.nanoTime() - asked) / 1_000_000
        }
        assertTrue("it let go after $waits ms", waits.min() < 1_000 && waits.max() < 20_000)
        session.commit(session.sketch.items.drop(1))
        settle(session, films)
        assertEquals(session.sketch.items, films.shown!!.items)
        running.cancel()
    }

    @Test
    fun aSecondTripTakesOverFromTheFirst() {
        val running = scope.launch { films.run { false } }
        settle()
        val from = session.view!!
        val away = from.tour(SketchView(from.x - 900, from.y, from.scale), wide.toDouble(), tall.toDouble())
        val first = scope.launch { films.travel(false, away.at(1.0), 60_000, true, away::at) { session.view = it } }
        repeat(5) { frame() }
        first.cancel()
        val goal = SketchView(from.x + 100, from.y + 60, from.scale * 2)
        trip(session, films, goal)
        assertTrue(!films.isTravelling)
        assertEquals(goal, films.shown!!.base.view)
        settle()
        assertLikeThePainter()
        running.cancel()
    }
}
