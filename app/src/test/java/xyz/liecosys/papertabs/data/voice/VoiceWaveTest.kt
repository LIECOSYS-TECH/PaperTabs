// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.FakeVoiceMachine
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoiceWaveTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val store get() = app.repository.pictures
    private lateinit var machine: FakeVoiceMachine

    companion object {
        private const val SONG = 4_300

        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()

        private fun part(frame: Int) = (0.5 - 0.5 * sin(2 * PI * 3 * frame / SONG))
        private fun song(frame: Int) = if (frame % 43 == 0) 24_000 else (9_500 + 8_000 * part(frame)).toInt()
    }

    @Before
    fun setUp() {
        waitForVault(app)
        machine = FakeVoiceMachine.install()
        machine.fileFrames = SONG
        machine.fileLoudness = ::song
    }

    @After
    fun forget() {
        VoiceWaves.forget()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun attached() = Picture.read(offMain { VoiceImport.read(app, store, Uri.parse("content://media/song"), 64_000) })!!

    private fun assertLikeTheSong(bars: String) {
        val levels = levelsOf(bars)
        assertEquals(BARS, levels.size)
        assertTrue(bars, levels.max() - levels.min() >= 7f)
        levels.forEachIndexed { bar, level ->
            val wanted = part(((bar + 0.5) * SONG / BARS).toInt())
            assertTrue("$bar $level $wanted $bars", abs(level / 9f - wanted) < 0.25)
        }
    }

    @Test
    fun anAttachedLoudSongShowsItsQuietAndLoudParts() = assertLikeTheSong(attached().voice!!.bars)

    @Test
    fun anOlderFlatWaveIsMeasuredAgainFromTheSound() {
        val song = attached()
        val old = song.copy(voice = song.voice!!.copy(bars = "9".repeat(64)))
        assertEquals("9".repeat(64), VoiceWaves.barsOf(old.blob, old.voice!!.bars))
        val wanted = ArrayList<Int>()
        for (bar in 0 until BARS) {
            for (frame in 0..SONG) if (frame.toLong() * BARS / SONG == bar.toLong() && frame - bar * SONG / BARS <= 24) wanted += frame
        }
        machine.voiceLoudness = { song(wanted[it.coerceAtMost(wanted.lastIndex)]) }
        offMain { VoiceWaves.measure(store, old) }
        assertLikeTheSong(VoiceWaves.barsOf(old.blob, old.voice.bars))
        VoiceWaves.forget()
        assertEquals("9".repeat(64), VoiceWaves.barsOf(old.blob, old.voice.bars))
    }

    @Test
    fun silenceStaysFlatAndAnEvenToneIsNotBlownUp() {
        val quiet = Loudness().apply { repeat(500) { add(it % 7 * 1f) } }
        assertTrue(quiet.bars(), quiet.bars().all { it == '0' })
        val tone = Loudness().apply { repeat(500) { add(5_000f + it % 50) } }
        assertTrue(tone.bars(), tone.bars().all { it >= '8' })
    }

    @Test
    fun aRecordingContinuedFromAnOlderOneIsStillMeasuredAgain() {
        assertTrue(isOldWave(joinedBars("5".repeat(64), 1_000L, "7".repeat(BARS), 1_000L)))
        val joined = joinedBars("2".repeat(BARS), 3_000L, "7".repeat(BARS), 1_000L)
        assertEquals("2".repeat(72) + "7".repeat(24), joined)
    }
}
