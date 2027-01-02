// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.util.Base64
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.ZoneQuestion
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.VoiceInfo
import xyz.liecosys.papertabs.data.repository.ZoneTimes
import xyz.liecosys.papertabs.data.searchWords
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.timeText
import xyz.liecosys.papertabs.ui.start.FirstStart
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi", application = android.app.Application::class)
class BoardOfferTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val today = System.currentTimeMillis() / 86_400_000L
    private val old = "This version is over three months old. A newer one may fix security problems."
    private val notes = listOf(NoteWithLines(NoteEntity(id = 1, title = "Plan", colorHex = "#F5C6D6"), listOf(NoteLineEntity(noteId = 1, text = "x"))))

    private fun show(builtOnDay: Long) = rule.setContent {
        PaperTabsTheme { Column { BoardOffer(notes, isQuiet = false, onBackUp = {}, builtOnDay = builtOnDay) } }
    }

    @Test
    fun anOldVersionSaysSoOnceUntilTheNextVersionIsOld() {
        show(today - 91)
        rule.onNodeWithText(old).assertExists()
        rule.onNodeWithText("Check for updates").assertExists()
        rule.onNodeWithText("Not now").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(old).assertDoesNotExist()
        assertEquals(false, FirstStart.isVersionOld(today - 91, System.currentTimeMillis()))
        assertEquals(true, FirstStart.isVersionOld(today - 92, System.currentTimeMillis()))
        assertEquals(false, FirstStart.isVersionOld(today - 90, System.currentTimeMillis()))
        assertEquals(false, FirstStart.isVersionOld(0, System.currentTimeMillis()))
    }

    @Test
    fun aNewVersionSaysNothing() {
        show(today - 3)
        rule.onNodeWithText(old).assertDoesNotExist()
    }

    @Test
    fun theTimeZoneQuestionNamesBothTimes() {
        val times = ZoneTimes(1_800_000_000_000L, 1_800_010_800_000L)
        val answers = mutableListOf<Boolean>()
        rule.setContent { PaperTabsTheme { PaperSheetProvider { ZoneQuestion(times) { answers += it } } } }
        rule.onNodeWithText("Ring at ${timeText(app, times.original)} here").performClick()
        rule.onNodeWithText("Ring at ${timeText(app, times.local)} here").performClick()
        assertEquals(listOf(false, true), answers)
    }

    @Test
    fun aBackupSaysWhatIsInside() {
        val preview = BackupPreview(3, 0, 3, hasSettings = true, exportedAt = null, pictures = 2, hasLocked = true)
        rule.setContent { PaperTabsTheme { Column { RestoreChoices(preview, RestoreChoice(withSettings = true), isAlone = true) {} } } }
        rule.onNodeWithText("2 pictures, drawings and voice notes\nLocked notes are included.").assertExists()
        rule.onNodeWithText("App lock, lock again", substring = true).assertExists()
    }

    private fun note(id: Long, title: String, text: String, locked: Boolean = false) =
        NoteWithLines(NoteEntity(id = id, title = title, colorHex = "#F5C6D6", isLocked = locked), listOf(NoteLineEntity(noteId = id, text = text)))

    private fun voice(text: String = "", title: String = "", locked: Boolean = false) = note(1, title, text, locked = locked).let { made ->
        val voice = Picture("a".repeat(32), Base64.encodeToString(ByteArray(64), Base64.NO_WRAP), 1, 1, 9, voice = VoiceInfo(1_000L, "012"))
        made.copy(lines = made.lines + NoteLineEntity(noteId = 1, text = "", lineOrder = 1, lineType = NoteLineEntity.TYPE_PICTURE, picture = voice.write()))
    }

    @Test
    fun aVoiceNoteIsFoundByWhatItIs() {
        fun found(note: NoteWithLines, typed: String) = note.isFoundBy(searchWords(typed), hideLockedTitles = true, "Voice note")
        listOf("voi", "Voice", "voice note").forEach { assertTrue(it, found(voice(), it)) }
        assertTrue(found(voice(title = "Tuesday note"), "tuesday voice"))
        listOf("note", "no", "vo", "ice", "voice memo").forEach { assertEquals(it, false, found(voice(), it)) }
        assertEquals(false, found(note(2, "Milk", "bread"), "voice"))
        assertEquals(false, found(voice(locked = true), "voice"))
    }
}
