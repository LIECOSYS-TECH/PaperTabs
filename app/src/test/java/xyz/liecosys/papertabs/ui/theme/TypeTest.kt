package xyz.liecosys.papertabs.ui.theme

import android.content.Context
import androidx.compose.material3.Typography
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TypeTest {
    @get:Rule
    val rule = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun Typography.display() = listOf(displayLarge, displayMedium, displaySmall)

    private fun Typography.rest() = listOf(
        headlineLarge, headlineMedium, headlineSmall, titleLarge, titleMedium, titleSmall,
        bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall
    )

    private fun measurer(): TextMeasurer {
        lateinit var measurer: TextMeasurer
        rule.setContent { measurer = rememberTextMeasurer(0) }
        rule.waitForIdle()
        return measurer
    }

    @Test
    fun everyStyleHasTheChosenFontAndOneOfFiveSizes() {
        PaperFontStyle.entries.forEach { font ->
            val type = paperTypographyFor(font)
            (type.display() + type.rest()).forEach { assertEquals(fontFamilyFor(font), it.fontFamily) }
            assertEquals(5, type.rest().map { it.fontSize }.toSet().size)
        }
    }

    @Test
    fun notebookIsLargerInSizeAndLineHeight() {
        val casual = paperTypographyFor(PaperFontStyle.COMIC_NEUE).rest()
        val notebook = paperTypographyFor(PaperFontStyle.HANDWRITING).rest()
        casual.zip(notebook).forEach { (small, large) ->
            assertEquals(small.fontSize.value * 1.25f, large.fontSize.value, 0.01f)
            assertEquals(small.lineHeight.value * 1.25f, large.lineHeight.value, 0.01f)
        }
    }

    @Test
    fun mediumIsBolderThanRegular() {
        val measurer = measurer()
        PaperFontStyle.entries.forEach { font ->
            fun width(weight: FontWeight) = measurer.measure(
                "Titles have to stand out from the text below them",
                TextStyle(fontFamily = fontFamilyFor(font), fontWeight = weight, fontSize = 40.sp)
            ).multiParagraph.maxIntrinsicWidth
            assertEquals(width(FontWeight.Bold), width(FontWeight.Medium), 0f)
            assertTrue(font.name, width(FontWeight.Medium) != width(FontWeight.Normal))
            assertEquals(700, PaperTypefaces.of(context, font, isBold = true).weight)
        }
    }

    @Test
    fun urduRunsFromTheRightOnAnEnglishPhoneAndIsNotCut() {
        val measurer = measurer()
        val style = paperTypographyFor(PaperFontStyle.COMIC_NEUE).bodyMedium.written()
        val urdu = measurer.measure(
            "\u06A9\u0644 \u20A8500 \u062F\u06CC\u0646\u0627 \u06C1\u06D2\u06D4",
            style,
            constraints = Constraints(maxWidth = 600)
        )
        val english = measurer.measure("Pay 500 tomorrow.", style, constraints = Constraints(maxWidth = 600))
        assertEquals(ResolvedTextDirection.Rtl, urdu.getParagraphDirection(0))
        assertEquals(ResolvedTextDirection.Ltr, english.getParagraphDirection(0))
        assertTrue(urdu.size.height > english.size.height)
    }
}
