// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IntroLookTest {
    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        val folder = System.getenv("LOOKS") ?: return
        File(folder, "intro-$name.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun walk(name: String, theme: ThemeMode, fontScale: Float = 1f, moments: List<Int> = listOf(7_000)) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            PaperTabsTheme(themeMode = theme) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    PaperSheetProvider(pill = true) { IntroPages(isFirst = true, onRestore = {}) }
                }
            }
        }
        repeat(7) { page ->
            moments.forEach { moment ->
                rule.mainClock.advanceTimeBy(moment.toLong())
                save("$name-$page-$moment")
            }
            if (page < 6) {
                rule.onNodeWithText("Next").performClick()
                rule.mainClock.advanceTimeBy(600)
            }
        }
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("Every month").performScrollTo().assertExists()
        rule.onNodeWithText("Start writing").assertExists()
    }

    @Test
    fun everyPageInTheLight() = walk("light", ThemeMode.LIGHT, moments = listOf(400, 800, 900, 1_000, 3_500))

    @Test
    fun everyPageInTheDark() = walk("dark", ThemeMode.DARK)

    @Test
    fun everyPageWithHugeText() = walk("huge", ThemeMode.LIGHT, fontScale = 2f)

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi")
    fun everyPageOnItsSide() = walk("wide", ThemeMode.LIGHT)
}
