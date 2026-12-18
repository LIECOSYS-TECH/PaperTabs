// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import xyz.liecosys.papertabs.R

enum class PaperFontStyle(
    val key: String,
    val label: String
) {
    COMIC_NEUE("comic_neue", "Casual Hand"),
    CLEAN_SANS("clean_sans", "Clean Sans"),
    HANDWRITING("handwriting", "Notebook");

    companion object {
        fun fromKey(key: String?): PaperFontStyle =
            entries.firstOrNull { it.key == key } ?: COMIC_NEUE
    }
}

val ComicNeueFontFamily = FontFamily(
    Font(R.font.comic_neue_regular, FontWeight.Normal),
    Font(R.font.comic_neue_regular, FontWeight.Medium),
    Font(R.font.comic_neue_bold, FontWeight.SemiBold),
    Font(R.font.comic_neue_bold, FontWeight.Bold)
)

val CleanSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_regular, FontWeight.Medium),
    Font(R.font.plus_jakarta_bold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_bold, FontWeight.Bold)
)

val CaveatFontFamily = FontFamily(
    Font(R.font.caveat_regular, FontWeight.Normal),
    Font(R.font.caveat_regular, FontWeight.Medium),
    Font(R.font.caveat_bold, FontWeight.SemiBold),
    Font(R.font.caveat_bold, FontWeight.Bold)
)

fun fontFamilyFor(style: PaperFontStyle): FontFamily = when (style) {
    PaperFontStyle.COMIC_NEUE -> ComicNeueFontFamily
    PaperFontStyle.CLEAN_SANS -> CleanSansFontFamily
    PaperFontStyle.HANDWRITING -> CaveatFontFamily
}

fun paperTypographyFor(style: PaperFontStyle): Typography {
    val family = fontFamilyFor(style)
    return Typography(
        headlineLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            color = PaperPalette.PrimaryInk
        ),
        headlineMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            color = PaperPalette.PrimaryInk
        ),
        titleLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            color = PaperPalette.PrimaryInk
        ),
        titleMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            color = PaperPalette.PrimaryInk
        ),
        titleSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            color = PaperPalette.PrimaryInk
        ),
        bodyLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 22.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            color = PaperPalette.PrimaryInk
        ),
        bodySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = PaperPalette.PrimaryInk
        ),
        labelLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 18.sp
        ),
        labelMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            color = PaperPalette.MutedOliveTaupe
        ),
        labelSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = PaperPalette.MutedOliveTaupe
        )
    )
}
