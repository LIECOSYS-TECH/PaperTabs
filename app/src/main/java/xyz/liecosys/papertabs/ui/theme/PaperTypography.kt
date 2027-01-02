// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.StringRes
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import xyz.liecosys.papertabs.R

enum class PaperFontStyle(
    val key: String,
    @param:StringRes val label: Int
) {
    COMIC_NEUE("comic_neue", R.string.font_casual),
    CLEAN_SANS("clean_sans", R.string.font_clean),
    HANDWRITING("handwriting", R.string.font_notebook);

    companion object {
        fun fromKey(key: String?): PaperFontStyle =
            entries.firstOrNull { it.key == key } ?: COMIC_NEUE
    }
}

private class PaperFont(val face: PaperFontStyle, override val weight: FontWeight) :
    AndroidFont(FontLoadingStrategy.Blocking, PaperFontLoader, FontVariation.Settings()) {
    override val style: FontStyle = FontStyle.Normal

    override fun equals(other: Any?): Boolean = other is PaperFont && other.face == face && other.weight == weight

    override fun hashCode(): Int = 31 * face.hashCode() + weight.hashCode()
}

private object PaperFontLoader : AndroidFont.TypefaceLoader {
    override fun loadBlocking(context: Context, font: AndroidFont): Typeface? =
        (font as? PaperFont)?.let { PaperTypefaces.of(context, it.face, it.weight >= FontWeight.Medium) }

    override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? = loadBlocking(context, font)
}

private val families = PaperFontStyle.entries.associateWith { face ->
    FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { PaperFont(face, it) })
}

fun fontFamilyFor(style: PaperFontStyle): FontFamily = families.getValue(style)

private val GrowingLine = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.Both,
    mode = LineHeightStyle.Mode.Minimum
)

fun TextStyle.written(): TextStyle = copy(
    textDirection = TextDirection.Content,
    lineHeightStyle = GrowingLine.copy(trim = LineHeightStyle.Trim.None)
)

fun paperTypographyFor(style: PaperFontStyle): Typography {
    val family = fontFamilyFor(style)
    val scale = PaperTypefaces.scaleOf(style)

    fun text(size: TextUnit, line: TextUnit, isBold: Boolean, color: Color = PaperPalette.PrimaryInk) = TextStyle(
        fontFamily = family,
        fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
        fontSize = size * scale,
        lineHeight = line * scale,
        lineHeightStyle = GrowingLine,
        textDirection = TextDirection.Content,
        color = color
    )

    val title = text(26.sp, 32.sp, isBold = true)
    val heading = text(20.sp, 26.sp, isBold = true)
    val body = text(17.sp, 23.sp, isBold = false, color = Color.Unspecified)
    val list = text(15.sp, 21.sp, isBold = false)
    val small = text(12.5.sp, 16.sp, isBold = false)
    val material = Typography()
    return Typography(
        displayLarge = material.displayLarge.copy(fontFamily = family),
        displayMedium = material.displayMedium.copy(fontFamily = family),
        displaySmall = material.displaySmall.copy(fontFamily = family),
        headlineLarge = title,
        headlineMedium = title,
        headlineSmall = heading,
        titleLarge = heading,
        titleMedium = body.copy(fontWeight = FontWeight.Bold, color = PaperPalette.PrimaryInk),
        titleSmall = list.copy(fontWeight = FontWeight.Bold),
        bodyLarge = body,
        bodyMedium = list,
        bodySmall = small,
        labelLarge = list.copy(fontWeight = FontWeight.Bold, color = Color.Unspecified),
        labelMedium = small.copy(color = PaperPalette.MutedOliveTaupe),
        labelSmall = small.copy(color = PaperPalette.MutedOliveTaupe)
    )
}
