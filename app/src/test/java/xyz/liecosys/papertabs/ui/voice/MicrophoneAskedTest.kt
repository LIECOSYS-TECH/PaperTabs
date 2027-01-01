package xyz.liecosys.papertabs.ui.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class MicrophoneAskedTest {
    private fun isFinal(before: Boolean, after: Boolean, tookMs: Long): Boolean = MicrophoneAsked().run {
        start(before)
        ShadowSystemClock.advanceBy(Duration.ofMillis(tookMs))
        isFinal(after)
    }

    @Test
    fun onlyTheLastNoLeadsToTheSettings() {
        assertFalse("the first no", isFinal(before = false, after = true, tookMs = 3_000))
        assertTrue("the second no", isFinal(before = true, after = false, tookMs = 3_000))
        assertTrue("no question any more", isFinal(before = false, after = false, tookMs = 120))
        assertFalse("the question was swiped away", isFinal(before = false, after = false, tookMs = 3_000))
    }
}
