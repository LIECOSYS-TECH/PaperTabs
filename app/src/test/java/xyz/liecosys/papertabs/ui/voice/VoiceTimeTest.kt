// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.voice.BARS
import xyz.liecosys.papertabs.data.voice.Playing
import xyz.liecosys.papertabs.data.voice.barsOf
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceTimeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun theWaveKeepsItsWidthWhileTheSecondsPass() {
        val bars = "0123456789".repeat(10)
        var playing by mutableStateOf(Playing("blob", 1L, false, 72_000L, 0L, bars))
        rule.setContent { PaperTabsTheme { VoicePill(playing, null, {}) } }
        val widths = (0..72).map { second ->
            playing = playing.copy(positionMs = second * 1000L)
            rule.waitForIdle()
            rule.onNodeWithContentDescription("Voice note", useUnmergedTree = true).fetchSemanticsNode().size.width
        }
        assertEquals("$widths", 1, widths.toSet().size)
    }

    @Test
    fun theDotStaysOnTheLineOfTheWave() {
        val shape = WaveShape(FloatArray(40) { (it * 7 % 10).toFloat() })
        val line = PathMeasure().apply { setPath(shape.path(400f, 50f, 40f), false) }
        var highest = 0f
        for (step in 0..2_000) {
            val on = line.getPosition(line.length * step / 2_000f)
            val y = 50f + shape.yAt(on.x / 400f) * 40f
            assertEquals("${on.x}", on.y, y, 1f)
            highest = maxOf(highest, abs(y - 50f))
        }
        assertTrue("$highest", highest > 35f)
    }

    @Test
    fun theDotRidesTheWaveOnTheScreen() {
        val bars = barsOf(FloatArray(BARS) { 9_000f + 8_000f * sin(it / 6f) + it * 37 % 11 * 300f })
        var share by mutableFloatStateOf(0f)
        rule.setContent {
            PaperTabsTheme {
                Box(Modifier.background(Color.White).padding(16.dp)) {
                    VoiceWave(bars, share, "Wave", Modifier.width(260.dp).height(36.dp), shown = { share }, onSeek = {})
                }
            }
        }
        val heights = (20..60).map { step ->
            share = step / 100f
            rule.waitForIdle()
            val picture = rule.onNodeWithContentDescription("Wave").captureToImage().asAndroidBitmap()
            if (step == 45) System.getenv("LOOKS")?.let { folder ->
                File(folder, "voice-wave.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            val edge = with(rule.density) { 4.dp.toPx() }
            val x = (edge + (picture.width - 2 * edge) * share).toInt()
            (0 until picture.height).maxBy { y -> (-3..3).sumOf { dy ->
                val at = (y + dy).coerceIn(0, picture.height - 1)
                (-3..3).count { dx -> picture.getPixel(x + dx, at).let { it ushr 24 == 255 && it and 0xFF < 80 } }
            } }
        }
        assertTrue("$heights", heights.max() - heights.min() > 40)
    }
}
