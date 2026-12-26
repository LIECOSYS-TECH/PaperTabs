// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import androidx.annotation.StringRes
import xyz.liecosys.papertabs.R
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.toColorInt

data class PastelSwatch(
    @param:StringRes val label: Int,
    val storedKey: String,
    val light: Color,
    val dark: Color
) {
    val color: Color
        get() = if (PaperPalette.isDarkMode) dark else light

    internal fun isMeantBy(hex: String): Boolean =
        listOf(storedKey, light.toHex(), dark.toHex()).any { it.equals(hex, ignoreCase = true) }
}

private fun Color.toHex(): String = "#%06X".format(toArgb() and 0xFFFFFF)

object PaperPalette {
    var isDarkMode by mutableStateOf(false)

    val BoardCanvas: Color
        get() = if (isDarkMode) Color(0xFF191714) else Color(0xFFF5F1E4)

    val PrimaryInk: Color
        get() = if (isDarkMode) Color(0xFFF4F0E6) else Color(0xFF1E1D1A)

    val MutedOliveTaupe: Color
        get() = if (isDarkMode) Color(0xFFCDC6B8) else Color(0xFF575346)

    val TitlePlaceholderInk: Color
        get() = if (isDarkMode) Color(0xFFB9B2A4) else Color(0xFF585446)

    val EmptyNoteInk: Color
        get() = if (isDarkMode) Color(0xFFB9B2A4) else Color(0xFF585446)

    val CheckedTextInk: Color
        get() = if (isDarkMode) Color(0xFFB9B2A4) else Color(0xFF585446)

    val TapeFill: Color
        get() = if (isDarkMode) Color(0x52FFFDF6) else Color(0x78FFFDF6)

    val WrittenTape: Color
        get() = if (isDarkMode) Color(0xFF6B6862) else Color(0xFFFFFDF6)

    val TapeBorder: Color
        get() = if (isDarkMode) Color(0x45FFFFFF) else Color(0x365A5038)

    val CanvasWell: Color
        get() = if (isDarkMode) Color(0x24FFFFFF) else Color(0x80FFFFFF)

    val NoteWell: Color
        get() = if (isDarkMode) Color(0x40000000) else Color(0x80FFFFFF)

    val ControlBorder: Color
        get() = MutedOliveTaupe.copy(alpha = 0.35f)

    val SwatchBorder: Color
        get() = if (isDarkMode) Color(0x42FFFFFF) else Color(0x331E1D1A)

    val CardBorder: Color
        get() = if (isDarkMode) Color(0x2BFFFFFF) else Color(0x181E1D1A)

    val FabBackground: Color
        get() = if (isDarkMode) Color(0xFF144366) else Color(0xFFC6DFF7)

    val FabBorder: Color
        get() = if (isDarkMode) Color(0x38FFFFFF) else Color(0x261E1D1A)

    val AddButtonFill: Color
        get() = if (isDarkMode) Color(0xFF393835) else Color(0xFFFAF8F2)

    val AddButtonBorder: Color
        get() = CardBorder

    val DeleteIconTint: Color
        get() = if (isDarkMode) Color(0xFFFFBCB5) else Color(0xFF902F22)

    val DeleteIconBg: Color
        get() = if (isDarkMode) Color(0x33FF7A70) else Color(0x14B84A39)

    val DestroyFill: Color
        get() = if (isDarkMode) Color(0xFFFFCDC6) else Color(0xFF8A2B1E)

    val DestroyInk: Color
        get() = if (isDarkMode) Color(0xFF1E1D1A) else Color(0xFFFCF9F0)

    val SurfaceCard: Color
        get() = if (isDarkMode) Color(0xFF211F1C) else Color(0xFFFCF9F0)

    val LinkInk: Color
        get() = if (isDarkMode) Color(0xFF9CCBFF) else Color(0xFF0B57D0)

    val AccentTint: Color
        get() = if (isDarkMode) Color(0xFFA1D2FA) else Color(0xFF154E7A)

    val AccentBg: Color
        get() = ChosenFill

    val ChecklistActiveTint: Color
        get() = if (isDarkMode) Color(0xFF8CE1B8) else Color(0xFF21573B)

    val CheckboxCheckedFill: Color
        get() = if (isDarkMode) Color(0xFF35A872) else Color(0xFF2E6F4E)

    val SearchHighlightInk: Color
        get() = Color(0xFF1E1D1A)

    val CheckboxTick: Color
        get() = if (isDarkMode) Color(0xFF10201A) else Color.White

    val SheetEdge: Color
        get() = if (isDarkMode) Color(0xFF3D3A35) else Color(0xFFDDD6C3)

    val SheetHandle: Color
        get() = if (isDarkMode) Color(0xFF6E685D) else Color(0xFFBDB6A2)

    val ChosenFill: Color
        get() = if (isDarkMode) Color(0xFF1C4C72) else Color(0xFFD6E8FA)

    val Scrim: Color
        get() = if (isDarkMode) Color.Black.copy(alpha = 0.55f) else PrimaryInk.copy(alpha = 0.4f)

    val SearchHighlightBg: Color
        get() = if (isDarkMode) Color(0xFFFFE066) else Color(0xAAFFE066)

    const val DefaultColorHex = "#CBE1F5"

    val PastelSwatches: List<PastelSwatch> = listOf(
        PastelSwatch(R.string.color_sky_blue, DefaultColorHex, light = Color(0xFFC6DFF7), dark = Color(0xFF144366)),
        PastelSwatch(R.string.color_yellow, "#F6F2B8", light = Color(0xFFF7F0A8), dark = Color(0xFF544300)),
        PastelSwatch(R.string.color_pink, "#F5C6D6", light = Color(0xFFF6C1D3), dark = Color(0xFF622440)),
        PastelSwatch(R.string.color_mint, "#C8E6CE", light = Color(0xFFC3E7CA), dark = Color(0xFF034933)),
        PastelSwatch(R.string.color_peach, "#F8DEC0", light = Color(0xFFF9D9B6), dark = Color(0xFF673112)),
        PastelSwatch(R.string.color_lavender, "#DFC2E6", light = Color(0xFFDEC0E8), dark = Color(0xFF462C60))
    )

    val PastelSkyBlue: Color
        get() = PastelSwatches[0].color
    val PastelMintGreen: Color
        get() = PastelSwatches[3].color
    val PastelPeach: Color
        get() = PastelSwatches[4].color
    val PastelLavender: Color
        get() = PastelSwatches[5].color

    fun colorFromHex(hex: String, isDark: Boolean = isDarkMode): Color {
        val swatch = PastelSwatches.firstOrNull { it.isMeantBy(hex) }
        if (swatch != null) return if (isDark) swatch.dark else swatch.light
        return runCatching { Color(hex.toColorInt()) }.getOrElse { colorFromHex(DefaultColorHex, isDark) }
    }

    fun lightColorFromHex(hex: String): Color = colorFromHex(hex, isDark = false)

    fun darkColorFromHex(hex: String): Color = colorFromHex(hex, isDark = true)

    fun edgeOf(noteColor: Color, isDark: Boolean = isDarkMode): Color {
        val swatch = PastelSwatches.firstOrNull { (if (isDark) it.dark else it.light) == noteColor }
        val deeper = if (isDark) swatch?.light ?: Color.White else swatch?.dark ?: PrimaryInk
        return lerp(noteColor, deeper, 0.16f)
    }

    fun isDarkThemeActive(context: Context, mode: ThemeMode = FontStyleStore.getThemeModeSync(context)): Boolean {
        return when (mode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> {
                val nightFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightFlags == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }
}
