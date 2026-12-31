package xyz.liecosys.papertabs.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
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
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PictureScreenTest {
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
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun jpeg(): ByteArray {
        val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.rgb(90, 140, 200))
            drawCircle(320f, 240f, 150f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 200, 80) })
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    private fun open() {
        val picture = app.repository.pictures.add(jpeg(), 640, 480)
        val id = offMain {
            app.repository.createNewNote().also { id ->
                app.repository.saveNote(
                    id, "Trip", "#CBE1F5",
                    listOf(
                        NoteLineEntity(noteId = id, text = "See liecosys.com", lineOrder = 0),
                        NoteLineEntity(noteId = id, lineType = NoteLineEntity.TYPE_PICTURE, picture = picture.write(), lineOrder = 1),
                        NoteLineEntity(noteId = id, text = "after", lineOrder = 2)
                    )
                )
            }
        }
        viewModel = stopAtEnd(NoteEditorViewModel(id, app.repository))
        waitUntil("loaded") { viewModel.uiState.value.isLoaded }
        rule.setContent {
            PaperTabsTheme { PaperSheetProvider { NoteEditorScreen(viewModel, {}, {}, {}, {}) } }
        }
        shown("Picture")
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

    private fun picture(): Picture? = viewModel.uiState.value.lines.firstNotNullOfOrNull { it.picture?.let(Picture::read) }

    private fun look(name: String) {
        val folder = System.getProperty("looks") ?: System.getenv("LOOKS") ?: return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aTapOpensThePictureAndDrawingOnItIsKept() {
        open()
        look("note")
        press("Picture")
        look("viewer")
        press("Draw")
        rule.onRoot().performTouchInput { swipe(center.copy(x = center.x - 120f), center.copy(x = center.x + 120f), 300) }
        rule.waitForIdle()
        look("drawing")
        press("Done")
        waitUntil("drawn", runTimers = true) { rule.waitForIdle(); picture()?.strokes?.size == 1 }
    }

    @Test
    fun aRubberLeavesTheLineAndBothSizesAreSlid() {
        open()
        press("Picture")
        press("Draw")
        fun across() = rule.onRoot().performTouchInput { swipe(center.copy(x = center.x - 200f), center.copy(x = center.x + 200f), 300) }
        rule.onNodeWithContentDescription("Line thickness").performTouchInput { swipe(center, centerRight, 200) }
        rule.waitForIdle()
        across()
        press("Eraser")
        rule.onNodeWithContentDescription("Eraser size").performTouchInput { swipe(center, centerLeft, 200) }
        rule.waitForIdle()
        rule.onRoot().performTouchInput { click(center) }
        rule.waitForIdle()
        look("erased")
        press("Done")
        waitUntil("rubbed", runTimers = true) { rule.waitForIdle(); picture()?.strokes?.size == 2 }
        val (line, rubbed) = picture()!!.strokes
        assertTrue(line.width > 0.03f)
        assertEquals(line.points.size / 2, line.weights.size)
        assertTrue(rubbed.isEraser && rubbed.width < line.width)
    }

    @Test
    fun leavingADrawingAsksAndZoomMakesAFinerLine() {
        open()
        press("Picture")
        press("Draw")
        fun across() = rule.onRoot().performTouchInput { swipe(center.copy(x = center.x - 100f), center.copy(x = center.x + 100f), 300) }
        rule.onNodeWithContentDescription("Line thickness").performTouchInput { click(center) }
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            pinch(
                center.copy(x = center.x - 40f),
                center.copy(x = center.x - 200f),
                center.copy(x = center.x + 40f),
                center.copy(x = center.x + 200f)
            )
        }
        rule.waitForIdle()
        across()
        look("zoomed")
        press("Cancel")
        look("asking")
        rule.onNodeWithText("Keep editing").performClick()
        rule.waitForIdle()
        press("Cancel")
        rule.onNodeWithText("Save").performClick()
        waitUntil("saved", runTimers = true) { rule.waitForIdle(); picture()?.strokes?.size == 1 }
        assertTrue(picture()!!.strokes.single().width < 0.005f)
        press("Draw")
        across()
        press("Cancel")
        rule.onNodeWithText("Discard").performClick()
        rule.waitForIdle()
        press("Draw")
        press("Cancel")
        rule.onNodeWithText("Keep editing").assertDoesNotExist()
        assertEquals(1, picture()!!.strokes.size)
    }

    @Test
    fun aPictureIsTurnedAndCropped() {
        open()
        press("Picture")
        press("Crop and rotate")
        press("Rotate")
        look("crop")
        press("Done")
        waitUntil("turned", runTimers = true) { rule.waitForIdle(); picture()?.turns == 1 }
    }

    @Test
    fun aDeletedPictureComesBackWithUndo() {
        open()
        press("Picture")
        press("Delete picture")
        waitUntil("gone", runTimers = true) { rule.waitForIdle(); picture() == null }
        viewModel.undo()
        assertEquals(0, picture()?.turns)
    }

    @Test
    fun theToolbarOffersEveryWayToAddOne() {
        open()
        press("Add to note")
        listOf("From gallery", "Take a photo", "Paste a picture").forEach { label ->
            waitUntil(label, runTimers = true) {
                rule.waitForIdle()
                runCatching { rule.onNodeWithText(label).assertIsDisplayed() }.isSuccess
            }
        }
        look("add")
        assertTrue(picture() != null)
    }

    @Test
    fun anUnsavedDrawingOnAPictureComesBackAfterAndroidClosesTheApp() {
        open()
        press("Picture")
        press("Draw")
        rule.onRoot().performTouchInput { swipe(center.copy(x = center.x - 120f), center.copy(x = center.x + 120f), 300) }
        rule.waitForIdle()
        viewModel.draftSketch()
        assertEquals("nothing is saved to the note", 0, picture()!!.strokes.size)
        val file = File(app.filesDir, "retouched")
        assertTrue(file.isFile)
        assertTrue("it is encrypted", picture()!!.key !in file.readText())
        val again = stopAtEnd(NoteEditorViewModel(viewModel.noteId, app.repository))
        waitUntil("loaded again") { again.uiState.value.isLoaded }
        val key = offMain { again.findRetouch() }
        assertEquals(again.uiState.value.lines.single { it.isPicture }.clientKey, key)
        assertEquals(1, again.retouch!!.picture.strokes.size)
        press("Done")
        waitUntil("drawn", runTimers = true) { rule.waitForIdle(); picture()?.strokes?.size == 1 && !file.exists() }
    }
}
