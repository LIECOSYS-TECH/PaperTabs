// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.net.Uri
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import java.io.InputStream
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.DamagedDrawing
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.SketchShare
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.SketchParts
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReceivedDrawingTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val sketch = Sketch(listOf(Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0))))
    private var added: Long? = null

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun setUp() = waitForVault(app)

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun receive(file: ByteArray, readsLeft: Int = Int.MAX_VALUE) {
        val uri = Uri.parse("content://chat/drawing")
        var left = readsLeft
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { if (left-- > 0) file.inputStream() else Full() }
        assertTrue(isDrawingFile(app, uri))
        rule.setContent { PaperTabsTheme { PaperSheetProvider { ReceivedDrawing(uri, app.repository, {}) { added = it } } } }
    }

    private class Full : InputStream() {
        override fun read(): Int = throw OutOfMemoryError()
    }

    private fun shown(text: String) = waitUntil(text, timeoutMs = 60_000, runTimers = true) {
        rule.waitForIdle()
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun addIt() {
        shown("Add")
        assertEquals("nothing is kept before Add", 0, offMain { app.repository.getAllNotesOnce().size })
        rule.onNodeWithText("Add").performClick()
        waitUntil("added", runTimers = true) { rule.waitForIdle(); added != null }
        val line = offMain { app.repository.getAllNotesOnce() }.single().lines.first { it.picture != null }
        assertEquals(1, app.repository.pictures.sketch(Picture.read(line.picture!!)!!).sketch.items.size)
    }

    @Test
    fun anOpenDrawingIsShownFirstAndThenKept() {
        receive(SketchShare.write(sketch, null))
        addIt()
    }

    @Test
    fun aLockedDrawingAsksForItsPassphrase() {
        receive(SketchShare.write(sketch, "river lamp stone"))
        shown("This drawing is locked")
        rule.onNode(hasSetTextAction()).performTextInput("river lamp")
        rule.onNodeWithText("Open").performClick()
        shown("That passphrase doesn't open this drawing.")
        rule.onNode(hasSetTextAction()).performTextReplacement("river lamp stone")
        rule.onNodeWithText("Open").performClick()
        addIt()
    }

    @Test
    fun aDamagedDrawingSaysSo() {
        receive(SketchShare.write(sketch, null).also { it[it.size - 1] = 9 })
        shown("This drawing is damaged and can't be opened.")
        assertTrue(rule.onAllNodesWithText("Add").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun aDrawingFromANewerAppSaysSoAndNotThatItIsDamaged() {
        receive(SketchShare.write(sketch, "river lamp stone").also { it[SketchShare.HEAD_BYTES] = 3 })
        shown("This drawing is locked")
        rule.onNode(hasSetTextAction()).performTextInput("river lamp stone")
        rule.onNodeWithText("Open").performClick()
        shown("This drawing was made with a newer PaperTabs. Update the app to open it.")
    }

    @Test
    fun tooLittleMemoryHasItsOwnMessage() {
        val file = SketchShare.write(sketch, null)
        receive(file, readsLeft = 1)
        shown("There isn't enough free memory for this drawing. Close other apps and try again.")
    }

    @Test
    fun tooLittleMemoryForThePassphraseIsNoDamage() {
        val problem = IllegalArgumentException("too little memory", OutOfMemoryError())
        assertEquals(R.string.drawing_low_memory, drawingProblem(problem, R.string.drawing_damaged))
        assertEquals(R.string.drawing_damaged, drawingProblem(DamagedDrawing(), R.string.drawing_damaged))
    }

    @Test
    fun aDrawingWithUnknownPartsIsKeptAsItCame() {
        val filled = sketch.with(items = sketch.items + Fill(2, BLACK_INK, listOf(doubleArrayOf(0.0, 0.0, 30.0, 0.0, 30.0, 30.0))))
        val body = SketchParts.add(SketchFile.write(filled), 40, canSkip = true, ByteArray(20) { 7 })
        receive(SketchShare.write(SketchFile.read(body), null))
        shown("This drawing has parts from a newer PaperTabs. You can look at it and share it, but not change it.")
        rule.onNodeWithText("Add").performClick()
        waitUntil("added", runTimers = true) { rule.waitForIdle(); added != null }
        val line = offMain { app.repository.getAllNotesOnce() }.single().lines.first { it.picture != null }
        assertArrayEquals(body, app.repository.pictures.read(Picture.read(line.picture!!)!!))
    }

    @Test
    fun theZoomReadsWell() {
        assertEquals(
            listOf("100%", "50%", "250%", "999%", "10\u00D7", "15\u00D7", "1,500\u00D7", "33,300\u00D7", "9.5%", "0.012%"),
            listOf(1.0, 0.5, 2.5, 9.99, 10.0, 15.2, 1_500.0, 33_333.0, 0.095, 0.00012).map { zoomText(it, Locale.ENGLISH) }
        )
    }

    @Test
    fun aSpaceTypedAfterThePassphraseDoesNotMatter() {
        assertEquals(1, readTyped(SketchShare.write(sketch, "river lamp stone"), "river lamp stone ").sketch.items.size)
        assertEquals(1, readTyped(SketchShare.write(sketch, "river lamp stone "), "river lamp stone ").sketch.items.size)
        org.junit.Assert.assertThrows(xyz.liecosys.papertabs.data.security.WrongPassphraseException::class.java) {
            readTyped(SketchShare.write(sketch, "river lamp stone"), "river lamp ")
        }
    }

    @Test
    fun aDrawingMadeToDoHarmIsRefused() {
        fun ink(id: Long, width: Double) = Sketch(listOf(Ink(id, BLACK_INK, width, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0))))
        assertTrue(SketchShare.isSafe(sketch))
        assertTrue(!SketchShare.isSafe(ink(1, 0.0)))
        assertTrue(!SketchShare.isSafe(ink(Long.MAX_VALUE, 3.0)))
    }
}
