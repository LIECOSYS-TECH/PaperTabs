package xyz.liecosys.papertabs.ui.editor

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
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.data.sketch.Words
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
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
        press("Add picture or drawing")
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
        line.picture?.let(Picture::read)?.takeIf { it.isSketch }?.let { it to app.repository.pictures.sketch(it)!! }
    }

    private fun look(name: String) {
        val folder = System.getenv("LOOKS") ?: return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun shapesSnapArrowsStickAndEverythingIsKept() {
        open()
        press("Add picture or drawing")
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
