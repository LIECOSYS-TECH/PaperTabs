// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.board.BoardTopRow
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SplashNameTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private var gone = 0

    @After
    fun reset() {
        SplashName.flown(null)
        AppSettings.setStyle(app, PaperFontStyle.COMIC_NEUE)
    }

    private fun show(title: String = "PaperTabs", font: PaperFontStyle = PaperFontStyle.COMIC_NEUE) {
        AppSettings.setStyle(app, font)
        rule.setContent {
            PaperTabsTheme(fontStyle = font) {
                Box(Modifier.fillMaxSize().background(PaperPalette.BoardCanvas)) { BoardTopRow(title, "3 notes", start = null, end = {}) }
            }
        }
        rule.waitForIdle()
    }

    private fun view(spot: NameSpot) = IconToNameView(app, spot, RectF(72f, 352f, 648f, 928f), Color.CYAN, Color.BLUE) { gone++ }

    private fun inkOf(bitmap: Bitmap, paper: Int): RectF {
        val box = RectF(9999f, 9999f, -1f, -1f)
        for (y in 0 until 84) for (x in 0 until bitmap.width) {
            if (abs(Color.red(bitmap.getPixel(x, y)) - Color.red(paper)) > 100) box.union(x.toFloat(), y.toFloat())
        }
        return box
    }

    private fun landsOnTheName(font: PaperFontStyle) {
        show(font = font)
        val shown = rule.onRoot().captureToImage().asAndroidBitmap()
        val paper = shown.getPixel(700, 1200)
        val spot = SplashName.spot!!
        val drawn = Bitmap.createBitmap(shown.width, shown.height, Bitmap.Config.ARGB_8888).apply { eraseColor(paper) }
        view(spot).draw(Canvas(drawn), 0.899f, spot.place.positionInWindow().let { it.x to it.y + spot.baseline })
        val real = inkOf(shown, paper)
        val ours = inkOf(drawn, paper)
        assertTrue("$font $real $ours", listOf(real.left - ours.left, real.top - ours.top, real.right - ours.right).all { abs(it) <= 2f })
    }

    @Test
    fun theLettersLandExactlyOnTheName() = landsOnTheName(PaperFontStyle.COMIC_NEUE)

    @Test
    fun theyDoInHandwriting() = landsOnTheName(PaperFontStyle.HANDWRITING)

    @Test
    fun theyDoInCleanSans() = landsOnTheName(PaperFontStyle.CLEAN_SANS)

    @Test
    fun anOpenFolderIsNoPlaceToLand() {
        show(title = "Work")
        assertNull(SplashName.spot)
    }

    @Test
    fun aTouchEndsItAndShowsTheName() {
        show()
        val view = view(SplashName.spot!!)
        SplashName.flown(view)
        SplashName.touched()
        assertFalse(SplashName.isFlying)
        view.finish()
        view.finish()
        assertEquals(1, gone)
    }
}
