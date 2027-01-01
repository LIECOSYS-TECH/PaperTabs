package xyz.liecosys.papertabs

import android.Manifest
import android.app.ApplicationExitInfo
import android.app.KeyguardManager
import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.repository.setNoteFolder
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.security.LockAgain
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.reminder.KeptLists
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.FakeVoiceMachine
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.settings.Stop
import xyz.liecosys.papertabs.ui.settings.stopReason
import xyz.liecosys.papertabs.ui.settings.stopsOf
import xyz.liecosys.papertabs.ui.settings.stopsText
import xyz.liecosys.papertabs.widget.openAppIntent
import xyz.liecosys.papertabs.widget.widgetBoardFlow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewWaysTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private lateinit var machine: FakeVoiceMachine

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        introWasSeen(app)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        machine = FakeVoiceMachine.install()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        leaveAppOnce.again()
    }

    @After
    fun forget() {
        machine.isSpeakerHeld = false
        VoicePlayer.stop()
        offMain { KeptLists.kept.value.forEach { KeptLists.stop(app, it) } }
        LockedNoteVault.wipe(app)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun shown(what: String, condition: () -> Boolean) = waitUntil(what, timeoutMs = 15_000, runTimers = true) {
        rule.waitForIdle()
        condition()
    }

    private fun has(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun isThere(label: String) = rule.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()

    private fun press(label: String) {
        shown(label) { isThere(label) }
        rule.onNodeWithContentDescription(label).performClick()
        rule.waitForIdle()
    }

    private fun tap(text: String) {
        shown(text) { has(text) }
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }


    private fun line(text: String, type: String = NoteLineEntity.TYPE_TEXT, isChecked: Boolean = false, isIndented: Boolean = false) =
        NoteLineEntity(
            noteId = 0, text = text, lineType = type, isChecklist = type == NoteLineEntity.TYPE_CHECKBOX, isChecked = isChecked, isIndented = isIndented
        )

    private fun box(text: String, isChecked: Boolean = false, isIndented: Boolean = false) =
        line(text, NoteLineEntity.TYPE_CHECKBOX, isChecked, isIndented)

    private fun note(title: String, vararg lines: NoteLineEntity): Long = offMain {
        app.repository.createNewNote().also { id ->
            app.repository.saveNote(id, title, "#CBE1F5", lines.mapIndexed { at, line -> line.copy(noteId = id, lineOrder = at) })
        }
    }

    private fun stored(id: Long) = offMain {
        app.repository.saves.awaitIdle(10_000)
        app.repository.getNoteWithLines(id)
    }!!.sortedLines()

    private fun record(id: Long, frames: Int) {
        VoiceRecorder.start(app, id)
        machine.hear(frames)
        waitUntil("heard") { machine.toHear == 0 }
        VoiceRecorder.stop()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { app.repository.saves.awaitIdle(10_000) }
    }

    private fun open(id: Long, check: () -> Unit) = ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use {
        shown("note") { isThere("Line type") }
        check()
    }

    private fun lineMenu(text: String) {
        rule.onNode(hasSetTextAction() and hasText(text)).performClick()
        rule.waitForIdle()
        press("Line type")
    }

    @Test
    fun theLineMenuMakesHeadingsMovesRowsInAndMovesThem() {
        val id = note("Trip", line("Before we go"), box("Tickets"), box("Print"), box("Passport"))
        open(id) {
            lineMenu("Before we go")
            assertFalse(has("Move in"))
            tap("Heading")
            lineMenu("Print")
            tap("Move in")
            lineMenu("Print")
            assertTrue(has("Move out"))
            waitUntil("saved") { stored(id).let { it[0].lineType == NoteLineEntity.TYPE_HEADING && it[2].isIndented } }
            rule.onNodeWithContentDescription("Add line").performClick()
            rule.waitForIdle()
            lineMenu("Tickets")
            tap("Move down")
            shown("moved") { stored(id).map { it.text } == listOf("Before we go", "Passport", "Tickets", "Print") }
        }
    }

    @Test
    fun aListIsKeptInTheNotificationsFromTheMenu() {
        val id = note("Shopping", box("Milk"), box("Bread"))
        open(id) {
            press("More options")
            tap("Keep in notifications")
            shown("kept") { id in KeptLists.kept.value }
            press("More options")
            tap("Remove from notifications")
            shown("stopped") { id !in KeptLists.kept.value }
        }
    }

    @Test
    fun plainNotesAreNotOfferedForTheNotifications() {
        open(note("Idea", line("text"))) {
            press("More options")
            assertTrue(has("Duplicate"))
            assertFalse(has("Keep in notifications"))
        }
    }

    @Test
    fun aRecordingIsCutWithTheHandlesAndUndone() {
        val id = note("Interview", line("Questions"))
        record(id, 900)
        fun voice() = stored(id).firstNotNullOf { it.picture?.let(Picture::read) }
        val before = voice()
        open(id) {
            machine.isSpeakerHeld = true
            press("Play")
            press("Pause")
            press("Cut")
            shown("handles") { isThere("Start of the part") }
            rule.onNodeWithText("Keep this part").assertIsNotEnabled()
            rule.onNodeWithContentDescription("Start of the part").performTouchInput { swipe(center, center + Offset(200f, 0f), 300) }
            rule.onNodeWithContentDescription("End of the part").performTouchInput { swipe(center, center - Offset(150f, 0f), 300) }
            rule.waitForIdle()
            tap("Keep this part")
            waitUntil("cut", runTimers = true) { rule.waitForIdle(); voice().blob != before.blob }
            assertTrue(voice().voice!!.durationMs in 1_000 until before.voice!!.durationMs * 3 / 4)
            tap("Undo")
            waitUntil("back", runTimers = true) { rule.waitForIdle(); voice().blob == before.blob }
        }
    }

    private fun board(title: String, check: () -> Unit) = ActivityScenario.launch(MainActivity::class.java).use {
        shown("board") { has(title) }
        check()
    }

    @Test
    fun theBoardShowsOnlyNotesWithRecordings() {
        note("Plain", line("text"))
        record(note("Interview", line("Questions")), 120)
        board("Plain") {
            press("More options")
            tap("Sort and filter")
            tap("Voice notes")
            shown("filtered") { has("Interview") && !has("Plain") }
        }
    }

    @Test
    fun lockNowIsThereOnlyWhenTheAppLockWaits() {
        note("Plan", line("text"))
        AppSettings.appLockEnabled.set(app, true)
        AppLockSession.unlock()
        try {
            AppSettings.lockAgain.set(app, LockAgain.entries.first { it.graceMs == 0L })
            board("Plan") {
                press("More options")
                assertFalse(has("Lock now"))
                AppSettings.lockAgain.set(app, LockAgain.entries.first { it.graceMs > 0L })
                tap("Lock now")
                assertFalse(AppLockSession.isUnlocked.value)
            }
        } finally {
            AppSettings.appLockEnabled.set(app, false)
        }
    }

    @Test
    fun chosenNotesAreSharedWithoutTheLockedOnes() {
        note("Plan", box("Milk", isChecked = true), box("Bread", isIndented = true))
        val locked = note("Diary", line("secret"))
        LockedNoteVault.unseal(app)
        offMain { app.repository.setLocked(locked, true) }
        board("Plan") {
            press("More options")
            tap("Select notes")
            rule.onNodeWithText("Plan").performClick()
            rule.onNodeWithText("Private note").performClick()
            rule.waitForIdle()
            tap("Share")
            tap("Share as text")
            shown("left out") { rule.onAllNodesWithText("locked note was left out", substring = true).fetchSemanticsNodes().isNotEmpty() }
            val sent = shadowOf(app).nextStartedActivity.let { it.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: it }
            val text = sent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            assertEquals("Plan\n\n\u2611 Milk\n    \u2610 Bread", text)
        }
    }

    @Test
    fun theListOfStopsSaysWhyAndStaysEmptyWithoutAny() {
        assertEquals(R.string.stop_memory, stopReason(ApplicationExitInfo.REASON_LOW_MEMORY))
        assertEquals(null, stopReason(ApplicationExitInfo.REASON_USER_REQUESTED))
        val text = stopsText(app, listOf(Stop(1_700_000_000_000L, R.string.stop_crash, 210)))
        assertTrue(text, "Crashed, 210 MB" in text && text.startsWith("PaperTabs "))
        assertTrue(stopsOf(app).isEmpty())
    }

    @Test
    fun aBoardWidgetShowsOnlyItsFolder() {
        val folder = offMain { app.repository.createFolder("Shopping") }
        val inside = note("List", line("Milk"))
        note("Elsewhere", line("text"))
        offMain { app.repository.setNoteFolder(inside, folder) }
        val chosen = offMain { app.repository.getAllFoldersOnce() }.single()
        val shown = offMain { widgetBoardFlow(app, folder = flowOf(chosen)).first { it.rows.isNotEmpty() } }
        assertEquals(listOf("List"), shown.rows.map { it.note.title })
        assertEquals("Shopping", shown.folder)
        assertEquals(1, shown.total)
        assertEquals(2, offMain { widgetBoardFlow(app).first { it.rows.isNotEmpty() } }.rows.size)
    }
}
