// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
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
import java.util.Locale
import org.junit.After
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
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchShare
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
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

    private fun receive(file: ByteArray) {
        val uri = Uri.parse("content://chat/drawing")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { file.inputStream() }
        assertTrue(isDrawingFile(app, uri))
        rule.setContent { PaperTabsTheme { PaperSheetProvider { ReceivedDrawing(uri, app.repository, {}) { added = it } } } }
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
        assertEquals(1, app.repository.pictures.sketch(Picture.read(line.picture!!)!!)!!.sketch.items.size)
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
    fun theZoomReadsWell() {
        assertEquals(
            listOf("100%", "50%", "250%", "999%", "10\u00D7", "15\u00D7", "1,500\u00D7", "33,300\u00D7", "9.5%", "0.012%"),
            listOf(1.0, 0.5, 2.5, 9.99, 10.0, 15.2, 1_500.0, 33_333.0, 0.095, 0.00012).map { zoomText(it, Locale.ENGLISH) }
        )
    }
}
