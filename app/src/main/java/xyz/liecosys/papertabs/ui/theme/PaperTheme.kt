// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import android.os.Build
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.ui.components.LocalReducedMotion
import xyz.liecosys.papertabs.ui.components.observeReducedMotion

private val PaperShapes = Shapes(
    extraSmall = RoundedCornerShape(PaperTokens.CornerSmall),
    small = RoundedCornerShape(PaperTokens.CornerMedium),
    medium = RoundedCornerShape(PaperTokens.CornerMedium),
    large = RoundedCornerShape(PaperTokens.CornerLarge),
    extraLarge = RoundedCornerShape(PaperTokens.CornerLarge)
)

internal val LocalWritingScale = staticCompositionLocalOf { 1f }

@Composable
fun PaperTabsTheme(
    fontStyle: PaperFontStyle = PaperFontStyle.COMIC_NEUE,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    PaperPalette.isDarkMode = useDark
    SideEffect {
        PaperPalette.isDarkMode = useDark
    }

    val colorScheme = if (useDark) DarkPaperColorScheme else LightPaperColorScheme
    val typography = remember(fontStyle, useDark) { paperTypographyFor(fontStyle) }
    val view = LocalView.current
    SideEffect { if (Build.VERSION.SDK_INT >= 34) view.rootView.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES) }
    CompositionLocalProvider(
        LocalWritingScale provides PaperTypefaces.scaleOf(fontStyle),
        LocalReducedMotion provides observeReducedMotion()
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = PaperShapes,
            content = content
        )
    }
}
