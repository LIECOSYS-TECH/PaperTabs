// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import android.R.attr.windowSplashScreenAnimatedIcon
import android.R.attr.windowSplashScreenBackground
import android.app.Application
import android.util.TypedValue
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.data.settings.AppIconColor
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SplashTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @After
    fun reset() {
        PaperPalette.isDarkMode = false
    }

    private fun value(theme: Int, attribute: Int) = TypedValue().also {
        app.resources.newTheme().apply { applyStyle(theme, true) }.resolveAttribute(attribute, it, true)
    }

    @Test
    fun everyIconColourHasItsOwnSplash() {
        ThemeMode.entries.forEach { mode ->
            val icons = AppIconColor.entries.map { value(splashThemeOf(it, mode), windowSplashScreenAnimatedIcon).resourceId }
            assertEquals(AppIconColor.entries.size, icons.filter { it != 0 }.toSet().size)
        }
    }

    @Test
    fun theSplashHasTheColourOfTheBoard() {
        listOf("notnight" to false, "night" to true).forEach { (phone, isDark) ->
            RuntimeEnvironment.setQualifiers("+$phone")
            ThemeMode.entries.forEach { mode ->
                PaperPalette.isDarkMode = if (mode == ThemeMode.SYSTEM) isDark else mode == ThemeMode.DARK
                AppIconColor.entries.forEach { color ->
                    val paper = value(splashThemeOf(color, mode), windowSplashScreenBackground).data
                    assertEquals("$phone $mode $color", PaperPalette.BoardCanvas.toArgb(), paper)
                }
            }
        }
    }
}
