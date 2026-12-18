// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette

object BrandColors {
    private val LieDay = Color(0xFF0004BC)
    private val LieNight = Color(0xFF3535F6)
    private val CoDay = Color(0xFFB815B5)
    private val CoNight = Color(0xFFB41AB1)
    private val SysDay = Color(0xFFCA0000)
    private val SysNight = Color(0xFFFF0000)

    fun lie(night: Boolean) = if (night) LieNight else LieDay
    fun co(night: Boolean) = if (night) CoNight else CoDay
    fun sys(night: Boolean) = if (night) SysNight else SysDay
}

private const val BRAND_WORD = "LIECOSYS"

fun brandText(text: String, night: Boolean): AnnotatedString = buildAnnotatedString {
    var from = 0
    var hit = text.indexOf(BRAND_WORD)
    while (hit >= 0) {
        append(text.substring(from, hit))
        withStyle(SpanStyle(color = BrandColors.lie(night))) { append("LIE") }
        withStyle(SpanStyle(color = BrandColors.co(night))) { append("CO") }
        withStyle(SpanStyle(color = BrandColors.sys(night))) { append("SYS") }
        from = hit + BRAND_WORD.length
        hit = text.indexOf(BRAND_WORD, from)
    }
    append(text.substring(from))
}

@Composable
fun rememberNightTheme(): Boolean {
    val context = LocalContext.current
    val mode by FontStyleStore.themeMode.collectAsStateWithLifecycle()
    return remember(mode, context) { PaperPalette.isDarkThemeActive(context, mode) }
}

@Composable
fun BrandText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    color: Color = PaperPalette.PrimaryInk
) {
    val night = rememberNightTheme()
    Text(
        text = remember(text, night) { brandText(text, night) },
        modifier = modifier,
        style = style,
        color = color
    )
}
