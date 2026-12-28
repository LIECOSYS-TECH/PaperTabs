package xyz.liecosys.papertabs.ui.editor

import androidx.compose.ui.semantics.getOrNull
import xyz.liecosys.papertabs.data.sketch.Fill
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.sketch.BoardOption
import org.junit.Assert.assertNotNull
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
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
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Form
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.StoredSketch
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
import xyz.liecosys.papertabs.ui.sketch.SketchTools
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.ui.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private lateinit var viewModel: NoteEditorViewModel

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
                    (listOf(NoteLineEntity(noteId = id, text = "before", lineOrder = 0)) + lines).mapIndexed { index, line -> line.copy(noteId = id, lineOrder = index) }
                )
            }
        }
        viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("loaded") { viewModel.uiState.value.isLoaded }
        rule.setContent { PaperTabsTheme(themeMode = theme) { PaperSheetProvider { NoteEditorScreen(viewModel, {}, {}, {}, {}) } } }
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
        val corners = listOf(Offset(left, top), Offset(right, top + 6), Offset(right - 5, bottom), Offset(left + 4, bottom - 6), Offset(left, top + 4))
        return corners.zipWithNext { a, b -> (0 until 16).map { a + (b - a) * (it / 16f) } }.flatten() + corners.last()
    }

    private fun circle(x: Float, y: Float, r: Float) = (0..60).map { Offset(x + r * cos(it * 2 * PI / 60).toFloat(), y + r * 0.96f * sin(it * 2 * PI / 60).toFloat()) }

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
        rule.onNodeWithText("This drawing has parts from a newer PaperTabs. You can look at it and share it, but not change it.").assertExists()
        listOf("Pen", "Eraser", "Undo", "Done").forEach { assertTrue(it, rule.onAllNodesWithContentDescription(it).fetchSemanticsNodes().isEmpty()) }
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
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertTrue(viewModel.sketching!!.view!!.scale < first * 3)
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
    fun aRubberAndTheOtherToolsWorkByTouch() {
        open()
        newBoard()
        draw(Offset(150f, 500f), Offset(570f, 500f))
        press("Highlighter")
        draw(Offset(150f, 620f), Offset(570f, 620f))
        assertTrue((items.last() as Ink).isMarker)
        press("Eraser")
        draw(Offset(360f, 420f), Offset(360f, 560f))
        assertEquals(1, items[0].rubs.size)
        assertEquals(0, items[1].rubs.size)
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
        assertEquals(1, viewModel.sketching!!.chosen.size)
        press("Fill")
        look("sketch-fill")
        rule.onNodeWithContentDescription("Blue").performClick()
        rule.waitForIdle()
        assertTrue((items.single() as Shape).fill != 0)
        press("Duplicate")
        assertEquals(2, items.size)
        press("Delete")
        assertEquals(1, items.size)
        look("sketch-dark")
        press("Saved spots")
        look("sketch-spots")
        rule.onNodeWithText("Save this spot").performClick()
        rule.waitForIdle()
        assertEquals(1, viewModel.sketching!!.sketch.spots.size)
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
        assertEquals(1, items.single().rubs.size)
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
        val now = FontStyleStore.boardOptions.value
        FontStyleStore.setBoardOptions(app, if (isOn) now + name else now - name)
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
            listOf(Offset(100f, 520f), Offset(100f, 320f), Offset(460f, 320f), Offset(460f, 520f), Offset(290f, 530f)).forEach { moveTo(it, 16) }
            up()
        }
        rule.waitForIdle()
        assertTrue("nothing moved", items === before)
        assertEquals(items.take(2).map { it.id }.toSet(), viewModel.sketching!!.chosen)
    }

    @Test
    fun theOptionsChangeHowTheBoardDraws() {
        FontStyleStore.setBoardOptions(app, BoardOption.AtFirst)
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
        assertEquals("off, so nothing is undone", 2, items.size)
        pickWith("tap_undo", true)
        fingers(2)
        assertEquals(1, items.size)
        fingers(3)
        assertEquals(2, items.size)
        pickWith("whole_lines", true)
        press("Eraser")
        draw(Offset(360f, 450f), Offset(360f, 560f))
        assertEquals("the touched line is gone", 1, items.size)
        assertTrue(items.single().rubs.isEmpty())
        FontStyleStore.setBoardOptions(app, BoardOption.AtFirst)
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
        waitUntil("nothing there", runTimers = true) { rule.waitForIdle(); viewModel.sketching!!.pouring == null }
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
        assertEquals(own, FontStyleStore.ownColors.value.first())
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
        rule.onNodeWithText("With a passphrase").performClick()
        rule.waitForIdle()
        look("sketch-share-file")
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        press("Undo")
        assertEquals(0, viewModel.sketching!!.sketch.board)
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
                    val points = if (kind == 0) circle(from.x, from.y, random.nextInt(20, 260).toFloat()) else List(random.nextInt(2, 20)) { spot() }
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
                    root().performTouchInput { pinch(from - Offset(far, 0f), from - Offset(to, 30f), from + Offset(far, 0f), from + Offset(to, 30f), 120) }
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
                    val nodes = rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().filter { it.boundsInRoot.width > 0 }
                    val node = nodes.randomOrNull(random) ?: return
                    fun wordsOf(it: androidx.compose.ui.semantics.SemanticsNode): List<String> = it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { emptyList() } +
                        it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { text -> text.text } + it.children.flatMap(::wordsOf)
                    val name = wordsOf(node).joinToString()
                    if (offLimits.any { name.contains(it, ignoreCase = true) } || (name == "Cancel" && session.dropper == null)) return
                    log += "press $name"
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.action?.let { press -> rule.runOnUiThread { press() } }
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
            waitUntil("calm", runTimers = true) { rule.waitForIdle(); session.pouring == null && session.spreading == null && session.flight == null && session.morphing == null }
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
                val truth = paper.drawn(app, session.sketch.with(paper = xyz.liecosys.papertabs.data.sketch.Paper.Plain), view, session.width.toInt(), session.height.toInt(), theme == ThemeMode.DARK)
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
                val truth = paper.drawn(app, session.sketch.with(paper = xyz.liecosys.papertabs.data.sketch.Paper.Plain), view, session.width.toInt(), session.height.toInt(), theme == ThemeMode.DARK)
                val screen = rule.onRoot().captureToImage().asAndroidBitmap()
                val seen = kotlin.random.Random(6)
                val back = truth.getPixel(0, 0)
                fun far(a: Int, b: Int) = listOf(0, 8, 16).any { shift -> kotlin.math.abs((a shr shift and 255) - (b shr shift and 255)) > 48 }
                val spots = List(4_000) { seen.nextInt(truth.width) to seen.nextInt(140, 1_000) }.filter { (x, y) -> far(truth.getPixel(x, y), back) }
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
        assertEquals(0xFF3A7F5B.toInt(), FontStyleStore.ownColors.value.first())
        assertNull(session.dropper)
        assertEquals("nothing was drawn", 1, items.size)
        dropper()
        rule.onRoot().performTouchInput { click(Offset(460f, 780f)) }
        rule.waitForIdle()
        assertEquals("what looks white stays white", 0xFFFFFFFF.toInt(), xyz.liecosys.papertabs.data.sketch.shownColor(SketchTools.color, theme == ThemeMode.DARK))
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
}
