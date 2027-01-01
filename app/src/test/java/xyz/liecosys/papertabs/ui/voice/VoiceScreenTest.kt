package xyz.liecosys.papertabs.ui.voice

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.FakeVoiceMachine
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.widget.openAppIntent
import xyz.liecosys.papertabs.widget.recordIntent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceScreenTest {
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
        machine = FakeVoiceMachine.install()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        xyz.liecosys.papertabs.ui.components.leaveAppOnce.again()
    }

    @After
    fun forget() {
        machine.isSpeakerHeld = false
        VoicePlayer.stop()
        VoiceRecorder.discard()
        waitUntil("recorder ended") { VoiceRecorder.live.value == null }
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun shown(what: String, condition: () -> Boolean) = waitUntil(what, timeoutMs = 15_000, runTimers = true) {
        rule.waitForIdle()
        condition()
    }

    private fun isThere(label: String) = rule.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()

    private fun press(label: String) {
        shown(label) { isThere(label) }
        rule.onNodeWithContentDescription(label).performClick()
        rule.waitForIdle()
    }

    private fun look(name: String) {
        val folder = System.getProperty("looks") ?: System.getenv("LOOKS") ?: return
        repeat(40) { rule.waitForIdle(); shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)) }
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(folder, "voice-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun top(label: String) = rule.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot.top

    private fun note(title: String, vararg texts: String): Long = offMain {
        app.repository.createNewNote().also { id ->
            app.repository.saveNote(
                id,
                title,
                "#CBE1F5",
                texts.mapIndexed { at, text -> NoteLineEntity(noteId = id, text = text, lineOrder = at) }
            )
        }
    }

    private fun voices(id: Long) = offMain { app.repository.getNoteWithLines(id) }!!.lines.mapNotNull { it.picture?.let(Picture::read) }

    private fun recorded(title: String, vararg texts: String): Long {
        val id = note(title, *texts)
        VoiceRecorder.start(app, id)
        machine.hear(900)
        waitUntil("heard") { machine.toHear == 0 }
        VoiceRecorder.stop()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { app.repository.saves.awaitIdle(10_000) }
        return id
    }

    @Test
    fun recordingInANoteWhileTypingBecomesALine() {
        val id = note("Trip", "Bring water")
        ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use {
            press("Add to note")
            shown("menu") { rule.onAllNodesWithText("Voice note").fetchSemanticsNodes().isNotEmpty() }
            look("menu")
            rule.onNodeWithText("Voice note").performClick()
            shown("recorder") { isThere("Stop") }
            machine.hear(200)
            shown("heard") { machine.toHear == 0 }
            rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Bring water")).performTextInput("More ")
            look("recording")
            press("Stop")
            shown("line") { isThere("Play") && VoiceRecorder.live.value == null }
            look("line")
            machine.isSpeakerHeld = true
            press("Play")
            shown("controls") { isThere("Louder") }
            press("Loop")
            assertTrue(VoicePlayer.now.value!!.isLooping)
            rule.onNodeWithContentDescription("Loop").assertIsSelected()
            look("playing")
            VoicePlayer.nextSpeed()
            rule.waitForIdle()
            look("playing-fast")
            shown("saved") { voices(id).size == 1 }
            val moment = voices(id).single().voice!!.moments.values.single()
            press("Pause")
            press("Play from ${lengthText(moment)}")
            assertTrue("${VoicePlayer.now.value}", VoicePlayer.now.value!!.let { it.isPlaying && it.positionMs in moment..moment + 200L })
        }
    }

    @Test
    fun audioSharedFromAnotherAppBecomesANote() {
        val send = Intent(Intent.ACTION_SEND).setClass(app, MainActivity::class.java).setType("audio/mpeg")
            .putExtra(Intent.EXTRA_STREAM, android.net.Uri.parse("content://media/song"))
        ActivityScenario.launch<MainActivity>(send).use {
            shown("line") { isThere("Play") }
            assertEquals(1, offMain { app.repository.getAllNotesOnce() }.flatMap { it.lines }.count { it.picture != null })
        }
    }

    @Test
    fun theLineOnThePillIsDraggedAndASwipeUpStopsIt() {
        val id = recorded("Trip", "one", "two")
        offMain { app.repository.setPinned(id, false) }
        ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use {
            xyz.liecosys.papertabs.data.settings.AppSettings.voiceOnCards.set(app, false)
            try {
                machine.isSpeakerHeld = true
                press("Play")
                press("Back")
                shown("pill") { isThere("Pause") && rule.onAllNodesWithText("Search notes").fetchSemanticsNodes().isNotEmpty() }
                val line = rule.onNodeWithContentDescription("Voice note", useUnmergedTree = true)
                line.performTouchInput { swipe(centerLeft, center, 300) }
                rule.waitForIdle()
                val now = VoicePlayer.now.value!!
                assertEquals(0.5f, now.positionMs.toFloat() / now.durationMs, 0.03f)
                VoicePlayer.pause()
                line.performTouchInput { swipe(center, centerLeft - androidx.compose.ui.geometry.Offset(width * 0.2f, 0f), 300) }
                rule.waitForIdle()
                assertEquals(1L, VoicePlayer.now.value!!.positionMs)
                line.performTouchInput { swipe(center, center - androidx.compose.ui.geometry.Offset(0f, height * 3f), 300) }
                shown("gone") { VoicePlayer.now.value == null }
            } finally {
                xyz.liecosys.papertabs.data.settings.AppSettings.voiceOnCards.set(app, true)
            }
        }
    }

    @Test
    fun thePillFollowsToTheBoardAtTheTopAndASwipeStopsIt() {
        val id = recorded("Trip", "one", "two")
        offMain { app.repository.setPinned(id, false) }
        ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use {
            xyz.liecosys.papertabs.data.settings.AppSettings.voiceOnCards.set(app, false)
            machine.isSpeakerHeld = true
            press("Play")
            press("Back")
            shown("board pill") { isThere("Search notes") || rule.onAllNodesWithText("Search notes").fetchSemanticsNodes().isNotEmpty() }
            shown("pill") { isThere("Pause") }
            look("board-pill")
            val pause = rule.onNodeWithContentDescription("Pause").fetchSemanticsNode().boundsInRoot
            assertTrue("$pause", pause.top < with(rule.density) { 180.dp.toPx() })
            rule.onNodeWithContentDescription("Pause").performTouchInput { swipeLeft(startX = right, endX = -width * 6f) }
            shown("gone") { VoicePlayer.now.value == null }
            shown("pill gone") { !isThere("Pause") }
            xyz.liecosys.papertabs.data.settings.AppSettings.voiceOnCards.set(app, true)
        }
    }

    @Test
    fun aCardPlaysOnTheBoardWithoutOpeningTheNote() {
        recorded("Trip", "one")
        ActivityScenario.launch<MainActivity>(openAppIntent(app)).use {
            shown("card") { isThere("Play") }
            look("board-card")
            machine.isSpeakerHeld = true
            press("Play")
            shown("plays") { VoicePlayer.now.value?.isPlaying == true }
            assertTrue(rule.onAllNodesWithText("Search notes").fetchSemanticsNodes().isNotEmpty() || isThere("Search notes"))
            press("Pause")
            assertEquals(false, VoicePlayer.now.value?.isPlaying)
            val id = offMain { app.repository.getAllNotesOnce() }.single().note.id
            offMain { app.repository.moveToTrash(id) }
            shown("stops with its note") { VoicePlayer.now.value == null }
        }
    }

    @Test
    fun theTileMakesANoteAndRecords() {
        ActivityScenario.launch<MainActivity>(recordIntent(app)).use {
            shown("recorder") { isThere("Stop") }
            machine.hear(100)
            shown("heard") { machine.toHear == 0 }
            press("Stop")
            shown("line") { VoiceRecorder.live.value == null && isThere("Play") }
            val all = offMain { app.repository.getAllNotesOnce() }
            assertEquals(1, all.size)
        }
    }

    @Test
    fun anotherAppCannotStartARecording() {
        val fake = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_RECORD, true)
        ActivityScenario.launch<MainActivity>(fake).use {
            shown("board") { isThere("More options") }
            assertNull(VoiceRecorder.live.value)
        }
    }

    @Test
    fun leavingTheNoteKeepsRecordingAndTheNoteStays() {
        val id = note("", "")
        ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use {
            press("Add to note")
            shown("menu") { rule.onAllNodesWithText("Voice note").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Voice note").performClick()
            shown("recorder") { isThere("Stop") }
            machine.hear(100)
            press("Back")
            shown("pill") { isThere("Stop") && top("Stop") < with(rule.density) { 180.dp.toPx() } }
            look("recording-pill")
            press("Pause")
            shown("paused") { VoiceRecorder.live.value?.isPaused == true && isThere("Resume") }
            press("Resume")
            shown("goes on") { VoiceRecorder.live.value?.isPaused == false }
            press("Stop")
            shown("saved") { VoiceRecorder.live.value == null && voices(id).size == 1 }
        }
    }
}
