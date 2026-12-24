package xyz.liecosys.papertabs.reminder

import android.app.AlarmManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class DestructWarningTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun alarms(secondsLeft: Int, warning: Int?, late: Boolean = true): Int {
        val at = System.currentTimeMillis() + secondsLeft * 1_000L
        NoteReminderScheduler.scheduleDestruct(app, 7, at, warning, warnNowIfLate = late)
        return shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.size
    }

    @Test
    fun aWarningThatIsOnAlwaysComes() {
        assertEquals(2, alarms(600, 1))
        assertEquals(2, alarms(30, 1))
    }

    @Test
    fun noWarningWhenItIsOffAndNoSecondOneAfterARestart() {
        assertEquals(1, alarms(600, null))
        assertEquals(1, alarms(30, 1, late = false))
    }
}
