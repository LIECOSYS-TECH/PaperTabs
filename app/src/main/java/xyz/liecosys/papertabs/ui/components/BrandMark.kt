// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.theme.LocalWritingScale
import xyz.liecosys.papertabs.ui.theme.PaperPalette

object BrandColors {
    private val LieDay = Color(0xFF0004BC)
    private val LieNight = Color(0xFF4D4DF7)
    private val CoDay = Color(0xFFB815B5)
    private val CoNight = Color(0xFFBD35BA)
    private val SysDay = Color(0xFFCA0000)
    private val SysNight = Color(0xFFFF1F1F)

    fun lie(night: Boolean) = if (night) LieNight else LieDay
    fun co(night: Boolean) = if (night) CoNight else CoDay
    fun sys(night: Boolean) = if (night) SysNight else SysDay
}

private const val BRAND_WORD = "LIECOSYS"

private val WordmarkFamily = FontFamily(Font(R.font.liecosys_wordmark_bold, FontWeight.Bold))

@Volatile private var wordmarkTypeface: Typeface? = null

private fun wordmark(context: Context): Typeface =
    wordmarkTypeface ?: context.resources.getFont(R.font.liecosys_wordmark_bold).also { wordmarkTypeface = it }

internal data class BrandPart(val start: Int, val end: Int, val color: Color)

internal fun hasBrand(text: CharSequence): Boolean = text.indexOf(BRAND_WORD) >= 0

internal fun brandParts(text: CharSequence, night: Boolean): List<BrandPart> = buildList {
    var hit = text.indexOf(BRAND_WORD)
    while (hit >= 0) {
        add(BrandPart(hit, hit + 3, BrandColors.lie(night)))
        add(BrandPart(hit + 3, hit + 5, BrandColors.co(night)))
        add(BrandPart(hit + 5, hit + 8, BrandColors.sys(night)))
        hit = text.indexOf(BRAND_WORD, hit + BRAND_WORD.length)
    }
}

internal fun AnnotatedString.branded(night: Boolean, writingScale: Float): AnnotatedString {
    if (!hasBrand(text)) return this
    val plain = this
    return buildAnnotatedString {
        append(plain.text)
        plain.paragraphStyles.forEach { addStyle(it.item, it.start, it.end) }
        brandParts(plain.text, night).forEach {
            addStyle(
                SpanStyle(
                    color = it.color,
                    fontFamily = WordmarkFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (writingScale == 1f) TextUnit.Unspecified else (1f / writingScale).em
                ),
                it.start,
                it.end
            )
        }
        plain.spanStyles.forEach { addStyle(it.item, it.start, it.end) }
    }
}

internal fun isNight(context: Context): Boolean = context.resources.configuration.isNightModeActive

internal fun brandColored(text: CharSequence, night: Boolean): CharSequence {
    if (!hasBrand(text)) return text
    return SpannableString(text).apply {
        brandParts(text, night).forEach { setSpan(ForegroundColorSpan(it.color.toArgb()), it.start, it.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }
}

internal fun brandDrawn(context: Context, text: String, night: Boolean, writingScale: Float): CharSequence {
    if (!hasBrand(text)) return text
    return (brandColored(text, night) as SpannableString).apply {
        brandParts(text, night).forEach {
            setSpan(TypefaceSpan(wordmark(context)), it.start, it.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (writingScale != 1f) setSpan(RelativeSizeSpan(1f / writingScale), it.start, it.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}

private data class BrandTyping(val night: Boolean, val writingScale: Float) : VisualTransformation {
    override fun filter(text: AnnotatedString) = TransformedText(text.branded(night, writingScale), OffsetMapping.Identity)
}

@Composable
internal fun brandTyping(): VisualTransformation {
    val night = PaperPalette.isDarkMode
    val scale = LocalWritingScale.current
    return remember(night, scale) { BrandTyping(night, scale) }
}

@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current
) = Text(
    AnnotatedString(text), modifier, color, fontSize, fontStyle, fontWeight, textDecoration,
    textAlign, lineHeight, overflow, softWrap, maxLines, onTextLayout, style
)

@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current
) {
    val night = PaperPalette.isDarkMode
    val scale = LocalWritingScale.current
    androidx.compose.material3.Text(
        text = remember(text, night, scale) { text.branded(night, scale) },
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        onTextLayout = onTextLayout,
        style = style
    )
}
