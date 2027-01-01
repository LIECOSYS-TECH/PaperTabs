package xyz.liecosys.papertabs.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.OwnIntents
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.duplicateNote
import xyz.liecosys.papertabs.data.repository.emptyTrash
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.repository.restoreFromTrash
import xyz.liecosys.papertabs.data.repository.setDestruct
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.ReminderGroup
import xyz.liecosys.papertabs.ui.board.groupReminders
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.trash.TrashLeaves
import xyz.liecosys.papertabs.ui.trash.trashLeaves

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemindersTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val repo get() = app.repository
    private val dao get() = app.database.noteDao()
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private val zoneBefore: TimeZone = TimeZone.getDefault()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        waitUntil("first check") { repo.reminders.lastCheck() != null }
    }

    @After
    fun forget() {
        TimeZone.setDefault(zoneBefore)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note() = offMain { repo.createNewNote() }
    private fun row(id: Long) = offMain { dao.getNote(id) }!!
    private fun shown() = manager.activeNotifications.map { it.tag }
    private fun alarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .map { shadowOf(it.operation).savedIntent }
    private fun alarmTimes() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.map { it.triggerAtMs }
    private fun remind(id: Long, at: Long, repeat: String? = null) =
        offMain { repo.setReminderByUser(id, ReminderPlan.of(at, repeat)) }

    private fun makeDue(id: Long, at: Long = System.currentTimeMillis() - MINUTE, repeat: String? = null) = at.also {
        offMain { dao.setReminder(id, at, repeat, localTime(at, ZoneId.systemDefault()).toString(), ZoneId.systemDefault().id) }
    }

    private fun notifications(on: Boolean) = shadowOf(manager).setNotificationsEnabled(on)
    private fun check() = offMain { repo.checkReminders() }

    private fun send(intent: Intent) {
        app.sendBroadcast(intent)
        repeat(20) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun button(id: Long, action: String, time: Long?) =
        Intent(action, Uri.parse("papertabs://note/$id/button"), app, ReminderActionReceiver::class.java)
            .putExtra(ReminderActionReceiver.EXTRA_NOTE_ID, id)
            .apply { time?.let { putExtra(ReminderActionReceiver.EXTRA_TIME, it) } }

    @Test
    fun alarmsAndNoticesOfDifferentNotesNeverMeet() {
        val ids = listOf(1L, 100_001L, 200_001L, 400_001L)
        val made = ids.flatMap {
            listOf(
                NoteReminderScheduler.reminderAlarm(app, it),
                NoteReminderScheduler.snoozeAlarm(app, it),
                NoteReminderScheduler.destructAlarm(app, it, NoteReminderScheduler.ACTION_DESTRUCT_NOW),
                NoteReminderScheduler.destructAlarm(app, it, NoteReminderScheduler.ACTION_DESTRUCT_WARN),
                ReminderAlert.button(app, it, ReminderActionReceiver.ACTION_MARK_DONE, 1),
                ReminderAlert.button(app, it, ReminderActionReceiver.ACTION_SNOOZE_1H, 1)
            )
        }
        assertEquals(made.size, made.toSet().size)
        assertEquals(ids.size, ids.map(ReminderNotices::idFor).toSet().size)
    }

    @Test
    fun aReminderForTheOpenNoteIsSaidInsideTheApp() {
        val open = note()
        val other = note()
        AppLockSession.unlock()
        OpenNote.shown(open)
        try {
            makeDue(open)
            makeDue(other)
            check()
            assertEquals(2, manager.activeNotifications.size)
            val silent = manager.activeNotifications.filter { it.notification.group == "silent" }.map { it.id }
            assertEquals(listOf(ReminderNotices.idFor(open)), silent)
            assertTrue(PaperSonarController.toasts.value.any { it.message == "Reminder for this note" })
        } finally {
            OpenNote.gone(open)
        }
    }

    @Test
    fun aReminderHasTheNoteIconInBlue() {
        makeDue(note())
        check()
        val shown = manager.activeNotifications.single().notification
        assertEquals(R.drawable.ic_notification_note, shown.smallIcon.resId)
        assertEquals(NOTICE_BLUE, shown.color)
    }

    @Test
    fun aShownReminderStaysOverdueAndRingsOnce() {
        val id = note()
        val at = makeDue(id)
        check()
        assertEquals(listOf("reminder"), shown())
        assertEquals(at, row(id).reminderAt)
        assertNotNull(row(id).reminderShownAt)
        assertTrue(row(id).isOverdue())
        manager.cancelAll()
        repeat(3) { check() }
        assertTrue(shown().isEmpty())
        send(button(id, ReminderActionReceiver.ACTION_MARK_DONE, at))
        assertNull(row(id).reminderAt)
    }

    @Test
    fun withNotificationsOffNothingIsLostAndItIsSaidOnce() {
        notifications(false)
        val once = note()
        val daily = note()
        val at = makeDue(once)
        makeDue(daily, repeat = RepeatRule.DAILY)
        check()
        assertTrue(shown().isEmpty())
        assertNull(row(once).reminderShownAt)
        assertEquals(2, offMain { repo.reminders.takeMissed() })
        assertEquals(0, offMain { repo.reminders.takeMissed() })
        assertEquals(at, row(once).reminderAt)
        assertTrue(row(daily).reminderAt!! > System.currentTimeMillis())
        notifications(true)
        check()
        assertTrue(shown().isEmpty())
    }

    @Test
    fun aSwitchedOffCategoryCountsAsOff() {
        assertEquals(NoticeBlock.None, ReminderNotices.blockOf(app, ReminderNotices.REMINDERS))
        manager.createNotificationChannel(NotificationChannel("off", "off", NotificationManager.IMPORTANCE_NONE))
        assertEquals(NoticeBlock.Channel, ReminderNotices.blockOf(app, "off"))
        notifications(false)
        assertEquals(NoticeBlock.App, ReminderNotices.blockOf(app, "off"))
    }

    @Test
    fun aNewReminderEndsTheSnoozeAndItsNotice() {
        val id = note()
        val at = makeDue(id)
        check()
        send(button(id, ReminderActionReceiver.ACTION_SNOOZE_15M, at))
        val until = row(id).snoozeUntil!!
        assertTrue(until - System.currentTimeMillis() in 14 * MINUTE..15 * MINUTE)
        assertTrue(shown().isEmpty())
        assertFalse(row(id).isOverdue())
        assertTrue(alarms().any { it.action == NoteReminderScheduler.ACTION_SNOOZE })
        remind(id, System.currentTimeMillis() + DAY)
        assertNull(row(id).snoozeUntil)
        assertTrue(alarms().none { it.action == NoteReminderScheduler.ACTION_SNOOZE })
        assertNull(row(id).reminderShownAt)
    }

    @Test
    fun oldButtonsDoNotTouchANewReminderOrTimer() {
        val id = note()
        val old = makeDue(id)
        val new = System.currentTimeMillis() + DAY
        remind(id, new)
        send(button(id, ReminderActionReceiver.ACTION_MARK_DONE, old))
        assertEquals(new, row(id).reminderAt)
        send(button(id, ReminderActionReceiver.ACTION_SNOOZE_1H, old))
        assertNull(row(id).snoozeUntil)
        offMain { repo.setDestruct(id, new, null) }
        send(button(id, ReminderActionReceiver.ACTION_KEEP_DESTRUCT, old))
        assertEquals(new, row(id).destructAt)
        send(button(id, ReminderActionReceiver.ACTION_KEEP_DESTRUCT, null))
        assertNull(row(id).destructAt)
    }

    @Test
    fun oldAlarmsDeleteAndAnnounceNothing() {
        val id = note()
        fun destruct() = Intent(NoteReminderScheduler.ACTION_DESTRUCT_NOW, null, app, NoteDestructReceiver::class.java)
            .putExtra(NoteReminderScheduler.EXTRA_DESTRUCT_NOTE_ID, id)
        fun ring(action: String) = Intent(action, null, app, NoteReminderReceiver::class.java)
            .putExtra(NoteReminderScheduler.EXTRA_REMINDER_NOTE_ID, id)
        send(destruct())
        send(ring(NoteReminderScheduler.ACTION_REMINDER))
        send(ring(NoteReminderScheduler.ACTION_SNOOZE))
        offMain { repo.setDestruct(id, System.currentTimeMillis() + HOUR, null) }
        send(destruct())
        row(id)
        assertTrue(shown().isEmpty())
        offMain { dao.setDestruct(id, System.currentTimeMillis() + 5_000, null) }
        send(destruct())
        assertNull(offMain { dao.getNote(id) })
    }

    @Test
    fun emptyingTrashTakesTheAlarmsAlong() {
        val id = note()
        offMain {
            repo.setReminderByUser(id, ReminderPlan.of(System.currentTimeMillis() + DAY, null))
            repo.setDestruct(id, System.currentTimeMillis() + DAY, 15)
        }
        assertEquals(3, alarms().size)
        offMain {
            repo.moveToTrash(id)
            repo.emptyTrash()
        }
        assertTrue(alarms().isEmpty())
        assertNull(offMain { dao.getNote(id) })
    }

    @Test
    fun idsNeverStartAgainAtOne() {
        assertTrue(note() > 1_700_000_000L)
    }

    @Test
    fun aRestoredRepeatGoesOnAndAOneTimeStaysOverdue() {
        val twoDaysAgo = System.currentTimeMillis() - 2 * DAY
        val daily = note()
        val once = note()
        offMain { listOf(daily, once).forEach { repo.moveToTrash(it) } }
        makeDue(daily, twoDaysAgo, RepeatRule.DAILY)
        makeDue(once, twoDaysAgo)
        offMain { listOf(daily, once).forEach { repo.restoreFromTrash(it) } }
        val next = row(daily).reminderAt!!
        assertTrue(next in System.currentTimeMillis()..System.currentTimeMillis() + DAY)
        assertEquals(listOf(next), alarmTimes())
        assertTrue(row(once).isOverdue())
        check()
        assertTrue(shown().isEmpty())
    }

    @Test
    fun aNewTimeZoneKeepsTheLocalTimeUnlessAskedNotTo() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Karachi"))
        val karachi = ZoneId.of("Asia/Karachi")
        val shanghai = ZoneId.of("Asia/Shanghai")
        val nine = LocalDateTime.now(karachi).plusDays(3).toLocalDate().atTime(9, 0)
        val id = note()
        remind(id, nine.toMillis(karachi))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
        check()
        assertTrue(repo.reminders.asksAboutZone.value)
        assertEquals(nine.toMillis(shanghai), row(id).reminderAt)
        assertEquals(listOf(nine.toMillis(shanghai)), alarmTimes())
        assertEquals(nine.toMillis(shanghai) to nine.toMillis(karachi), repo.reminders.zoneTimes?.let { it.local to it.original })
        offMain { repo.reminders.answerZone(keepLocalTime = false) }
        assertFalse(repo.reminders.asksAboutZone.value)
        assertEquals(nine.toMillis(karachi), row(id).reminderAt)
        assertEquals("$nine".replace("09:00", "12:00"), row(id).reminderLocalTime)
        check()
        assertFalse(repo.reminders.asksAboutZone.value)
    }

    @Test
    fun alarmsOfTheOldVersionAreReplacedOnce() {
        val id = note()
        val at = System.currentTimeMillis() + HOUR
        offMain {
            dao.setReminder(id, at, null, null, null)
            dao.setDestruct(id, at + HOUR, 15)
        }
        val old = (id xor (id ushr 32)).toInt() and 0x3FFFFFFF
        val alarmManager = app.getSystemService(AlarmManager::class.java)
        fun oldAlarm(code: Int, intent: Intent) = alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            at,
            PendingIntent.getBroadcast(app, code, intent, PendingIntent.FLAG_IMMUTABLE)
        )
        oldAlarm(old, Intent(app, NoteReminderReceiver::class.java))
        oldAlarm(old + 400_000, Intent(app, NoteReminderReceiver::class.java))
        oldAlarm(old + 200_000, Intent(app, NoteDestructReceiver::class.java).setAction(NoteReminderScheduler.ACTION_DESTRUCT_NOW))
        oldAlarm(old + 300_000, Intent(app, NoteDestructReceiver::class.java).setAction(NoteReminderScheduler.ACTION_DESTRUCT_WARN))
        val until = System.currentTimeMillis() + 10 * MINUTE
        app.getSharedPreferences(AppStorage.OLD_SNOOZE_PREFS_NAME, Context.MODE_PRIVATE).edit().putLong("snooze_$id", until).commit()
        app.getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE).edit().remove("alarm_schema_version").commit()
        check()
        assertEquals(4, alarms().size)
        assertTrue(alarms().all { it.data != null })
        assertEquals(until, row(id).snoozeUntil)
        assertEquals(ZoneId.systemDefault().id, row(id).reminderZone)
        assertTrue(app.getSharedPreferences(AppStorage.OLD_SNOOZE_PREFS_NAME, Context.MODE_PRIVATE).all.isEmpty())
        check()
        assertEquals(4, alarms().size)
    }

    @Test
    fun aCopyKeepsTheTimerAndLeavesTheReminder() {
        val id = note()
        val at = System.currentTimeMillis() + DAY
        remind(id, at)
        offMain { repo.setDestruct(id, at, 15) }
        val copy = offMain { repo.duplicateNote(id) }!!
        assertTrue(copy.hasTimer && copy.leftReminder)
        assertEquals(at, row(copy.noteId).destructAt)
        assertEquals(15, row(copy.noteId).destructNotifyMinutes)
        assertNull(row(copy.noteId).reminderAt)
        assertEquals(5, alarms().size)
    }

    @Test
    fun onlyIntentsWithTheTokenAreOurs() {
        val intent = Intent().putExtra("extra_note_id", 1L)
        assertFalse(OwnIntents.isOurs(app, intent))
        assertFalse(OwnIntents.isOurs(app, Intent(intent).putExtra("extra_token", "0")))
        assertTrue(OwnIntents.isOurs(app, OwnIntents.mark(app, intent)))
    }

    @Test
    fun theListIsGroupedByWhatComesFirst() {
        val now = LocalDateTime.now().toLocalDate().atTime(12, 0).toMillis(ZoneId.systemDefault())
        fun item(id: Long, reminder: Long? = null, destruct: Long? = null, snooze: Long? = null) =
            NoteWithLines(NoteEntity(id = id, reminderAt = reminder, destructAt = destruct, snoozeUntil = snooze), emptyList())
        val groups = groupReminders(
            listOf(
                item(1, reminder = now + 7 * DAY, destruct = now + 6 * HOUR),
                item(2, reminder = now + HOUR),
                item(3, reminder = now - HOUR),
                item(4, reminder = now - HOUR, snooze = now + 2 * HOUR),
                item(5, destruct = now + DAY),
                item(6, reminder = now + 5 * DAY),
                item(7)
            ),
            now
        ).mapValues { (_, items) -> items.map { it.note.id } }
        assertEquals(
            mapOf(
                ReminderGroup.Overdue to listOf(3L),
                ReminderGroup.Today to listOf(2L, 4L, 1L),
                ReminderGroup.Tomorrow to listOf(5L),
                ReminderGroup.Later to listOf(6L)
            ),
            groups
        )
    }

    @Test
    fun trashSaysWhatComesFirst() {
        val now = System.currentTimeMillis()
        assertEquals(TrashLeaves.InDays(7), trashLeaves(NoteEntity(deletedAt = now), 7, now))
        assertEquals(TrashLeaves.InDays(0), trashLeaves(NoteEntity(deletedAt = now - 9 * DAY), 7, now))
        val soon = now + HOUR
        assertEquals(TrashLeaves.SelfDestructs(soon), trashLeaves(NoteEntity(deletedAt = now, destructAt = soon), 7, now))
        assertEquals(TrashLeaves.InDays(7), trashLeaves(NoteEntity(deletedAt = now, destructAt = now + 8 * DAY), 7, now))
        assertNotEquals(TrashLeaves.InDays(30), trashLeaves(NoteEntity(deletedAt = now), 90, now))
    }

    @Test
    fun aReminderWhoseClockTimeIsOverAfterAFlightEastStillRingsAtItsOwnMoment() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Karachi"))
        val karachi = ZoneId.of("Asia/Karachi")
        val shanghai = ZoneId.of("Asia/Shanghai")
        val soon = LocalDateTime.now(karachi).plusHours(1).withSecond(0).withNano(0)
        val later = LocalDateTime.now(karachi).plusDays(3).withSecond(0).withNano(0)
        val near = note()
        val far = note()
        remind(near, soon.toMillis(karachi))
        remind(far, later.toMillis(karachi))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
        check()
        assertEquals("it doesn't ring at once", soon.toMillis(karachi), row(near).reminderAt)
        assertEquals("${soon.plusHours(3)}", row(near).reminderLocalTime)
        assertEquals(later.toMillis(shanghai), row(far).reminderAt)
        assertTrue(repo.reminders.asksAboutZone.value)
        offMain { repo.reminders.answerZone(keepLocalTime = false) }
        assertEquals("not moved twice", soon.toMillis(karachi), row(near).reminderAt)
        assertEquals(later.toMillis(karachi), row(far).reminderAt)
    }

    @Test
    fun turningTheAppLockOnTakesTheTextOutOfShownReminders() {
        ReminderNotices.ensureChannels(app)
        val shown = android.app.Notification.Builder(app, ReminderNotices.REMINDERS).setSmallIcon(R.drawable.ic_notification_note)
            .setContentTitle("Secret plan").setContentText("the first line").setStyle(
                android.app.Notification.BigTextStyle().bigText("the first line\nand more")
            )
            .addAction(android.app.Notification.Action.Builder(null, "Done", null).build()).build()
        ReminderNotices.showReminder(app, 7, shown)
        xyz.liecosys.papertabs.data.settings.AppSettings.setAppLockEnabled(app, true)
        try {
            val now = manager.activeNotifications.single().notification
            val said = now.extras.keySet().joinToString { "${now.extras.get(it)}" }
            assertFalse(said, "Secret" in said || "first line" in said || "and more" in said)
            assertEquals("its buttons stay", 1, now.actions.size)
        } finally {
            xyz.liecosys.papertabs.data.settings.AppSettings.setAppLockEnabled(app, false)
        }
    }

    @Test
    fun aRepeatingReminderIsDoneOnlyThisTime() {
        val once = note()
        val daily = note()
        makeDue(once)
        makeDue(daily, repeat = "DAILY")
        check()
        fun last(id: Long) = manager.activeNotifications.first { it.id == ReminderNotices.idFor(id) }.notification.actions.last().title
        assertEquals("Done", last(once))
        assertEquals("Done this time", last(daily))
    }

    @Test
    fun aNoteWithoutATitleIsNotCalledLikeTheApp() {
        val id = note()
        offMain { repo.setDestruct(id, System.currentTimeMillis() + DAY, 15) }
        DestructWarning.show(app, offMain { repo.getNoteRow(id) }!!)
        assertEquals("An untitled note is about to be deleted", manager.activeNotifications.single().notification.extras.getCharSequence("android.title").toString())
    }
}
