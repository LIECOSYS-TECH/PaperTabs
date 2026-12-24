package xyz.liecosys.papertabs.ui.editor

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TimerTest {
    private val karachi = ZoneId.of("Asia/Karachi")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(karachi).toInstant().toEpochMilli()

    @Test
    fun aWarningThatDoesNotFitIsReplacedByTheLongestThatDoes() {
        val minute = 60_000L
        assertEquals(1, fittingWarning(15, minute))
        assertFalse(warningFits(1, minute))
        assertEquals(1, fittingWarning(15, 2 * minute))
        assertEquals(5, fittingWarning(15, 15 * minute))
        assertEquals(15, fittingWarning(60, 60 * minute))
        assertEquals(15, fittingWarning(15, 60 * minute))
        assertFalse(warningFits(1440, 1440 * minute))
    }

    @Test
    fun theUsualWarningGrowsWithTheTimeLeft() {
        val minute = 60_000L
        val expected = mapOf(1L to 1, 2L to 1, 10L to 1, 15L to 5, 60L to 15, 24 * 60L to 60, 7 * 24 * 60L to 1440)
        expected.forEach { (minutes, warning) -> assertEquals("$minutes", warning, usualWarning(minutes * minute)) }
    }

    @Test
    fun thePickerStartsOnTheRightDay() {
        val night = startingMoment(null, at("2026-12-24T01:00:00"), karachi)
        assertEquals("2026-12-24T02:00", night.toString())
        val late = startingMoment(null, at("2026-12-24T23:20:00"), karachi)
        assertEquals("2026-12-25T00:00", late.toString())
        assertEquals("2026-12-30T06:07", startingMoment(at("2026-12-30T06:07:00"), at("2026-12-24T01:00:00"), karachi).toString())
    }

    @Test
    fun thePickedDateAndTimeAreLocal() {
        listOf("2026-12-24T00:01:00", "2026-12-24T04:59:00", "2026-12-24T23:59:00").forEach {
            val moment = LocalDateTime.parse(it)
            assertEquals(at(it), pickedMoment(pickerDate(moment), moment.hour, moment.minute, karachi))
        }
    }
}
