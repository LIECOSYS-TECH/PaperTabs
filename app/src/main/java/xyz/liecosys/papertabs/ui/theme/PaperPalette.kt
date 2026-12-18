// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

data class PastelSwatch(
    val name: String,
    val hex: String,
    val color: Color
)

object PaperPalette {
    var isDarkMode by mutableStateOf(false)

    val BoardCanvas: Color
        get() = if (isDarkMode) Color(0xFF191714) else Color(0xFFF5F1E4)

    val PrimaryInk: Color
        get() = if (isDarkMode) Color(0xFFF4F0E6) else Color(0xFF1E1D1A)

    val MutedOliveTaupe: Color
        get() = if (isDarkMode) Color(0xFFCDC6B8) else Color(0xFF575346)

    val TitlePlaceholderInk: Color
        get() = if (isDarkMode) Color(0xFFABA495) else Color(0xFF666252)

    val EmptyNoteInk: Color
        get() = if (isDarkMode) Color(0xFFB6AFA1) else Color(0xFF5D594B)

    val CheckedTextInk: Color
        get() = if (isDarkMode) Color(0xFFA8A194) else Color(0xFF5C584A)

    val TapeFill: Color
        get() = if (isDarkMode) Color(0x52FFFDF6) else Color(0x78FFFDF6)

    val TapeBorder: Color
        get() = if (isDarkMode) Color(0x45FFFFFF) else Color(0x365A5038)

    val LineBoxFill: Color
        get() = if (isDarkMode) Color(0x24FFFFFF) else Color(0x80FFFFFF)

    val SwatchBorder: Color
        get() = if (isDarkMode) Color(0x42FFFFFF) else Color(0x331E1D1A)

    val CardBorder: Color
        get() = if (isDarkMode) Color(0x2BFFFFFF) else Color(0x181E1D1A)

    val FabBackground: Color
        get() = if (isDarkMode) Color(0xFF144366) else Color(0xFFC6DFF7)

    val FabBorder: Color
        get() = if (isDarkMode) Color(0x38FFFFFF) else Color(0x261E1D1A)

    val DeleteIconTint: Color
        get() = if (isDarkMode) Color(0xFFFF7A70) else Color(0xFFB84A39)

    val DeleteIconBg: Color
        get() = if (isDarkMode) Color(0x33FF7A70) else Color(0x14B84A39)

    val SurfaceCard: Color
        get() = if (isDarkMode) Color(0xFF211F1C) else Color(0xFFFCF9F0)

    val AccentTint: Color
        get() = if (isDarkMode) Color(0xFF6DB8F5) else Color(0xFF1B5E91)

    val AccentBg: Color
        get() = if (isDarkMode) Color(0x2E6DB8F5) else Color(0x221B5E91)

    val ChecklistActiveTint: Color
        get() = if (isDarkMode) Color(0xFF62D39D) else Color(0xFF235C3F)

    val ChecklistActiveBg: Color
        get() = if (isDarkMode) Color(0x2E62D39D) else Color(0x1A2E6F4E)

    val CheckboxCheckedFill: Color
        get() = if (isDarkMode) Color(0xFF35A872) else Color(0xFF2E6F4E)

    val SearchHighlightBg: Color
        get() = if (isDarkMode) Color(0x77F5EA92) else Color(0xAAFFE066)

    const val DefaultColorHex = "#CBE1F5"

    val PastelYellow: Color
        get() = if (isDarkMode) Color(0xFF544300) else Color(0xFFF7F0A8)
    val PastelPink: Color
        get() = if (isDarkMode) Color(0xFF622440) else Color(0xFFF6C1D3)
    val PastelSkyBlue: Color
        get() = if (isDarkMode) Color(0xFF144366) else Color(0xFFC6DFF7)
    val PastelMintGreen: Color
        get() = if (isDarkMode) Color(0xFF034933) else Color(0xFFC3E7CA)
    val PastelPeach: Color
        get() = if (isDarkMode) Color(0xFF673112) else Color(0xFFF9D9B6)
    val PastelLavender: Color
        get() = if (isDarkMode) Color(0xFF462C60) else Color(0xFFDEC0E8)

    val PastelSwatches: List<PastelSwatch>
        get() = listOf(
            PastelSwatch(name = "Sky Blue", hex = "#CBE1F5", color = PastelSkyBlue),
            PastelSwatch(name = "Yellow", hex = "#F6F2B8", color = PastelYellow),
            PastelSwatch(name = "Pink", hex = "#F5C6D6", color = PastelPink),
            PastelSwatch(name = "Mint Green", hex = "#C8E6CE", color = PastelMintGreen),
            PastelSwatch(name = "Peach", hex = "#F8DEC0", color = PastelPeach),
            PastelSwatch(name = "Lavender", hex = "#DFC2E6", color = PastelLavender)
        )

    fun colorFromHex(hex: String): Color {
        return PastelSwatches.firstOrNull { it.hex.equals(hex, ignoreCase = true) }?.color
            ?: runCatching { Color(android.graphics.Color.parseColor(hex)) }
                .getOrDefault(PastelSkyBlue)
    }

    fun lightColorFromHex(hex: String): Color = when (hex.uppercase()) {
        "#F6F2B8" -> Color(0xFFF7F0A8)
        "#F5C6D6" -> Color(0xFFF6C1D3)
        "#C8E6CE" -> Color(0xFFC3E7CA)
        "#F8DEC0" -> Color(0xFFF9D9B6)
        "#DFC2E6" -> Color(0xFFDEC0E8)
        else -> Color(0xFFC6DFF7)
    }

    fun darkColorFromHex(hex: String): Color = when (hex.uppercase()) {
        "#F6F2B8" -> Color(0xFF544300)
        "#F5C6D6" -> Color(0xFF622440)
        "#C8E6CE" -> Color(0xFF034933)
        "#F8DEC0" -> Color(0xFF673112)
        "#DFC2E6" -> Color(0xFF462C60)
        else -> Color(0xFF144366)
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
