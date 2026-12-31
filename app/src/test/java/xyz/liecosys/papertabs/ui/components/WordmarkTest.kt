package xyz.liecosys.papertabs.ui.components

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.em
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.widget.TextLook
import xyz.liecosys.papertabs.widget.WidgetTextRenderer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WordmarkTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun brand(night: Boolean) = listOf(BrandColors.lie(night), BrandColors.co(night), BrandColors.sys(night))

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun TextLayoutResult.colors() = layoutInput.text.spanStyles.filter { it.item.fontFamily != null }.map { it.item.color }

    @Test
    fun onlyTheExactWordIsFound() {
        assertTrue(brandParts("Liecosys, liecosys.xyz and LIECOSY", false).isEmpty())
        assertEquals(listOf(3 to 6, 6 to 8, 8 to 11), brandParts("by LIECOSYS", false).map { it.start to it.end })
        assertEquals(brand(true) + brand(true), brandParts("LIECOSYS/LIECOSYSx", true).map { it.color })
    }

    @Test
    fun aSearchHitIsDrawnOverTheWord() {
        val plain = AnnotatedString("no word here")
        assertSame(plain, plain.branded(false, 1f))
        val hit = SpanStyle(background = Color.Yellow)
        val shown = AnnotatedString("at LIECOSYS", listOf(AnnotatedString.Range(hit, 3, 6))).branded(false, 1.25f)
        assertEquals("at LIECOSYS", shown.text)
        assertEquals(hit, shown.spanStyles.last().item)
        assertEquals(0.8f.em, shown.spanStyles.first().item.fontSize)
    }

    @Test
    fun everyTextShowsItInTheColoursOfTheTheme() {
        var mode by mutableStateOf(ThemeMode.LIGHT)
        rule.setContent { PaperTabsTheme(themeMode = mode) { Text("Made by LIECOSYS") } }
        assertEquals(brand(false), rule.onNodeWithText("Made by LIECOSYS").layout().colors())
        rule.runOnIdle { mode = ThemeMode.DARK }
        rule.waitForIdle()
        assertEquals(brand(true), rule.onNodeWithText("Made by LIECOSYS").layout().colors())
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun typingKeepsTheTextPlainAndTheCursorInPlace() {
        var value by mutableStateOf(TextFieldValue())
        rule.setContent {
            PaperTabsTheme(themeMode = ThemeMode.LIGHT) {
                BasicTextField(value, { value = it }, visualTransformation = brandTyping())
            }
        }
        val field = rule.onNode(hasSetTextAction())
        "LIECOSYS".forEach { field.performTextInput(it.toString()) }
        assertEquals(brand(false), field.layout().colors())
        field.performTextInputSelection(TextRange(3, 5))
        assertEquals(TextRange(3, 5), value.selection)
        field.performTextInput("x")
        rule.waitForIdle()
        assertEquals("LIExSYS", value.text)
        assertTrue(value.annotatedString.spanStyles.isEmpty())
        assertTrue(field.layout().colors().isEmpty())
    }

    @Test
    fun aWidgetKeepsTheColours() {
        val look = TextLook(16f, Color.Black, 300f)
        val plain = WidgetTextRenderer.draw(context, "Liecosys", look)
        assertEquals(Bitmap.Config.ALPHA_8, plain.bitmap.config)
        for (night in listOf(false, true)) {
            val picture = WidgetTextRenderer.draw(context, "by LIECOSYS", look.copy(color = if (night) Color.White else Color.Black))
            assertEquals(Bitmap.Config.ARGB_8888, picture.bitmap.config)
            assertEquals(null, picture.tint)
            val pixels = IntArray(picture.bitmap.width * picture.bitmap.height)
            picture.bitmap.getPixels(pixels, 0, picture.bitmap.width, 0, 0, picture.bitmap.width, picture.bitmap.height)
            brand(night).forEach { assertTrue("$it", it.toArgb() in pixels) }
        }
    }

    @Test
    fun noTextOrFieldIsLeftOut() {
        val sources = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(sources.size > 50)
        assertEquals(emptyList<String>(), sources.filter { "import androidx.compose.material3.Text\n" in it.readText() }.map { it.name })
        val field = Regex("""\b(?:Basic|Outlined)TextField\(""")
        val without = sources.flatMap { source ->
            val text = source.readText()
            field.findAll(text).filter {
                "visualTransformation" !in text.substring(it.range.first, minOf(text.length, it.range.first + 400))
            }.map { source.name }
        }
        assertEquals(listOf("EraseEverything.kt", "ReminderDialog.kt"), without.sorted())
    }
}
