package xyz.liecosys.papertabs.reminder

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeptListsTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun forget() {
        offMain { KeptLists.kept.value.forEach { KeptLists.stop(app, it) } }
        AppSettings.appLockEnabled.set(app, false)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun list(vararg texts: String, ticked: Int = 0): Long = offMain {
        app.repository.createNewNote().also { id ->
            app.repository.saveNote(id, "Shopping", "#CBE1F5", texts.mapIndexed { at, text ->
                NoteLineEntity(
                    noteId = id, text = text, isChecklist = true, isChecked = at < ticked, lineOrder = at, lineType = NoteLineEntity.TYPE_CHECKBOX
                )
            })
        }
    }

    private fun notice(): Notification? =
        (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).activeNotifications.firstOrNull { it.tag == "kept" }?.notification

    private fun text() = notice()?.extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()

    private fun keep(id: Long) {
        KeptLists.keep(app, id)
        offMain { KeptLists.refresh(app) }
    }

    @Test
    fun theListShowsWhatIsOpenAndStaysOffTheLockScreen() {
        keep(list("Soap", "Milk", "Bread", ticked = 1))
        val shown = notice()!!
        assertEquals("\u2610 Milk\n\u2610 Bread", text())
        assertEquals("2 of 3 left", shown.extras.getCharSequence(Notification.EXTRA_SUB_TEXT).toString())
        assertEquals(Notification.VISIBILITY_SECRET, shown.visibility)
        assertTrue(shown.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertTrue(shown.actions[0].isAuthenticationRequired)
    }

    private fun press(action: Notification.Action) {
        val intent: Intent = shadowOf(action.actionIntent).savedIntent
        ReminderActionReceiver().onReceive(app, intent)
    }

    @Test
    fun tickingGoesThroughTheListUntilItIsGone() {
        val id = list("Milk", "Bread")
        keep(id)
        press(notice()!!.actions[0])
        waitUntil("milk ticked") { text() == "\u2610 Bread" }
        assertTrue(offMain { app.repository.getNoteWithLines(id) }!!.lines.single { it.text == "Milk" }.isChecked)
        press(notice()!!.actions[0])
        waitUntil("gone") { notice() == null }
        assertFalse(id in KeptLists.kept.value)
    }

    @Test
    fun stopTakesItAway() {
        val id = list("Milk")
        keep(id)
        press(notice()!!.actions[1])
        waitUntil("gone") { notice() == null && id !in KeptLists.kept.value }
    }

    @Test
    fun theTrashAndTheAppLockTakeItAway() {
        val id = list("Milk")
        keep(id)
        AppSettings.appLockEnabled.set(app, true)
        offMain { KeptLists.refresh(app) }
        assertNull(notice())
        assertTrue(id in KeptLists.kept.value)
        AppSettings.appLockEnabled.set(app, false)
        offMain { KeptLists.refresh(app) }
        assertEquals("\u2610 Milk", text())
        offMain { app.repository.moveToTrash(id) }
        offMain { KeptLists.refresh(app) }
        assertNull(notice())
        assertFalse(id in KeptLists.kept.value)
    }

    @Test
    fun aChangeInTheNoteShowsByItself() {
        val id = list("Milk", "Bread")
        KeptLists.keep(app, id)
        waitUntil("shown") { text() == "\u2610 Milk\n\u2610 Bread" }
        val line = offMain { app.repository.getNoteWithLines(id) }!!.lines.single { it.text == "Milk" }
        offMain { app.repository.setLineChecked(id, line.id, true) }
        waitUntil("changed") { text() == "\u2610 Bread" }
    }
}
