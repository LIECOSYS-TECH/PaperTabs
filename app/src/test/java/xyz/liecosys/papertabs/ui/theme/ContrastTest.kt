package xyz.liecosys.papertabs.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import java.time.LocalTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.widget.PhoneTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class ContrastTest {
    @After
    fun light() {
        PaperPalette.isDarkMode = false
    }

    private val RED_ON_DARK = 2.8f

    private fun contrast(ink: Color, paper: Color): Float {
        val shown = ink.compositeOver(paper).luminance() + 0.05f
        val behind = paper.luminance() + 0.05f
        return maxOf(shown, behind) / minOf(shown, behind)
    }

    private fun inBothModes(check: (String) -> Unit) = listOf(false, true).forEach {
        PaperPalette.isDarkMode = it
        check(if (it) "dark" else "light")
    }

    private fun check(name: String, ink: Color, paper: Color, atLeast: Float = 4.5f) {
        val found = contrast(ink, paper)
        assertTrue("$name is $found", found >= atLeast)
    }

    @Test
    fun allTextOnAllNotesCanBeRead() = inBothModes { mode ->
        PaperPalette.PastelSwatches.forEach { swatch ->
            val note = swatch.color
            val well = PaperPalette.NoteWell.compositeOver(note)
            val inks = mapOf(
                "ink" to PaperPalette.PrimaryInk,
                "quiet" to PaperPalette.MutedOliveTaupe,
                "placeholder" to PaperPalette.TitlePlaceholderInk,
                "ticked" to PaperPalette.CheckedTextInk,
                "empty" to PaperPalette.EmptyNoteInk,
                "red" to PaperPalette.DeleteIconTint,
                "green" to PaperPalette.ChecklistActiveTint
            )
            inks.forEach { (name, ink) ->
                val least = if (name == "red" && mode == "dark") RED_ON_DARK else 4.5f
                check("$mode ${swatch.storedKey} $name", ink, note, least)
                check("$mode ${swatch.storedKey} $name in a box", ink, well, least)
            }
            listOf(note, well).forEach { under ->
                check(
                    "$mode ${swatch.storedKey} search hit",
                    PaperPalette.SearchHighlightInk,
                    PaperPalette.SearchHighlightBg.compositeOver(under)
                )
            }
            check("$mode ${swatch.storedKey} edge", PaperPalette.edgeOf(note), PaperPalette.BoardCanvas, atLeast = 1.3f)
        }
    }

    @Test
    fun textAndControlsOnThePlainPagesCanBeRead() = inBothModes { mode ->
        listOf(PaperPalette.BoardCanvas, PaperPalette.SurfaceCard, PaperPalette.AddButtonFill).forEach { page ->
            check("$mode accent", PaperPalette.AccentTint, PaperPalette.AccentBg.compositeOver(page))
            check(
                "$mode red",
                PaperPalette.DeleteIconTint,
                PaperPalette.DeleteIconBg.compositeOver(page),
                if (mode == "dark") RED_ON_DARK else 4.5f
            )
            check("$mode quiet", PaperPalette.MutedOliveTaupe, page)
            check("$mode chosen", PaperPalette.AccentTint, PaperPalette.ChosenFill.compositeOver(page))
        }
        listOf(PaperPalette.PastelSkyBlue, PaperPalette.colorFromHex("#DFC2E6")).forEach { card ->
            check("$mode chosen on a settings card", PaperPalette.AccentTint, PaperPalette.ChosenFill.compositeOver(card))
        }
        check("$mode tick", PaperPalette.CheckboxTick, PaperPalette.CheckboxCheckedFill)
        check("$mode picked badge", PaperPalette.CheckboxTick, PaperPalette.AccentTint)
        check("$mode word on the tape", PaperPalette.PrimaryInk, PaperPalette.WrittenTape)
        check("$mode main button", PaperPalette.PrimaryInk, PaperPalette.FabBackground)
        check("$mode deleting button", PaperPalette.DestroyInk, PaperPalette.DestroyFill)
    }

    @Test
    fun everyRoleOfBothThemesIsOurs() {
        val stock = androidx.compose.material3.lightColorScheme() to androidx.compose.material3.darkColorScheme()
        val roles = androidx.compose.material3.ColorScheme::class.java.methods
            .filter { it.name.startsWith("get") && it.returnType == Long::class.javaPrimitiveType && it.parameterCount == 0 }
        assertTrue(roles.size >= 36)
        roles.forEach { role ->
            val name = role.name.removePrefix("get").substringBefore('-')
            if (name in setOf("Scrim", "OnError")) return@forEach
            assertFalse(name, role.invoke(LightPaperColorScheme) == role.invoke(stock.first))
            assertFalse(name, role.invoke(DarkPaperColorScheme) == role.invoke(stock.second))
        }
    }

    @Test
    fun theStoredCodesAndTheDrawnOnesGiveTheRightColour() {
        val old = listOf("#CBE1F5", "#F6F2B8", "#F5C6D6", "#C8E6CE", "#F8DEC0", "#DFC2E6")
        assertEquals(old, PaperPalette.PastelSwatches.map { it.storedKey })
        val light = listOf(0xFFC6DFF7, 0xFFF7F0A8, 0xFFF6C1D3, 0xFFC3E7CA, 0xFFF9D9B6, 0xFFDEC0E8).map { Color(it) }
        val dark = listOf(0xFF144366, 0xFF544300, 0xFF622440, 0xFF034933, 0xFF673112, 0xFF462C60).map { Color(it) }
        assertEquals(light, old.map { PaperPalette.lightColorFromHex(it.lowercase()) })
        assertEquals(dark, old.map { PaperPalette.colorFromHex(it, isDark = true) })
        assertEquals(dark[1], PaperPalette.colorFromHex("#F7F0A8", isDark = true))
        assertEquals(light[1], PaperPalette.lightColorFromHex("#544300"))
        assertEquals(light[0], PaperPalette.lightColorFromHex("nonsense"))
    }

    @Test
    fun aNightThatPassesMidnightIsUnderstood() {
        val ten = LocalTime.of(22, 0)
        val six = LocalTime.of(6, 0)
        assertTrue(PhoneTheme.isBetween(LocalTime.of(23, 30), ten, six))
        assertTrue(PhoneTheme.isBetween(LocalTime.of(3, 0), ten, six))
        assertFalse(PhoneTheme.isBetween(LocalTime.NOON, ten, six))
        assertTrue(PhoneTheme.isBetween(LocalTime.NOON, six, ten))
    }
}
