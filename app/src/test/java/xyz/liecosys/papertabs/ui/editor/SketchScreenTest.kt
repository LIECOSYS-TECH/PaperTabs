package xyz.liecosys.papertabs.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.Change
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Form
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.Rub
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.SketchImage
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.data.sketch.Turn
import xyz.liecosys.papertabs.data.sketch.Words
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.SketchParts
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.sketch.BoardOption
import xyz.liecosys.papertabs.ui.sketch.Handle
import xyz.liecosys.papertabs.ui.sketch.SketchTools
import xyz.liecosys.papertabs.ui.sketch.addPhoto
import xyz.liecosys.papertabs.ui.sketch.chooseAll
import xyz.liecosys.papertabs.ui.sketch.finishTyping
import xyz.liecosys.papertabs.ui.sketch.fly
import xyz.liecosys.papertabs.ui.sketch.frameOf
import xyz.liecosys.papertabs.ui.sketch.keepSpot
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private lateinit var viewModel: NoteEditorViewModel
    private var isWide by mutableStateOf(false)

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun unlock() {
        waitForVault(app)
        AppLockSession.unlock()
        xyz.liecosys.papertabs.ui.components.leaveAppOnce.again()
        SketchTools.color = BLACK_INK
        SketchTools.pen = 3.5f
        SketchTools.rubber = 14f
        SketchTools.dash = Dash.Solid
        SketchTools.read(null)
        AppSettings.boardOptions.set(app, BoardOption.AtFirst)
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun open(vararg lines: NoteLineEntity, theme: ThemeMode = ThemeMode.LIGHT) {
        val id = offMain {
            app.repository.createNewNote().also { id ->
                app.repository.saveNote(
                    id, "Plan", "#CBE1F5",
                    (listOf(NoteLineEntity(noteId = id, text = "before", lineOrder = 0)) + lines).mapIndexed { index, line ->
                        line.copy(noteId = id, lineOrder = index)
                    }
                )
            }
        }
        viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("loaded") { viewModel.uiState.value.isLoaded }
        rule.setContent {
            PaperTabsTheme(themeMode = theme) {
                PaperSheetProvider {
                    Box(if (isWide) Modifier.requiredSize(390.dp, 360.dp) else Modifier) { NoteEditorScreen(viewModel, {}, {}, {}, {}) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shown(label: String) = waitUntil(label, timeoutMs = 30_000, runTimers = true) {
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
    }

    private fun press(label: String) {
        shown(label)
        rule.onNodeWithContentDescription(label).performClick()
        rule.waitForIdle()
    }

    private fun newBoard() {
        press("Add to note")
        rule.onNodeWithText("Drawing board").performClick()
        shown("Pen")
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
    }

    private fun draw(from: Offset, to: Offset) {
        rule.onRoot().performTouchInput {
            down(from)
            for (step in 1..12) moveTo(from + (to - from) * (step / 12f), 8)
            up()
        }
        rule.waitForIdle()
    }

    private fun hold(points: List<Offset>) {
        rule.onRoot().performTouchInput {
            down(points[0])
            points.drop(1).forEach { moveTo(it, 8) }
        }
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }

    private fun box(left: Float, top: Float, right: Float, bottom: Float): List<Offset> {
        val corners = listOf(
            Offset(left, top),
            Offset(right, top + 6),
            Offset(right - 5, bottom),
            Offset(left + 4, bottom - 6),
            Offset(left, top + 4)
        )
        return corners.zipWithNext { a, b -> (0 until 16).map { a + (b - a) * (it / 16f) } }.flatten() + corners.last()
    }

    private fun circle(x: Float, y: Float, r: Float) = (0..60).map {
        Offset(x + r * cos(it * 2 * PI / 60).toFloat(), y + r * 0.96f * sin(it * 2 * PI / 60).toFloat())
    }

    private val items get() = viewModel.sketching!!.sketch.items

    private fun stored(): Pair<Picture, StoredSketch>? = viewModel.uiState.value.lines.firstNotNullOfOrNull { line ->
        line.picture?.let(Picture::read)?.takeIf { it.isSketch }?.let { it to app.repository.pictures.sketch(it) }
    }

    private fun look(name: String) {
        val folder = System.getenv("LOOKS") ?: return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun shapesSnapArrowsStickAndEverythingIsKept() {
        open()
        press("Add to note")
        look("sketch-add")
        rule.onNodeWithText("Drawing board").performClick()
        shown("Pen")
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        hold(box(90f, 330f, 330f, 480f))
        assertEquals(1, items.size)
        val made = items.single() as Shape
        assertEquals(Form.Polygon, made.form)
        assertEquals(4, made.corners.size / 2)
        press("Undo")
        assertTrue("one undo gives the rough line back", items.single() is Ink)
        press("Redo")
        hold(circle(520f, 760f, 100f))
        assertEquals(Form.Oval, (items.last() as Shape).form)
        hold(
            listOf(Offset(300f, 460f), Offset(470f, 690f)).let { (a, b) -> (0..20).map { a + (b - a) * (it / 20f) } } +
                listOf(Offset(420f, 675f), Offset(470f, 690f), Offset(462f, 640f))
        )
        val arrow = items.last() as Arrow
        assertTrue(arrow.hasEnd && !arrow.hasStart)
        assertEquals(items[0].id, arrow.from)
        assertEquals(items[1].id, arrow.to)
        look("sketch-shapes")

        press("Select")
        rule.onRoot().performTouchInput { click(Offset(520f, 660f)) }
        rule.waitForIdle()
        draw(Offset(520f, 660f), Offset(420f, 960f))
        val moved = items.last() as Arrow
        assertTrue("the arrow follows its circle", moved.y2 > arrow.y2 + 50)
        assertEquals(1, viewModel.sketching!!.chosen.size)
        look("sketch-chosen")

        press("Text")
        rule.onRoot().performTouchInput { click(Offset(210f, 400f)) }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.isFocused()).performTextInput("Start here")
        rule.waitForIdle()
        look("sketch-typing")
        press("Done writing")
        assertEquals("Start here", (items[0] as Shape).label)

        press("Done")
        waitUntil("kept", runTimers = true) { rule.waitForIdle(); viewModel.sketching == null && stored() != null }
        val (_, kept) = stored()!!
        assertEquals(3, kept.sketch.items.size)
        assertTrue(!kept.isDraft)
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        shown("Drawing board")
        look("sketch-note")
    }

    @Test
    fun aDrawingWithUnknownPartsCanOnlyBeLookedAt() {
        val whole = Sketch(listOf(Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0))), board = 0xFFFBE9A0.toInt())
        val drafted = SketchFile.write(whole, isDraft = true, saved = Sketch(whole.items))
        val body = SketchParts.add(drafted, 40, canSkip = true, ByteArray(20) { 7 })
        val picture = app.repository.pictures.add(SketchFile.read(body)).write()
        open(NoteLineEntity(noteId = 0, text = "", lineOrder = 1, lineType = NoteLineEntity.TYPE_PICTURE, picture = picture))
        press("Drawing board")
        shown("Close")
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        rule.onNodeWithText(
            "This drawing has parts from a newer PaperTabs. You can look at it and share it, but not change it."
        ).assertExists()
        listOf("Pen", "Eraser", "Undo", "Done").forEach {
            assertTrue(it, rule.onAllNodesWithContentDescription(it).fetchSemanticsNodes().isEmpty())
        }
        val session = viewModel.sketching!!
        val view = session.view!!
        draw(Offset(200f, 500f), Offset(400f, 700f))
        assertTrue("one finger moves the board", session.view!!.x < view.x)
        session.useBoard(0)
        session.keepSpot()
        assertEquals(1, items.size)
        assertEquals(whole.board, session.sketch.board)
        look("sketch-newer")
        press("More options")
        look("sketch-newer-more")
        assertTrue(rule.onAllNodesWithText("Board color").fetchSemanticsNodes().isEmpty())
        rule.onRoot().performTouchInput { click(Offset(20f, 20f)) }
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        viewModel.draftSketch()
        press("Close")
        waitUntil("closed", runTimers = true) { rule.waitForIdle(); viewModel.sketching == null }
        assertEquals(picture, viewModel.uiState.value.lines.firstNotNullOf { it.picture })
        assertArrayEquals(body, app.repository.pictures.read(Picture.read(picture)!!))
    }

    @Test
    fun deepZoomKeepsWhatWasDrawnAndLeavingAsks() {
        open()
        newBoard()
        draw(Offset(200f, 500f), Offset(520f, 620f))
        val first = viewModel.sketching!!.view!!.scale
        repeat(9) {
            rule.onRoot().performTouchInput {
                pinch(Offset(330f, 560f), Offset(130f, 560f), Offset(390f, 560f), Offset(590f, 560f))
            }
            rule.waitForIdle()
        }
        val deep = viewModel.sketching!!.view!!.scale
        assertTrue("zoomed in ${deep / first}", deep / first > 30_000)
        look("sketch-deep")
        draw(Offset(150f, 420f), Offset(560f, 700f))
        val tiny = items.last() as Ink
        assertTrue("drawn ${tiny.bounds.width} wide", tiny.bounds.width < 0.02)
        press("Show everything")
        waitUntil("the whole board", runTimers = true) { rule.waitForIdle(); board.flight == null && board.view!!.scale < first * 3 }
        press("Cancel")
        look("sketch-asking")
        rule.onNodeWithText("Keep editing").performClick()
        rule.waitForIdle()
        press("Cancel")
        rule.onNodeWithText("Discard").performClick()
        waitUntil("gone", runTimers = true) { rule.waitForIdle(); viewModel.sketching == null }
        assertNull(stored())
    }

    @Test
    fun leavingTheAppKeepsADraftThatCanStillBeDiscarded() {
        val saved = Sketch(listOf(Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0))))
        open(NoteLineEntity(noteId = 0, lineType = NoteLineEntity.TYPE_PICTURE, picture = app.repository.pictures.add(saved).write()))
        press("Drawing board")
        shown("Pen")
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        draw(Offset(200f, 500f), Offset(520f, 620f))
        rule.runOnIdle { viewModel.draftSketch() }
        val (_, draft) = stored()!!
        assertTrue(draft.isDraft)
        assertEquals(2, draft.sketch.items.size)
        assertEquals(1, draft.saved!!.items.size)
        press("Cancel")
        rule.onNodeWithText("Discard").performClick()
        waitUntil("back", runTimers = true) { rule.waitForIdle(); viewModel.sketching == null }
        assertEquals(1, stored()!!.second.sketch.items.size)
        assertTrue(!stored()!!.second.isDraft)
    }

    @Test
    @Config(qualifiers = "w424dp-h900dp-xhdpi")
    fun aRubberAndTheOtherToolsWorkByTouch() {
        open()
        newBoard()
        draw(Offset(150f, 500f), Offset(570f, 500f))
        press("Highlighter")
        draw(Offset(150f, 620f), Offset(570f, 620f))
        assertTrue("it goes behind", (items.first() as Ink).isMarker)
        press("Eraser")
        draw(Offset(360f, 420f), Offset(360f, 560f))
        assertEquals("the pen line is two lines now", 2, items.count { !(it as Ink).isMarker })
        assertEquals("the highlighter wasn't touched", 1, items.count { (it as Ink).isMarker })
        look("sketch-rubbed")
        press("Text")
        rule.onRoot().performTouchInput { click(Offset(200f, 800f)) }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.isFocused()).performTextInput("LIECOSYS plan")
        rule.waitForIdle()
        press("Done writing")
        press("Select")
        assertEquals("LIECOSYS plan", (items.last() as Words).text)
        look("sketch-tools")
    }

    @Test
    fun theSheetsAndPickToolsWork() {
        open(theme = ThemeMode.DARK)
        newBoard()
        hold(box(150f, 330f, 520f, 560f))
        press("Select")
        rule.onRoot().performTouchInput { click(Offset(150f, 420f)) }
        rule.waitForIdle()
        waitUntil("picked", runTimers = true) { rule.waitForIdle(); viewModel.sketching!!.chosen.size == 1 }
        rule.waitForIdle()
        press("Fill")
        look("sketch-fill")
        rule.onNodeWithContentDescription("Blue").performClick()
        rule.waitForIdle()
        assertTrue((items.single() as Shape).fill != 0)
        press("More for this")
        rule.onNodeWithText("Duplicate").performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(2, items.size)
        press("Delete")
        assertEquals(1, items.size)
        look("sketch-dark")
        press("Saved spots")
        look("sketch-spots")
        rule.onNodeWithText("Save this spot").performClick()
        rule.waitForIdle()
        assertEquals(1, viewModel.sketching!!.sketch.spots.count { !it.isLast })
        Thread.sleep(400)
        rule.waitForIdle()
        look("sketch-spots-one")
        rule.onNodeWithText("Spot 1").performClick()
        rule.waitForIdle()
        press("More options")
        rule.onNodeWithText("Squares").performClick()
        rule.waitForIdle()
        assertEquals(xyz.liecosys.papertabs.data.sketch.Paper.Squares, viewModel.sketching!!.sketch.paper)
        look("sketch-more")
        rule.onNodeWithText("Share drawing").performClick()
        rule.waitForIdle()
        look("sketch-share")
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        press("More options")
        rule.onNodeWithText("Delete drawing").performClick()
        waitUntil("gone", runTimers = true) { rule.waitForIdle(); viewModel.sketching == null }
        assertNull(stored())
    }

    @Test
    fun whatIsSeenWhileErasingIsWhatIsLeft() {
        open()
        newBoard()
        press("More options")
        rule.onNodeWithText("Plain").performClick()
        rule.waitForIdle()
        rule.onAllNodes(androidx.compose.ui.test.isRoot()).onLast().performTouchInput { click(Offset(360f, 90f)) }
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        draw(Offset(150f, 500f), Offset(570f, 500f))
        press("Eraser")
        fun inkAt(x: Int) = rule.onRoot().captureToImage().asAndroidBitmap().getPixel(x, 500).let { android.graphics.Color.red(it) < 90 }
        assertTrue(inkAt(300) && inkAt(200))
        rule.onRoot().performTouchInput {
            down(Offset(300f, 420f))
            for (step in 1..12) moveTo(Offset(300f, 420f + step * 12f), 8)
        }
        rule.waitForIdle()
        look("sketch-erasing")
        assertTrue("open under the finger", !inkAt(300) && inkAt(200))
        assertTrue(items.single().rubs.isEmpty())
        rule.onRoot().performTouchInput { up() }
        repeat(5) {
            assertTrue("and stays open", !inkAt(300) && inkAt(200))
            Thread.sleep(40)
            rule.mainClock.advanceTimeBy(50)
            rule.waitForIdle()
        }
        assertEquals("two lines now", 2, items.size)
    }

    private fun fingers(count: Int) {
        rule.onRoot().performTouchInput {
            repeat(count) { down(it, Offset(200f + it * 120f, 900f)) }
            advanceEventTime(60)
            repeat(count) { up(it) }
        }
        rule.waitForIdle()
    }

    private fun pickWith(name: String, isOn: Boolean) = rule.runOnIdle {
        val now = AppSettings.boardOptions.value
        AppSettings.boardOptions.set(app, if (isOn) now + name else now - name)
    }

    @Test
    fun aTapPicksTheWholeDrawingAndALoopCanStartOnInk() {
        open()
        newBoard()
        draw(Offset(150f, 400f), Offset(400f, 400f))
        draw(Offset(275f, 350f), Offset(275f, 500f))
        draw(Offset(150f, 800f), Offset(400f, 800f))
        press("Select")
        rule.onRoot().performTouchInput { click(Offset(200f, 400f)) }
        rule.waitForIdle()
        assertEquals("both strokes of the cross", items.take(2).map { it.id }.toSet(), viewModel.sketching!!.chosen)
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().performTouchInput { click(Offset(200f, 400f)) }
        rule.waitForIdle()
        assertEquals("then only the one", setOf(items[0].id), viewModel.sketching!!.chosen)
        rule.onRoot().performTouchInput { click(Offset(600f, 1000f)) }
        rule.waitForIdle()
        assertTrue(viewModel.sketching!!.chosen.isEmpty())
        val before = items
        rule.onRoot().performTouchInput {
            down(Offset(275f, 480f))
            listOf(
                Offset(100f, 520f),
                Offset(100f, 320f),
                Offset(460f, 320f),
                Offset(460f, 520f),
                Offset(290f, 530f)
            ).forEach { moveTo(it, 16) }
            up()
        }
        rule.waitForIdle()
        assertTrue("nothing moved", items === before)
        assertEquals(items.take(2).map { it.id }.toSet(), viewModel.sketching!!.chosen)
    }

    @Test
    fun theOptionsChangeHowTheBoardDraws() {
        AppSettings.boardOptions.set(app, BoardOption.AtFirst)
        open()
        newBoard()
        draw(Offset(150f, 400f), Offset(560f, 400f))
        assertNull("one thickness by default", (items.last() as Ink).weights)
        press("More options")
        look("sketch-options")
        rule.onNodeWithText("Speed changes thickness").performClick()
        rule.waitForIdle()
        assertTrue(BoardOption.Speed.isOn)
        rule.onAllNodes(androidx.compose.ui.test.isRoot()).onLast().performTouchInput { click(Offset(360f, 90f)) }
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        draw(Offset(150f, 500f), Offset(560f, 500f))
        assertNotNull((items.last() as Ink).weights)
        fingers(2)
        assertEquals("on at first", 1, items.size)
        fingers(3)
        assertEquals(2, items.size)
        pickWith("tap_undo", false)
        fingers(2)
        assertEquals("off, so nothing is undone", 2, items.size)
        press("Eraser")
        rule.onNodeWithText("Whole line").performClick()
        rule.waitForIdle()
        draw(Offset(360f, 450f), Offset(360f, 560f))
        assertEquals("the touched line is gone", 1, items.size)
        assertTrue(items.single().rubs.isEmpty())
        AppSettings.boardOptions.set(app, BoardOption.AtFirst)
    }

    @Test
    fun theBucketFillsAndTheWheelAndTheZoomWork() {
        open()
        newBoard()
        fun loop(x: Float, y: Float, r: Float) = rule.onRoot().performTouchInput {
            val points = circle(x, y, r)
            down(points[0])
            points.drop(1).forEach { moveTo(it, 8) }
            up()
        }
        loop(360f, 460f, 150f)
        rule.waitForIdle()
        press("Fill bucket")
        rule.onRoot().performTouchInput { click(Offset(360f, 460f)) }
        waitUntil("filled", runTimers = true) { rule.waitForIdle(); items.size == 2 }
        assertTrue(items[0] is Fill && items[1] is Ink)
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        fun pixel(x: Int, y: Int) = rule.onRoot().captureToImage().asAndroidBitmap().getPixel(x, y)
        waitUntil("shown", runTimers = true) { rule.waitForIdle(); pixel(360, 460) == 0xFFD93025.toInt() }
        assertTrue("the outline stays on top", android.graphics.Color.red(pixel(510, 460)) < 90)
        rule.onRoot().performTouchInput { click(Offset(360f, 900f)) }
        waitUntil("nothing there", runTimers = true) { rule.waitForIdle(); viewModel.sketching!!.pours.isEmpty() }
        assertEquals(2, items.size)
        look("sketch-bucket")

        press("More colors")
        rule.mainClock.advanceTimeBy(1_500)
        shown("Color wheel")
        rule.onNodeWithContentDescription("Color wheel").performTouchInput { click(Offset(width * 0.5f, height * 0.9f)) }
        rule.waitForIdle()
        look("sketch-wheel")
        rule.onNodeWithText("Use color").performClick()
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        val own = SketchTools.bucket
        assertTrue("a green: ${Integer.toHexString(own)}", android.graphics.Color.green(own) > 200 && android.graphics.Color.red(own) < 180)
        assertEquals(own, AppSettings.ownColors.value.first())
        rule.onRoot().performTouchInput { click(Offset(360f, 460f)) }
        waitUntil("recolored", runTimers = true) { rule.waitForIdle(); (items[0] as Fill).color == own }
        assertEquals(2, items.size)
        look("sketch-recolored")

        shown("Zoom 100%")
        rule.onRoot().performTouchInput { pinch(Offset(330f, 560f), Offset(130f, 560f), Offset(390f, 560f), Offset(590f, 560f)) }
        rule.waitForIdle()
        assertTrue(viewModel.sketching!!.view!!.scale > 5)
        look("sketch-zoomed")
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Zoom", substring = true)).performClick()
        rule.mainClock.advanceTimeBy(2_000)
        shown("Zoom 100%")

        press("More options")
        rule.onNodeWithText("Board color").assertExists()
        look("sketch-board-color")
        rule.onNodeWithContentDescription("Yellow").performClick()
        rule.waitForIdle()
        assertEquals(0xFFFBBC04.toInt(), viewModel.sketching!!.sketch.board)
        rule.onNodeWithText("Share drawing").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("PaperTabs").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("With a passphrase").performClick()
        rule.waitForIdle()
        look("sketch-share-file")
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        press("Undo")
        assertEquals(0, viewModel.sketching!!.sketch.board)
    }

    private val board get() = viewModel.sketching!!

    @Test
    fun aSecondFingerOnlyStopsALineThatHasJustBegun() {
        open()
        newBoard()
        rule.onRoot().performTouchInput {
            down(0, Offset(150f, 400f))
            for (i in 1..20) moveTo(0, Offset(150f + i * 6, 400f), 10)
            down(1, Offset(600f, 900f))
            for (i in 1..10) {
                updatePointerTo(1, Offset(600f, 900f - i * 10))
                moveTo(0, Offset(270f + i * 10, 400f), 10)
            }
            up(0)
            moveTo(1, Offset(500f, 700f), 10)
            up(1)
        }
        rule.waitForIdle()
        val ink = items.single() as Ink
        assertTrue("the line went on to its end", ink.bounds.width * board.view!!.scale > 210)
        val before = board.sketch
        val view = board.view!!
        rule.onRoot().performTouchInput {
            down(0, Offset(200f, 600f))
            moveTo(0, Offset(210f, 600f), 200)
            down(1, Offset(500f, 600f))
            for (i in 1..10) {
                updatePointerTo(0, Offset(210f - i * 5, 600f))
                moveTo(1, Offset(500f + i * 10, 600f), 10)
            }
            up(1)
            moveTo(0, Offset(400f, 900f), 100)
            up(0)
        }
        rule.waitForIdle()
        assertTrue("no dot and no step", board.sketch === before)
        assertTrue("it zoomed", board.view!!.scale > view.scale * 1.2)
    }

    @Test
    fun aTouchTakenAwayByThePhoneLeavesNoMark() {
        open()
        newBoard()
        draw(Offset(150f, 500f), Offset(560f, 500f))
        fun taken(from: Offset, to: Offset) {
            rule.onRoot().performTouchInput {
                down(from)
                for (step in 1..20) moveTo(from + (to - from) * (step / 20f), 16)
                cancel()
            }
            rule.waitForIdle()
        }
        val before = board.sketch
        for (tool in listOf("Pen", "Highlighter", "Eraser", "Select")) {
            press(tool)
            if (tool == "Select") {
                rule.onRoot().performTouchInput { click(Offset(300f, 500f)) }
                rule.waitForIdle()
                assertEquals(1, board.chosen.size)
            }
            taken(Offset(300f, 500f), Offset(340f, 760f))
            assertTrue(tool, board.sketch === before)
            assertNull(tool, board.live)
            assertNull(tool, board.trail)
            assertNull(tool, board.carried)
        }
    }

    @Test
    fun undoDuringALineDropsOnlyThatLine() {
        open()
        newBoard()
        draw(Offset(150f, 500f), Offset(560f, 500f))
        val before = board.sketch
        rule.onRoot().performTouchInput {
            down(Offset(150f, 700f))
            for (i in 1..10) moveTo(Offset(150f + i * 20, 700f), 16)
        }
        rule.runOnIdle { board.undo() }
        assertTrue(board.sketch === before)
        rule.onRoot().performTouchInput {
            for (i in 1..10) moveTo(Offset(350f + i * 10, 700f), 16)
            up()
        }
        rule.waitForIdle()
        assertTrue("it stays gone", board.sketch === before && board.live == null)
        rule.runOnIdle { board.undo() }
        assertTrue(items.isEmpty())
    }

    @Test
    fun aTapBesideTheTextOnlyEndsTyping() {
        open()
        newBoard()
        rule.runOnIdle {
            board.typing = xyz.liecosys.papertabs.ui.sketch.Typing(null, false, 0.0, 0.0, 20.0, BLACK_INK, "").also { it.text = "hello" }
        }
        rule.onRoot().performTouchInput { click(Offset(300f, 800f)) }
        rule.waitForIdle()
        assertNull(board.typing)
        assertEquals("the text and no dot", "hello", (items.single() as xyz.liecosys.papertabs.data.sketch.Words).text)
        rule.runOnIdle {
            board.typing = xyz.liecosys.papertabs.ui.sketch.Typing(null, false, 0.0, 60.0, 20.0, BLACK_INK, "").also { it.text = "again" }
        }
        draw(Offset(150f, 800f), Offset(400f, 800f))
        assertEquals("a drag draws as well", 3, items.size)
        assertTrue(items.last() is Ink)
    }

    @Test
    fun quickTapsWithTheBucketAreAllDoneAndUndoStopsThem() {
        open()
        newBoard()
        fun loop(x: Float, y: Float) = rule.onRoot().performTouchInput {
            val points = circle(x, y, 90f)
            down(points[0])
            points.drop(1).forEach { moveTo(it, 8) }
            up()
        }
        loop(200f, 400f)
        loop(500f, 400f)
        rule.waitForIdle()
        press("Fill bucket")
        val before = board.sketch
        rule.onRoot().performTouchInput {
            click(Offset(200f, 400f))
            advanceEventTime(20)
            click(Offset(500f, 400f))
        }
        waitUntil("both", runTimers = true) { rule.waitForIdle(); items.size == 4 && board.pours.isEmpty() }
        assertEquals(2, items.count { it is Fill })
        rule.runOnIdle { board.undo() }
        assertEquals(3, items.size)
        rule.runOnIdle { board.undo() }
        assertTrue("each is its own step", board.sketch === before)
        rule.runOnUiThread {
            board.pours = listOf(xyz.liecosys.papertabs.ui.sketch.Pour(board.view!!.x, board.view!!.y, board.view!!, BLACK_INK))
            board.undo()
        }
        rule.waitForIdle()
        assertTrue("only the fill stopped", board.sketch === before && board.pours.isEmpty())
    }

    @Test
    fun theBucketShowsWhereALineIsOpen() {
        open()
        newBoard()
        rule.onRoot().performTouchInput {
            val points = circle(360f, 460f, 150f).drop(2).dropLast(2)
            down(points[0])
            points.drop(1).forEach { moveTo(it, 8) }
            up()
        }
        rule.waitForIdle()
        press("Fill bucket")
        rule.onRoot().performTouchInput { click(Offset(360f, 460f)) }
        waitUntil("the opening", runTimers = true) { rule.waitForIdle(); board.opening != null }
        val at = board.opening!!
        val view = board.view!!
        assertEquals(510.0, view.screenX(at.x, board.width), 24.0)
        assertEquals(460.0, view.screenY(at.y, board.height), 24.0)
        assertEquals(1, items.size)
        look("sketch-open-line")
    }

    @Test
    fun backLetsGoOfWhatIsPickedBeforeItLeaves() {
        open()
        newBoard()
        draw(Offset(150f, 500f), Offset(560f, 500f))
        press("Select")
        rule.onRoot().performTouchInput { click(Offset(300f, 500f)) }
        rule.waitForIdle()
        assertEquals(1, board.chosen.size)
        press("Cancel")
        assertTrue(board.chosen.isEmpty())
        assertTrue(rule.onAllNodesWithText("Discard", substring = true).fetchSemanticsNodes().isEmpty())
    }

    private fun rest(at: Offset, ms: Long = 500) {
        rule.onRoot().performTouchInput { down(at) }
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    private fun lift() {
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
    }

    @Test
    fun holdingStillPicksAThingUpAndLettingGoBringsThePenBack() {
        open()
        newBoard()
        draw(Offset(150f, 500f), Offset(560f, 500f))
        val before = board.sketch
        rest(Offset(300f, 500f))
        assertEquals(setOf(items.single().id), board.chosen)
        assertEquals(xyz.liecosys.papertabs.ui.sketch.SketchTool.Pick, board.tool)
        assertNull("no dot", board.live)
        rule.onRoot().performTouchInput {
            for (i in 1..10) moveTo(Offset(300f, 500f + i * 10), 16)
            up()
        }
        rule.waitForIdle()
        assertEquals("it moved with the finger", 1, items.size)
        assertEquals(
            before.items.single().bounds.centerY * board.view!!.scale + 100,
            items.single().bounds.centerY * board.view!!.scale,
            14.0
        )
        rule.runOnIdle { board.undo() }
        assertTrue("one step", board.sketch === before)
        rule.onRoot().performTouchInput { click(Offset(600f, 1_000f)) }
        rule.waitForIdle()
        assertTrue(board.chosen.isEmpty())
        assertEquals(xyz.liecosys.papertabs.ui.sketch.SketchTool.Pen, board.tool)
        assertTrue(board.sketch === before)
    }

    @Test
    fun holdingAnEmptySpotMovesTheBoardOrLeavesADot() {
        open()
        newBoard()
        val view = board.view!!
        rest(Offset(300f, 700f))
        rule.onRoot().performTouchInput {
            for (i in 1..10) moveTo(Offset(300f + i * 10, 700f), 16)
            advanceEventTime(400)
            up()
        }
        rule.waitForIdle()
        assertTrue(items.isEmpty() && !board.canUndo)
        assertEquals(view.x - 100 / view.scale, board.view!!.x, 1.0)
        val moved = board.view!!
        rest(Offset(300f, 700f))
        lift()
        assertEquals("a dot, like a tap", 1, items.size)
        assertEquals(moved.x, board.view!!.x, 1e-9)
        rule.onRoot().performTouchInput {
            down(Offset(300f, 900f))
            for (i in 1..4) moveTo(Offset(300f + i * 5, 900f), 16)
        }
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().performTouchInput {
            for (i in 1..10) moveTo(Offset(320f + i * 10, 900f), 16)
            up()
        }
        rule.waitForIdle()
        assertEquals("it had moved, so it is a line", 2, items.size)
        assertEquals(moved.x, board.view!!.x, 1e-9)
    }

    @Test
    fun aLockedThingCountsAsAnEmptySpotAndSelectUnlocksIt() {
        open()
        newBoard()
        draw(Offset(150f, 500f), Offset(560f, 500f))
        rule.runOnIdle { board.commit(items.map { it.with(xyz.liecosys.papertabs.data.sketch.Extra(isLocked = true)) }) }
        rest(Offset(300f, 500f))
        lift()
        assertEquals("a dot on it", 2, items.size)
        rule.runOnIdle { board.undo() }
        press("Select")
        rule.onRoot().performTouchInput { click(Offset(300f, 500f)) }
        rule.waitForIdle()
        assertTrue(board.chosen.isEmpty())
        rest(Offset(300f, 500f))
        lift()
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithText("Unlock").performClick()
        rule.waitForIdle()
        assertFalse(items.single().isLocked)
    }

    @Test
    fun aHeldHighlighterBecomesStraightAndASnappedShapeFollowsTheFinger() {
        open()
        newBoard()
        press("Highlighter")
        rule.onRoot().performTouchInput {
            down(Offset(150f, 500f))
            for (i in 1..20) moveTo(Offset(150f + i * 18, 500f + (i % 3) * 5), 8)
        }
        rule.mainClock.advanceTimeBy(600)
        lift()
        val straight = items.single() as Ink
        assertEquals(4, straight.points.size)
        assertEquals("level", straight.points[1], straight.points[3], 1e-9)
        press("Pen")
        val points = circle(360f, 780f, 90f)
        rule.onRoot().performTouchInput {
            down(points[0])
            points.drop(1).forEach { moveTo(it, 8) }
        }
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        val snapped = items.last() as Shape
        rule.onRoot().performTouchInput {
            for (i in 1..10) moveTo(Offset(450f + i * 9, 780f), 16)
            up()
        }
        rule.waitForIdle()
        assertTrue("it grew", items.last().bounds.width > snapped.bounds.width * 1.5)
        rule.runOnIdle { board.undo() }
        assertTrue("your own line", items.last() is Ink)
        rule.runOnIdle { board.undo() }
        assertEquals(1, items.size)
    }

    @Test
    fun theBucketFillsEveryAreaItIsDraggedAcross() {
        open()
        newBoard()
        for (x in listOf(180f, 400f)) rule.onRoot().performTouchInput {
            val points = circle(x, 500f, 90f)
            down(points[0])
            points.drop(1).forEach { moveTo(it, 8) }
            up()
        }
        rule.waitForIdle()
        press("Fill bucket")
        val before = board.sketch
        val view = board.view!!
        draw(Offset(180f, 500f), Offset(400f, 500f))
        waitUntil("both", runTimers = true) { rule.waitForIdle(); board.pours.isEmpty() && items.count { it is Fill } == 2 }
        assertEquals("the lines stay as they are", listOf(BLACK_INK, BLACK_INK), items.filterIsInstance<Ink>().map { it.color })
        assertTrue(board.view === view || board.view!!.x == view.x)
        rule.runOnIdle { board.undo() }
        assertTrue("one step", board.sketch === before)
    }

    @Test
    fun thingsCanBeAddedTurnedGroupedClearedAndUndoSaysWhat() {
        open()
        newBoard()
        draw(Offset(150f, 420f), Offset(400f, 420f))
        draw(Offset(150f, 620f), Offset(400f, 620f))
        press("Select")
        rule.onNodeWithText("Everything").performClick()
        rule.waitForIdle()
        assertEquals(2, board.chosen.size)
        rule.onNodeWithText("Add").performClick()
        rule.waitForIdle()
        rule.onRoot().performTouchInput { click(Offset(300f, 620f)) }
        rule.waitForIdle()
        waitUntil("one left", runTimers = true) { rule.waitForIdle(); board.chosen == setOf(items[0].id) }
        rule.waitForIdle()
        press("Turn 90°")
        assertTrue(items[0].bounds.height > items[0].bounds.width)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Undo").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertTrue(items[0].bounds.height < items[0].bounds.width)
        assertTrue(rule.onAllNodesWithText("Move undone").fetchSemanticsNodes().isNotEmpty())
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        press("Eraser")
        rule.onNodeWithText("Clear").performClick()
        rule.waitForIdle()
        assertTrue(items.isEmpty())
        rule.runOnIdle { board.undo() }
        assertEquals(2, items.size)
        press("Eraser")
        assertEquals("a second tap goes back", xyz.liecosys.papertabs.ui.sketch.SketchTool.Pick, board.tool)
    }

    @Test
    fun theToolsAreKept() {
        SketchTools.pens = listOf(1f, 5f, 9f, 20f)
        SketchTools.penAt = 2
        SketchTools.color = 0xFF188038.toInt()
        SketchTools.rubWay = xyz.liecosys.papertabs.ui.sketch.RubWay.Whole
        SketchTools.last = xyz.liecosys.papertabs.ui.sketch.SketchTool.Highlighter
        SketchTools.keep(app)
        SketchTools.read(null)
        assertEquals(3.5f, SketchTools.pen)
        SketchTools.restore(app)
        assertEquals(9f, SketchTools.pen)
        assertEquals(0xFF188038.toInt(), SketchTools.color)
        assertEquals(xyz.liecosys.papertabs.ui.sketch.RubWay.Whole, SketchTools.rubWay)
        assertEquals(xyz.liecosys.papertabs.ui.sketch.SketchTool.Highlighter, SketchTools.last)
        SketchTools.read("{broken")
        assertEquals(3.5f, SketchTools.pen)
    }

    private fun wildHands(seed: Int, theme: ThemeMode, turns: Int = 60) {
        open(theme = theme)
        newBoard()
        val random = kotlin.random.Random(seed)
        val session = viewModel.sketching!!
        val start = session.sketch
        val offLimits = listOf("Delete drawing", "Share drawing", "Done", "Close", "Picture", "Take a photo", "Save", "Discard", "Leave")
        fun root() = rule.onAllNodes(androidx.compose.ui.test.isRoot()).onLast()
        fun spot() = Offset(random.nextInt(20, 700).toFloat(), random.nextInt(140, 1_150).toFloat())
        val log = ArrayDeque<String>()
        fun act() {
            val from = spot()
            when (val kind = random.nextInt(12)) {
                0, 1, 2, 3 -> {
                    log += "stroke from $from"
                    val points = if (kind == 0) circle(
                        from.x,
                        from.y,
                        random.nextInt(20, 260).toFloat()
                    ) else List(random.nextInt(2, 20)) { spot() }
                    root().performTouchInput {
                        down(points[0])
                        points.drop(1).forEach { moveTo(it, 8) }
                    }
                    if (random.nextInt(4) == 0) rule.mainClock.advanceTimeBy(700)
                    if (random.nextInt(5) == 0) {
                        root().performTouchInput {
                            down(1, spot())
                            moveTo(1, spot(), 16)
                            up(1)
                        }
                    }
                    root().performTouchInput { up() }
                }
                4 -> {
                    log += "tap $from"
                    root().performTouchInput { click(from) }
                }
                5 -> {
                    log += "pinch at $from"
                    val far = random.nextInt(20, 300).toFloat()
                    val to = random.nextInt(20, 300).toFloat()
                    root().performTouchInput {
                        pinch(from - Offset(far, 0f), from - Offset(to, 30f), from + Offset(far, 0f), from + Offset(to, 30f), 120)
                    }
                }
                6 -> {
                    log += "two finger tap"
                    root().performTouchInput {
                        down(0, from)
                        down(1, from + Offset(90f, 0f))
                        up(0)
                        up(1)
                    }
                }
                else -> {
                    val nodes = rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
                        .filter { it.boundsInRoot.width > 0 }
                    val node = nodes.randomOrNull(random) ?: return
                    fun wordsOf(it: androidx.compose.ui.semantics.SemanticsNode): List<String> =
                        it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { emptyList() } +
                        it.config.getOrElse(
                            androidx.compose.ui.semantics.SemanticsProperties.Text
                        ) { emptyList() }.map { text -> text.text } + it.children.flatMap(::wordsOf)
                    val name = wordsOf(node).joinToString()
                    if (offLimits.any { name.contains(it, ignoreCase = true) } || (name == "Cancel" && session.dropper == null)) return
                    log += "press $name"
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.action?.let { press ->
                        rule.runOnUiThread { press() }
                    }
                }
            }
            if (random.nextInt(3) > 0) rule.mainClock.advanceTimeBy(random.nextInt(0, 900).toLong())
            if (random.nextInt(4) == 0) org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        try {
            repeat(turns) {
                act()
                while (log.size > 12) log.removeFirst()
                if (viewModel.sketching !== session) throw AssertionError("the board closed")
            }
            rule.runOnUiThread {
                session.finishTyping()
                session.dropper = null
            }
            waitUntil("calm", runTimers = true) {
                rule.waitForIdle()
                session.pours.isEmpty() && session.spreading == null && session.flight == null && session.morphing == null
            }
            assertNull(session.trail)
            assertNull(session.live)
            assertNull(session.carried)
            assertNull(session.draft)
            assertEquals(emptySet<Long>(), session.wiped)
            assertEquals(session.items.size, session.items.distinctBy { it.id }.size)
            val view = session.view!!
            val paper = xyz.liecosys.papertabs.data.sketch.SketchPicture
            var worst = ""
            waitUntil("the board shows what is there: $worst", runTimers = true) {
                rule.waitForIdle()
                val truth = paper.drawn(
                    app,
                    session.sketch.with(paper = xyz.liecosys.papertabs.data.sketch.Paper.Plain),
                    view,
                    session.width.toInt(),
                    session.height.toInt(),
                    theme == ThemeMode.DARK
                )
                val seen = kotlin.random.Random(5)
                val off = (0 until 1_500).count {
                    val x = seen.nextInt(truth.width)
                    val y = seen.nextInt(truth.height)
                    val a = truth.getPixel(x, y)
                    val b = session.colorAt(x.toFloat(), y.toFloat())
                    listOf(0, 8, 16).any { shift -> kotlin.math.abs((a shr shift and 255) - (b shr shift and 255)) > 40 }
                }
                worst = "$off spots differ"
                off < 30
            }
            val end = session.sketch
            var steps = 0
            rule.runOnUiThread { while (session.canUndo) { session.undo(); steps++ } }
            if (steps < xyz.liecosys.papertabs.ui.sketch.SketchSession.MOST_STEPS) assertTrue("undo leads back", session.sketch === start)
            rule.runOnUiThread { repeat(steps) { session.redo() } }
            assertTrue("redo leads on", session.sketch === end)
            rule.runOnUiThread { session.chosen = emptySet() }
            var ink = 0
            val isCovered = listOf("Background", "More colors").any { rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
            if (!isCovered) waitUntil("the screen shows it", runTimers = true) {
                rule.waitForIdle()
                val truth = paper.drawn(
                    app,
                    session.sketch.with(paper = xyz.liecosys.papertabs.data.sketch.Paper.Plain),
                    view,
                    session.width.toInt(),
                    session.height.toInt(),
                    theme == ThemeMode.DARK
                )
                val screen = rule.onRoot().captureToImage().asAndroidBitmap()
                val seen = kotlin.random.Random(6)
                val back = truth.getPixel(0, 0)
                fun far(a: Int, b: Int) = listOf(0, 8, 16).any { shift ->
                    kotlin.math.abs((a shr shift and 255) - (b shr shift and 255)) > 48
                }
                val spots = List(4_000) {
                    seen.nextInt(truth.width) to seen.nextInt(140, 1_000)
                }.filter { (x, y) -> far(truth.getPixel(x, y), back) }
                ink = spots.size
                spots.count { (x, y) -> far(truth.getPixel(x, y), screen.getPixel(x, y)) } <= spots.size / 12 + 2
            }
            println("seed $seed: ${end.items.size} items, $steps steps, $ink of 4000 spots inked")
            look("wild-$seed")
        } catch (problem: Throwable) {
            look("wild-$seed-broken")
            throw AssertionError("seed $seed after\n${log.joinToString("\n")}", problem)
        }
    }

    @Test
    fun wildHandsInTheLight() = wildHands(System.getenv("SEED")?.toInt() ?: 1, ThemeMode.LIGHT)

    @Test
    fun wildHandsInTheDark() = wildHands((System.getenv("SEED")?.toInt() ?: 1) + 1_000, ThemeMode.DARK)

    private fun takeAColor(theme: ThemeMode) {
        open(theme = theme)
        newBoard()
        val picture = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        for (x in 0 until 40) for (y in 0 until 40) picture.setPixel(x, y, if (x < 20) 0xFF3A7F5B.toInt() else 0xFFFFFFFF.toInt())
        val bytes = java.io.ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        rule.runOnIdle { viewModel.sketching!!.addPhoto(xyz.liecosys.papertabs.data.sketch.SketchImage(bytes, 40, 40)) }
        press("Pen")
        val session = viewModel.sketching!!
        waitUntil("the picture is on the board", runTimers = true) { rule.waitForIdle(); session.colorAt(260f, 780f) == 0xFF3A7F5B.toInt() }
        fun dropper() {
            press("More colors")
            rule.mainClock.advanceTimeBy(1_500)
            rule.onNodeWithText("Take a color from the board").performScrollTo().performClick()
            rule.mainClock.advanceTimeBy(1_500)
            rule.waitForIdle()
            rule.onNodeWithText("Drag to the color you want, then let go.").assertExists()
        }
        dropper()
        rule.onRoot().performTouchInput {
            down(Offset(460f, 700f))
            moveTo(Offset(300f, 760f), 16)
            moveTo(Offset(260f, 780f), 16)
        }
        rule.waitForIdle()
        look("sketch-dropper-$theme")
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(0xFF3A7F5B.toInt(), SketchTools.color)
        assertEquals(0xFF3A7F5B.toInt(), AppSettings.ownColors.value.first())
        assertNull(session.dropper)
        assertEquals("nothing was drawn", 1, items.size)
        dropper()
        rule.onRoot().performTouchInput { click(Offset(460f, 780f)) }
        rule.waitForIdle()
        assertEquals(
            "what looks white stays white",
            0xFFFFFFFF.toInt(),
            xyz.liecosys.papertabs.data.sketch.shownColor(SketchTools.color, theme == ThemeMode.DARK)
        )
        dropper()
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        assertNull(session.dropper)
    }

    @Test
    fun aColorIsTakenFromAPicture() = takeAColor(ThemeMode.LIGHT)

    @Test
    fun aColorIsTakenFromAPictureInTheDark() = takeAColor(ThemeMode.DARK)

    @Test
    fun anUntouchedNewBoardLeavesNothingBehind() {
        open()
        newBoard()
        rule.runOnIdle { viewModel.draftSketch() }
        assertNull(stored())
        press("Done")
        waitUntil("gone", runTimers = true) { rule.waitForIdle(); viewModel.sketching == null }
        assertNull(stored())
        assertEquals(1, viewModel.uiState.value.lines.size)
    }

    @Test
    fun whereYouLeftOffFollowsEveryLeavingEvenWithoutAChange() {
        open()
        newBoard()
        draw(Offset(150f, 500f), Offset(560f, 500f))
        press("Done")
        waitUntil("closed", runTimers = true) { rule.waitForIdle(); viewModel.sketching == null }
        fun last() = board.sketch.spots.single { it.isLast }
        fun openAgain() {
            press("Drawing board")
            waitUntil("open", runTimers = true) { rule.waitForIdle(); viewModel.sketching?.view != null }
            rule.mainClock.advanceTimeBy(1_500)
            rule.waitForIdle()
        }
        fun leave() {
            press("Cancel")
            waitUntil("closed", runTimers = true) { rule.waitForIdle(); viewModel.sketching == null }
        }
        openAgain()
        val written = viewModel.uiState.value.lines.firstNotNullOf { it.picture }
        for (x in listOf(70.0, 900.0)) {
            val place = xyz.liecosys.papertabs.data.sketch.SketchView(x, 40.0, 5.0)
            rule.runOnIdle { board.view = place }
            assertFalse(board.isChanged)
            leave()
            assertEquals("the note itself isn't touched", written, viewModel.uiState.value.lines.firstNotNullOf { it.picture })
            openAgain()
            assertEquals(place.x to place.scale, last().x to last().scale)
            assertFalse("no question about unsaved changes", board.isChanged)
        }
        leave()
        openAgain()
        assertEquals("a look without moving keeps it", 900.0, last().x, 0.0)
        rule.runOnIdle { board.view = xyz.liecosys.papertabs.data.sketch.SketchView(-300.0, 0.0, 2.0) }
        rule.runOnIdle { viewModel.draftSketch() }
        assertEquals(
            "Home counts, too",
            -300.0,
            xyz.liecosys.papertabs.data.sketch.BoardPlaces.of(app, Picture.read(written)!!.blob)!!.x,
            0.0
        )
    }

    @Test
    fun theUndoPillGrowsOutOfTheButtonsAndGoesBackIn() {
        open()
        newBoard()
        draw(Offset(150f, 500f), Offset(560f, 500f))
        shown("Undo")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Undo").performClick()
        fun wide() = rule.onAllNodesWithText("undone", substring = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.width ?: 0f
        fun next() = rule.mainClock.advanceTimeByFrame().let { rule.waitForIdle(); wide() }
        val out = List(45) { next() }.dropWhile { it == 0f }
        assertTrue("it begins small: $out", out.first() < out.max() * 0.75f)
        assertTrue("it grows step by step: $out", out.count { it > out.first() + 1 && it < out.max() - 1 } >= 4)
        out.zipWithNext { a, b -> assertTrue("no jump: $out", kotlin.math.abs(b - a) < out.max() * 0.35f) }
        val back = List(140) { next() }
        val leaving = back.dropWhile { it >= out.max() - 2 }
        assertEquals("gone: $back", 0f, back.last(), 0f)
        assertTrue("it shrinks before it goes: $leaving", leaving.count { it > 0f } >= 3)
        rule.mainClock.autoAdvance = true
    }

    private fun fullDrawing() = Sketch(
        List(300) { n ->
            val random = java.util.Random(n.toLong())
            var x = random.nextDouble() * 1_500
            var y = random.nextDouble() * 1_500
            var turn = random.nextDouble() * 6
            Ink(n + 1L, if (n % 3 == 0) 0xFFD93025.toInt() else BLACK_INK, 5.0, false, DoubleArray(400) { i ->
                if (i % 2 == 0) {
                    turn += random.nextGaussian() * 0.3
                    x += cos(turn) * 3
                    x
                } else {
                    y += sin(turn) * 3
                    y
                }
            })
        },
        listOf(
            xyz.liecosys.papertabs.data.sketch.Spot(200.0, 200.0, 6.0, 1),
            xyz.liecosys.papertabs.data.sketch.Spot(1_300.0, 1_300.0, 9.0, 2),
            xyz.liecosys.papertabs.data.sketch.Spot(300.0, 1_200.0, 20.0, 3, "Far")
        )
    )

    private fun assertBoardShowsItsDrawing(step: String) {
        waitUntil("the picture of $step", timeoutMs = 60_000, runTimers = true) {
            rule.waitForIdle()
            val truth = xyz.liecosys.papertabs.data.sketch.SketchPicture.drawn(
                app,
                board.sketch.with(paper = xyz.liecosys.papertabs.data.sketch.Paper.Plain),
                board.view!!,
                board.width.toInt(),
                board.height.toInt(),
                false
            )
            val random = kotlin.random.Random(5)
            (0 until 1_500).count {
                val x = random.nextInt(truth.width)
                val y = random.nextInt(truth.height)
                kotlin.math.abs((truth.getPixel(x, y) shr 8 and 255) - (board.colorAt(x.toFloat(), y.toFloat()) shr 8 and 255)) > 40
            } < 30
        }
    }

    @Test
    fun aFullDrawingKeepsEverythingThroughTripsDrawingUndoAndSaving() {
        val whole = fullDrawing()
        open(NoteLineEntity(noteId = 0, lineType = NoteLineEntity.TYPE_PICTURE, picture = app.repository.pictures.add(whole).write()))
        fun openIt() {
            press("Drawing board")
            shown("Pen")
            rule.mainClock.advanceTimeBy(1_500)
            assertBoardShowsItsDrawing("opening")
        }
        fun assertAllThere(more: Int, step: String) {
            assertEquals(step, whole.items.map { it.id }, items.take(300).map { it.id })
            whole.items.zip(items).forEach { (a, b) -> assertArrayEquals(step, (a as Ink).points, (b as Ink).points, 0.01) }
            assertEquals(step, 300 + more, items.size)
            assertEquals(
                step,
                listOf("200.0 6.0", "1300.0 9.0", "300.0 20.0"),
                board.sketch.spots.filter { !it.isLast }.map { "${it.x} ${it.scale}" }
            )
        }
        openIt()
        var more = 0
        for (name in listOf("Spot 2", "Far", "Spot 1")) {
            press("Saved spots")
            waitUntil(name, runTimers = true) { rule.waitForIdle(); rule.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(name).performClick()
            val spot = board.sketch.spots.first { (it.name.ifEmpty { "Spot ${it.number}" }) == name }
            waitUntil("arrived at $name", timeoutMs = 30_000, runTimers = true) {
                rule.mainClock.advanceTimeBy(100)
                rule.waitForIdle()
                board.flight == null && board.view!!.x == spot.x && board.view!!.scale == spot.scale
            }
            assertBoardShowsItsDrawing(name)
            draw(Offset(150f, 500f), Offset(560f, 700f))
            assertBoardShowsItsDrawing("a line at $name")
            assertAllThere(++more, name)
        }
        press("Undo")
        rule.mainClock.advanceTimeBy(2_000)
        assertBoardShowsItsDrawing("undo")
        assertAllThere(--more, "undo takes back one thing")
        press("Show everything")
        waitUntil("all", timeoutMs = 30_000, runTimers = true) {
            rule.mainClock.advanceTimeBy(100)
            rule.waitForIdle()
            board.flight == null
        }
        assertBoardShowsItsDrawing("everything")
        press("Done")
        waitUntil("closed", timeoutMs = 30_000, runTimers = true) { rule.waitForIdle(); viewModel.sketching == null }
        openIt()
        assertAllThere(more, "after saving")
    }

    @Test
    fun aTouchThatStopsATripErasesNothing() {
        val whole = fullDrawing()
        open(NoteLineEntity(noteId = 0, lineType = NoteLineEntity.TYPE_PICTURE, picture = app.repository.pictures.add(whole).write()))
        press("Drawing board")
        shown("Pen")
        rule.mainClock.advanceTimeBy(1_500)
        press("Eraser")
        SketchTools.rubWay = xyz.liecosys.papertabs.ui.sketch.RubWay.Whole
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { board.fly(board.sketch.spots.first { it.number == 2 }) }
        repeat(20) { rule.mainClock.advanceTimeByFrame() }
        assertTrue(board.flight != null)
        rule.onRoot().performTouchInput {
            down(Offset(200f, 500f))
            for (i in 1..12) moveTo(Offset(200f + i * 25, 500f + i * 10), 8)
            up()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertNull(board.flight)
        assertEquals(300, items.size)
        draw(Offset(200f, 500f), Offset(500f, 620f))
        assertTrue("the next touch erases again", items.size != 300 || items.any { it.rubs.isNotEmpty() })
    }

    @Test
    fun aBoardOpensWithThePictureTheNoteAlreadyShows() {
        val whole = fullDrawing()
        open(NoteLineEntity(noteId = 0, lineType = NoteLineEntity.TYPE_PICTURE, picture = app.repository.pictures.add(whole).write()))
        val picture = Picture.read(viewModel.uiState.value.lines.firstNotNullOf { it.picture })!!
        waitUntil("the note shows it", timeoutMs = 60_000, runTimers = true) {
            rule.waitForIdle()
            xyz.liecosys.papertabs.data.pictures.PictureBitmaps.lookOf(picture, false) != null
        }
        press("Drawing board")
        waitUntil("open", timeoutMs = 60_000, runTimers = true) { rule.waitForIdle(); viewModel.sketching?.view != null }
        val first = board.firstLook!!.film
        val used = whole.used!!
        assertTrue("it lies where the drawing is", first.shown.holds(used) && used.width / first.shown.width > 0.5)
        assertBoardShowsItsDrawing("opening")
    }

    private fun openBoard(whole: Sketch) {
        open(NoteLineEntity(noteId = 0, lineType = NoteLineEntity.TYPE_PICTURE, picture = app.repository.pictures.add(whole).write()))
        press("Drawing board")
        shown("Pen")
        rule.mainClock.advanceTimeBy(1_500)
    }

    @Test
    fun everyKindOfThingCanBeTurnedByItsHandle() {
        val square = doubleArrayOf(-1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0)
        val png = java.io.ByteArrayOutputStream().also {
            Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val line = { x: Double -> DoubleArray(60) { if (it % 2 == 0) x + it else 40 * sin(it / 5.0) } }
        val all = listOf(
            Ink(
                1,
                BLACK_INK,
                4.0,
                false,
                line(0.0),
                FloatArray(30) { 0.5f + it / 40f }
            ), Ink(2, BLACK_INK, 14.0, true, line(100.0)), Ink(3, BLACK_INK, 4.0, false, line(200.0), null, Dash.Dashed),
            Ink(
                4,
                BLACK_INK,
                6.0,
                false,
                line(300.0),
                rubs = listOf(Rub(doubleArrayOf(320.0, -50.0, 320.0, 50.0), 10.0))
            ), Ink(5, BLACK_INK, 6.0, false, doubleArrayOf(400.0, 0.0)),
            Shape(
                6,
                Form.Polygon,
                0.0,
                200.0,
                50.0,
                0.0,
                0.0,
                30.0,
                square,
                BLACK_INK,
                3.0,
                0xFFFFAA00.toInt(),
                true,
                label = "Hello",
                labelSize = 12.0
            ), Shape(7, Form.Oval, 200.0, 200.0, 50.0, 0.0, 0.0, 30.0, doubleArrayOf(), BLACK_INK, 3.0, dash = Dash.Dotted),
            Arrow(8, 50.0, 200.0, 150.0, 200.0, 0.1, true, true, BLACK_INK, 3.0, from = 6, to = 7),
            Photo(9, 300.0, 150.0, 80.0, 60.0, SketchImage(png, 40, 30)),
            Words(10, 0.0, 300.0, "Some words", 16.0, BLACK_INK, 120.0, 0.0), Fill(
                11,
                0xFF188038.toInt(),
                listOf(doubleArrayOf(200.0, 300.0, 300.0, 300.0, 250.0, 380.0))
            )
        )
        openBoard(Sketch(all))
        val ids = items.map { it.id }
        press("Select")
        for (view in listOf(null, SketchView(200.0, 200.0, 1.2))) for (id in ids) {
            rule.runOnIdle {
                board.chosen = setOf(id)
                board.view = view ?: SketchView.fitting(items.first { it.id == id }.bounds, board.width, board.height, 200.0, most = 60.0)
            }
            rule.mainClock.advanceTimeBy(300)
            rule.waitForIdle()
            val before = items.first { it.id == id }
            val at = frameOf(board, listOf(before), 2f)?.handles?.firstOrNull { it.first == Handle.Turn }?.second ?: continue
            rule.onRoot().performTouchInput { down(at) }
            for (step in 1..8) {
                rule.onRoot().performTouchInput { moveTo(at + Offset(25f * step, 18f * step), 16) }
                if (step == 4) rule.onRoot().captureToImage()
            }
            rule.onRoot().performTouchInput { up() }
            rule.waitForIdle()
            assertTrue("${before::class.simpleName} $id is turned", items.first { it.id == id } !== before)
        }
        assertEquals("nothing is doubled or lost", ids, items.map { it.id })
    }

    @Test
    fun turningThePhoneKeepsTheBoardAlsoWhileAThingIsTurned() {
        openBoard(fullDrawing())
        for (wide in listOf(true, false)) {
            isWide = wide
            rule.waitForIdle()
            assertBoardShowsItsDrawing("the phone turned, wide $wide")
        }
        press("Select")
        rule.runOnIdle { board.chooseAll() }
        val used = board.sketch.used!!
        for (step in 1..4) {
            rule.runOnIdle { board.carry(Change.move(0.0, 0.0), Turn(used.centerX, used.centerY, 0.1 * step)) }
            isWide = step % 2 == 1
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(200)
            rule.onRoot().captureToImage()
        }
        rule.runOnIdle { board.dropCarried() }
        assertBoardShowsItsDrawing("let go")
        assertEquals(300, items.size)
        assertEquals("everything stays picked", 300, board.chosen.size)
    }
}
