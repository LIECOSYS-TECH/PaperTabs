// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import androidx.annotation.FontRes
import java.util.concurrent.ConcurrentHashMap
import xyz.liecosys.papertabs.R

object PaperTypefaces {
    private val built = ConcurrentHashMap<String, Typeface>()

    fun scaleOf(style: PaperFontStyle): Float = if (style == PaperFontStyle.HANDWRITING) 1.25f else 1f

    fun of(context: Context, style: PaperFontStyle, isBold: Boolean): Typeface =
        built.getOrPut("${style.key}:$isBold") { build(context.resources, style, isBold) }

    private fun build(resources: Resources, style: PaperFontStyle, isBold: Boolean): Typeface {
        val own = when (style) {
            PaperFontStyle.COMIC_NEUE -> if (isBold) R.font.comic_neue_bold else R.font.comic_neue_regular
            PaperFontStyle.CLEAN_SANS -> if (isBold) R.font.plus_jakarta_bold else R.font.plus_jakarta_regular
            PaperFontStyle.HANDWRITING -> if (isBold) R.font.caveat_bold else R.font.caveat_regular
        }
        val signs = if (isBold) R.font.plus_jakarta_bold else R.font.plus_jakarta_regular
        val arabic = if (isBold) R.font.noto_naskh_arabic_bold else R.font.noto_naskh_arabic_regular
        val weight = if (isBold) FontStyle.FONT_WEIGHT_BOLD else FontStyle.FONT_WEIGHT_NORMAL
        val fonts = Typeface.CustomFallbackBuilder(family(resources, own, weight))
        listOf(signs, arabic).filter { it != own }.forEach { fonts.addCustomFallback(family(resources, it, weight)) }
        return fonts
            .setSystemFallback("sans-serif")
            .setStyle(FontStyle(weight, FontStyle.FONT_SLANT_UPRIGHT))
            .build()
    }

    private fun family(resources: Resources, @FontRes font: Int, weight: Int): FontFamily =
        FontFamily.Builder(Font.Builder(resources, font).setWeight(weight).build()).build()
}
