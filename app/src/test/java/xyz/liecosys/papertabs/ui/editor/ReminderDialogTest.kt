package xyz.liecosys.papertabs.ui.editor

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.reminder.RepeatRule
import xyz.liecosys.papertabs.reminder.toMillis
import xyz.liecosys.papertabs.ui.components.LocalPaperSheets
import xyz.liecosys.papertabs.ui.components.PaperSheetList
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReminderDialogTest {
    @get:Rule
    val rule = createComposeRule()

    private val set = mutableListOf<ReminderPlan>()
    private val zone = ZoneId.systemDefault()

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { PaperTabsTheme { PaperSheetProvider { content() } } }
        settle()
    }

    private fun showFor(current: ReminderPlan?, snoozeUntil: Long? = null) = show {
        ReminderDialog(current, snoozeUntil, onSet = { set += it }, onClear = {}, onCancelSnooze = {}, onDismiss = {})
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        settle()
    }

    @Test
    fun theRepeatAloneCanBeChanged() {
        val at = LocalDateTime.now(zone).plusDays(2).withHour(8).toMillis(zone)
        showFor(ReminderPlan.of(at, RepeatRule.DAILY))
        tap("Save")
        assertTrue(set.isEmpty())
        tap("Weekly")
        rule.onNode(hasText("Weekly on", substring = true)).assertExists()
        tap("Save")
        assertEquals(RepeatRule.WEEKLY, set.single().repeat)
        assertEquals(at, set.single().at)
    }

    @Test
    fun aCustomRepeatNeedsANumber() {
        showFor(null, snoozeUntil = System.currentTimeMillis() + 60_000)
        rule.onNodeWithText("Cancel snooze").assertExists()
        tap("Custom…")
        rule.onNode(hasSetTextAction()).performTextReplacement("")
        settle()
        tap("In 1 hour")
        assertTrue(set.isEmpty())
        rule.onNode(hasSetTextAction()).performTextReplacement("8")
        settle()
        tap("hours")
        tap("In 1 hour")
        assertEquals("EVERY:8:HOURS", set.single().repeat)
        assertTrue(set.single().at - System.currentTimeMillis() in 59 * 60_000L..61 * 60_000L)
    }

    @Test
    fun dateAndTimeAreOneSheetAndBackLeadsToTheDate() {
        var picked: Long? = null
        var isGone = false
        lateinit var back: OnBackPressedDispatcher
        var sheets: PaperSheetList? = null
        show {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            sheets = LocalPaperSheets.current
            MomentPicker(System.currentTimeMillis() + 172_800_000L, "Use", { picked = it }, { isGone = true })
        }
        val sheet = checkNotNull(sheets).entries.single()
        tap("Next")
        rule.onNodeWithText("Pick a time").assertExists()
        assertSame(sheet, checkNotNull(sheets).entries.single())
        rule.runOnIdle { back.onBackPressed() }
        settle()
        rule.onNodeWithText("Pick a time").assertDoesNotExist()
        rule.onNodeWithText("Next").assertExists()
        assertFalse(isGone)
        tap("Next")
        tap("Use")
        assertTrue(checkNotNull(picked) > System.currentTimeMillis())
    }

    @Test
    fun theUsualTimesFollowTheClock() {
        fun at(text: String) = LocalDateTime.parse(text)
        assertEquals(at("2026-12-24T09:00:00"), nextMorning(at("2026-12-24T00:30:00")))
        assertEquals(at("2026-12-25T09:00:00"), nextMorning(at("2026-12-24T05:00:00")))
        assertEquals(at("2026-12-24T18:00:00"), nextEvening(at("2026-12-24T17:00:00")))
        assertEquals(at("2026-12-25T18:00:00"), nextEvening(at("2026-12-24T17:58:00")))
        assertEquals(DayOfWeek.THURSDAY, nextEvening(at("2026-12-24T17:00:00")).dayOfWeek)
    }

    @Test
    fun theUsualTimesStayAndKeepTheRepeat() {
        val at = LocalDateTime.now(zone).plusDays(2).withHour(8).toMillis(zone)
        showFor(ReminderPlan.of(at, RepeatRule.DAILY))
        rule.onNodeWithText("Pick date and time").assertDoesNotExist()
        tap("In 1 hour")
        assertEquals(RepeatRule.DAILY, set.single().repeat)
        assertTrue(set.single().at - System.currentTimeMillis() in 59 * 60_000L..61 * 60_000L)
    }
}
