package xyz.liecosys.papertabs.reminder

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepeatRuleTest {
    private val karachi = ZoneId.of("Asia/Karachi")
    private val london = ZoneId.of("Europe/London")

    private fun dates(first: String, repeat: String, count: Int, zone: ZoneId = karachi): List<String> {
        val start = LocalDateTime.parse(first)
        var after = start.toMillis(zone) - 1
        return List(count) {
            after = RepeatRule.next(start, repeat, zone, after)!!
            localTime(after, zone).toString()
        }
    }

    @Test
    fun aSkippedHourDoesNotMoveTheReminderForGood() {
        assertEquals(
            listOf("2027-03-27T01:30", "2027-03-28T02:30", "2027-03-29T01:30"),
            dates("2027-03-27T01:30:00", RepeatRule.DAILY, 3, london)
        )
    }

    @Test
    fun monthlyOnThe31stUsesTheLastDayAndComesBack() {
        assertEquals(
            listOf("2027-01-31T09:00", "2027-02-28T09:00", "2027-03-31T09:00", "2027-04-30T09:00"),
            dates("2027-01-31T09:00:00", RepeatRule.MONTHLY, 4)
        )
        assertEquals(
            listOf("2028-02-29T09:00", "2029-02-28T09:00", "2030-02-28T09:00", "2031-02-28T09:00", "2032-02-29T09:00"),
            dates("2028-02-29T09:00:00", RepeatRule.YEARLY, 5)
        )
    }

    @Test
    fun everyEightHoursGoesOverTheDay() {
        assertEquals(
            listOf("2026-12-24T18:00", "2026-12-25T02:00", "2026-12-25T10:00", "2026-12-25T18:00"),
            dates("2026-12-24T18:00:00", "EVERY:8:HOURS", 4)
        )
        assertEquals(listOf("2026-12-24T18:00", "2026-12-27T18:00"), dates("2026-12-24T18:00:00", "EVERY:3:DAYS", 2))
        assertEquals(listOf("2026-12-24T18:00", "2027-01-07T18:00"), dates("2026-12-24T18:00:00", "EVERY:2:WEEKS", 2))
    }

    @Test
    fun weekdaysSetOnAWeekendStartOnMonday() {
        val saturday = LocalDateTime.parse("2026-12-26T09:00:00")
        val plan = ReminderPlan.of(saturday.toMillis(karachi), RepeatRule.WEEKDAYS, karachi, saturday.minusDays(1).toMillis(karachi))
        assertEquals("2026-12-28T09:00", localTime(plan.at, karachi).toString())
        assertEquals(
            listOf("2026-12-31T09:00", "2027-01-01T09:00", "2027-01-04T09:00"),
            dates("2026-12-31T09:00:00", RepeatRule.WEEKDAYS, 3)
        )
    }

    @Test
    fun aRepeatThatWasMissedForYearsFindsItsNextDate() {
        val first = LocalDateTime.parse("2020-01-31T09:00:00")
        val now = LocalDateTime.parse("2026-12-24T12:00:00").toMillis(karachi)
        fun next(repeat: String) = localTime(RepeatRule.next(first, repeat, karachi, now)!!, karachi).toString()
        assertEquals("2026-12-25T09:00", next(RepeatRule.DAILY))
        assertEquals("2026-12-25T09:00", next(RepeatRule.WEEKLY))
        assertEquals("2026-12-31T09:00", next(RepeatRule.MONTHLY))
        assertEquals("2027-01-31T09:00", next(RepeatRule.YEARLY))
    }

    @Test
    fun unknownWordsMeanNoRepeat() {
        listOf("", "daily", "EVERY", "EVERY:0:DAYS", "EVERY:1000:DAYS", "EVERY:x:DAYS", "EVERY:2:YEARS", "HOURLY").forEach {
            assertNull(it, RepeatRule.known(it))
            assertNull(it, RepeatRule.next(LocalDateTime.parse("2026-12-24T09:00:00"), it, karachi, 0))
        }
        assertEquals("EVERY:8:HOURS", RepeatRule.known("EVERY:8:HOURS"))
    }
}
