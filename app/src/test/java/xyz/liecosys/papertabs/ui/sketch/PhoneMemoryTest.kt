// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.PhoneMemory
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.StoredSketch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneMemoryTest {
    private val store by lazy { PictureStore(ApplicationProvider.getApplicationContext()) }

    @After
    fun emptyTheCache() = PictureBitmaps.clear()

    @Test
    fun copiesOfANoteLoadTheirDrawingOnce() = runBlocking {
        val picture = store.add(DemoBoards.big())
        val shown = List(8) { async(Dispatchers.Default) { PictureBitmaps.loadInTurn(store, picture, 480, false).first } }.awaitAll()
        assertNotNull(shown.first())
        shown.forEach { assertSame("one picture for all copies", shown.first(), it) }
    }

    @Test
    fun aCardThatIsGoneNoLongerLoadsItsDrawing() = runBlocking {
        val first = store.add(DemoBoards.big())
        val second = store.add(DemoBoards.small())
        val running = launch(start = CoroutineStart.UNDISPATCHED) { PictureBitmaps.loadInTurn(store, first, 480, false) }
        val waiting = launch(start = CoroutineStart.UNDISPATCHED) { PictureBitmaps.loadInTurn(store, second, 480, false) }
        waiting.cancel()
        waiting.join()
        running.join()
        assertNotNull(PictureBitmaps.ready(first, 480))
        assertNull(PictureBitmaps.ready(second, 480))
    }

    @Test
    fun aPreviewKeepsNothingOfItsDrawing() {
        val sketch = DemoBoards.small()
        sketch.items.forEach { item: SketchItem ->
            val loose = item.loose()
            assertTrue(loose !== item)
            assertEquals(item.id, loose.id)
            assertEquals(item.pointCount, loose.pointCount)
            assertFalse("its outline is its own", loose.traces === item.traces)
        }
    }

    @Test
    fun whenMemoryIsTightEverythingKeptIsGivenBack() = runBlocking {
        val picture = store.add(DemoBoards.small())
        PictureBitmaps.loadInTurn(store, picture, 480, false)
        assertNotNull(PictureBitmaps.ready(picture, 480))
        val asked = AtomicInteger()
        val isOn = AtomicBoolean(true)
        PhoneMemory.whenTight { if (isOn.get()) asked.incrementAndGet() }.use {
            assertTrue("there is room", PhoneMemory.makeRoom())
            assertEquals("nothing is given back without need", 0, asked.get())
            assertFalse("more than the phone has", PhoneMemory.makeRoom(heap = Long.MAX_VALUE / 4))
            assertEquals(1, asked.get())
        }
        assertNull(PictureBitmaps.ready(picture, 480))
        PhoneMemory.giveBack()
        assertEquals("a closed board is no longer asked", 1, asked.get())
    }

    @Test
    fun turningEverythingAgainAndAgainNeverFillsTheMemory() {
        val session = SketchSession(1, StoredSketch(DemoBoards.big(), false, null), null)
        session.resize(720.0, 1_608.0, 1.7f)
        session.chooseAll()
        val first = session.sketch.items
        repeat(40) {
            session.turnChosen(PI / 20)
            session.sketch.items.forEach { it.traces }
        }
        (first.first() as Ink).points.zip((session.sketch.items.first() as Ink).points.toList()).forEach { (a, b) ->
            assertEquals("forty turns are one round", a, b, 0.01)
        }
        var steps = 0
        while (session.canUndo) {
            session.undo()
            steps++
        }
        assertTrue("$steps steps can be undone", steps in 3..39)
        repeat(steps) { session.redo() }
        assertEquals(first.size, session.sketch.items.size)
        assertFalse(session.canRedo)
    }

    @Test
    fun fiveCopiesOnTheBoardFitAndTooManyAreRefused() {
        val small = SketchSession(1, StoredSketch(DemoBoards.small(), false, null), null)
        small.resize(720.0, 1_608.0, 1.7f)
        small.chooseAll()
        val count = small.sketch.items.size
        repeat(5) { assertTrue(small.duplicateChosen()) }
        assertEquals(count * 6, small.sketch.items.size)
        assertEquals("only the last copy is picked", count, small.chosen.size)
        repeat(5) { small.undo() }
        assertEquals(count, small.sketch.items.size)
        val big = SketchSession(1, StoredSketch(DemoBoards.big(), false, null), null)
        big.resize(720.0, 1_608.0, 1.7f)
        big.chooseAll()
        repeat(5) { assertFalse("no room for a second one", big.duplicateChosen()) }
        assertEquals(DemoBoards.big().items.size, big.sketch.items.size)
    }
}
