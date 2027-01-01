package xyz.liecosys.papertabs.ui.components

import android.Manifest
import android.graphics.Bitmap
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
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
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.FakeVoiceMachine
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.widget.openAppIntent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DragBinTest {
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
        leaveAppOnce.again()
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

    private val height get() = rule.onRoot().fetchSemanticsNode().size.height.toFloat()

    private fun carry(at: Offset, to: Offset, picture: String? = null, isLetGo: Boolean = true) {
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onRoot().performTouchInput { down(at) }
        rule.mainClock.advanceTimeBy(600)
        repeat(12) { step ->
            rule.onRoot().performTouchInput { moveTo(at + (to - at) * ((step + 1) / 12f)) }
            Snapshot.sendApplyNotifications()
            rule.mainClock.advanceTimeBy(32)
        }
        rule.mainClock.advanceTimeBy(600)
        if (picture != null) save(picture)
        if (isLetGo) {
            rule.onRoot().performTouchInput { up() }
            rule.mainClock.advanceTimeBy(100)
            if (picture != null) save("$picture-falls")
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test
    fun overTheBinAThingKeepsItsSizeAndItsPlaceAndTheBinOpens() {
        val id = note("List", "one", "two", "three")
        ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use {
            shown("lines") { isThere("Reorder line") }
            val start = handle("Reorder line")
            rule.mainClock.autoAdvance = false
            rule.onRoot().performTouchInput { down(start) }
            rule.mainClock.advanceTimeBy(600)
            var last: Float? = null
            repeat(40) { step ->
                val at = start + (bin() - start) * ((step + 1) / 40f)
                rule.onRoot().performTouchInput { moveTo(at) }
                Snapshot.sendApplyNotifications()
                rule.mainClock.advanceTimeByFrame()
                val rect = DragBin.held(checkNotNull(DragBin.item?.rect()))
                assertTrue("${rect.size}", rect.width > rule.onRoot().fetchSemanticsNode().size.width * 0.85f)
                assertTrue("$rect at $at", kotlin.math.abs(rect.center.y - at.y) < 60f)
                last?.let { assertTrue("jumped ${rect.center.y - it}", rect.center.y - it in -1f..70f) }
                last = rect.center.y
            }
            assertTrue(DragBin.isOver)
            rule.mainClock.advanceTimeBy(500)
            save("open")
            rule.onRoot().performTouchInput { up() }
            repeat(9) {
                Snapshot.sendApplyNotifications()
                rule.mainClock.advanceTimeBy(48)
                save("fall-$it")
            }
            rule.mainClock.autoAdvance = true
            shown("gone") { texts(id) == listOf("two", "three") }
        }
    }

    private fun save(name: String) {
        val folder = System.getProperty("looks") ?: System.getenv("LOOKS") ?: return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(folder, "bin-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun handle(label: String, at: Int = 0) =
        rule.onAllNodesWithContentDescription(label, useUnmergedTree = true)[at].fetchSemanticsNode().boundsInRoot.center

    private fun bin() = Offset(rule.onRoot().fetchSemanticsNode().size.width / 2f, height - 60f)

    private fun texts(id: Long) = offMain { app.repository.getNoteWithLines(id) }!!.sortedLines().map { it.text }

    private fun has(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun severalChosenNotesGoInTheBinTogetherOnlyAfterAYes() {
        listOf("Keep", "Milk", "Bread").forEach { note(it, "x") }
        ActivityScenario.launch(MainActivity::class.java).use {
            shown("board") { has("Keep") && has("Milk") && has("Bread") }
            rule.onNodeWithText("Milk").performTouchInput { longClick() }
            shown("chosen") { has("1 selected") }
            rule.onNodeWithText("Bread").performClick()
            shown("both chosen") { has("2 selected") }
            fun inTrash() = 3 - offMain { app.repository.getAllNotesOnce() }.size
            carry(handle("Drag to reorder"), bin(), "many")
            shown("question") { has("Move 2 notes to Trash?") }
            assertEquals(0, inTrash())
            rule.onNodeWithText("Cancel").performClick()
            shown("still chosen") { !has("Move 2 notes to Trash?") && has("2 selected") }
            assertEquals(0, inTrash())
            carry(handle("Drag to reorder"), bin())
            shown("asked again") { has("Move 2 notes to Trash?") }
            rule.onNode(hasText("Delete") and hasClickAction()).performClick()
            shown("gone") { inTrash() == 2 && !has("Milk") && !has("Bread") && has("Keep") }
        }
    }

    @Test
    fun aVoiceNoteDroppedInTheBinGoesAndUndoBringsItBack() {
        val id = recorded("Trip", "one", "two")
        ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use {
            shown("voice") { isThere("Move voice note") }
            carry(handle("Move voice note"), bin(), "voice")
            shown("gone") { voices(id).isEmpty() && has("Voice note deleted") }
            assertEquals(listOf("one", "two"), texts(id).filter { it.isNotEmpty() })
            rule.onNodeWithText("Undo").performClick()
            shown("back") { voices(id).size == 1 }
        }
    }

    @Test
    fun aLineGoesInTheBinAndOneLetGoElsewhereStays() {
        val id = note("List", "one", "two", "three")
        ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use {
            shown("lines") { isThere("Reorder line") }
            val first = handle("Reorder line")
            carry(first, first + Offset(0f, 30f))
            assertEquals(false, DragBin.isOffered)
            carry(handle("Reorder line", 1), bin(), "line")
            shown("gone") { has("Line deleted") && texts(id) == listOf("one", "three") }
            rule.onNodeWithText("Undo").performClick()
            shown("back in its place") { texts(id) == listOf("one", "two", "three") }
        }
    }

    @Test
    fun theLastLineLeftCanStillBeAVoiceNoteThatGoes() {
        val id = recorded("Trip", "")
        ActivityScenario.launch<MainActivity>(openAppIntent(app, id)).use {
            shown("lines") { isThere("Reorder line") && isThere("Move voice note") }
            repeat(rule.onAllNodesWithContentDescription("Reorder line", useUnmergedTree = true).fetchSemanticsNodes().size) {
                carry(handle("Reorder line"), bin())
                rule.mainClock.advanceTimeBy(1_000)
            }
            shown("only the voice note") { !isThere("Reorder line") }
            carry(handle("Move voice note"), bin())
            shown("gone") { voices(id).isEmpty() }
        }
    }

    @Test
    fun aCardGoesToTrashFromAnyOrderAndUndoBringsItBack() {
        note("Zebra", "one")
        note("Apple", "two")
        AppSettings.setBoardSort(app, "TITLE_AZ")
        ActivityScenario.launch<MainActivity>(openAppIntent(app)).use {
            shown("cards") {
                rule.onAllNodesWithContentDescription("Drag to reorder", useUnmergedTree = true).fetchSemanticsNodes().size == 2
            }
            carry(handle("Drag to reorder"), bin(), "card")
            shown("in Trash") { offMain { app.repository.getAllNotesOnce() }.count { it.note.deletedAt == null } == 1 }
            shown("undo") { has("Undo") }
            rule.onNodeWithText("Undo").performClick()
            shown("back") { offMain { app.repository.getAllNotesOnce() }.count { it.note.deletedAt == null } == 2 }
        }
        AppSettings.setBoardSort(app, "NEWEST")
    }

    @Test
    fun aFolderAsksFirst() {
        offMain { app.repository.createFolder("Work") }
        note("One", "one")
        ActivityScenario.launch<MainActivity>(openAppIntent(app)).use {
            press("Open menu")
            shown("folder") { has("Work") }
            rule.waitForIdle()
            carry(rule.onNodeWithText("Work").fetchSemanticsNode().boundsInRoot.center, bin(), "folder")
            shown("question") {
                rule.onAllNodesWithText("Delete", substring = true).fetchSemanticsNodes().isNotEmpty() &&
                    rule.onAllNodesWithText("Work", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(1, offMain { app.repository.getAllFoldersOnce() }.size)
        }
    }

    private fun openNotes() = offMain { app.repository.getAllNotesOnce() }.count { it.note.deletedAt == null }

    private fun waitForHandle() = shown("card") {
        rule.onAllNodesWithContentDescription("Drag to reorder", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1000dp-h700dp-xhdpi")
    fun besideTheBinNothingIsDeleted() {
        note("Zebra", "one")
        ActivityScenario.launch<MainActivity>(openAppIntent(app)).use {
            waitForHandle()
            carry(handle("Drag to reorder"), Offset(rule.onRoot().fetchSemanticsNode().size.width - 40f, height - 60f))
            assertEquals(false, DragBin.isOffered)
            assertEquals(1, openNotes())
            waitForHandle()
            carry(handle("Drag to reorder"), checkNotNull(DragBin.bounds).center)
            shown("in Trash") { openNotes() == 0 }
        }
    }

    @Test
    fun aLockedCardStaysOnTheBoardWhileThePhoneAsks() {
        shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceSecure(true)
        val id = note("Diary", "one")
        LockedNoteVault.unseal(app)
        offMain { app.repository.setLocked(id, true) }
        LockedNoteVault.seal()
        ActivityScenario.launch<MainActivity>(openAppIntent(app)).use {
            waitForHandle()
            val place = handle("Drag to reorder")
            carry(place, bin())
            assertEquals(null, DragBin.falling)
            assertEquals(1, openNotes())
            assertEquals(place, handle("Drag to reorder"))
        }
    }
}
