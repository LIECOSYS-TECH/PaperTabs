// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.DecryptCache
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.board.canChange
import xyz.liecosys.papertabs.ui.board.trash
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DamagedNoteTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun unlock() {
        waitForVault(app)
        AppLockSession.unlock()
    }

    @After
    fun forget() {
        PaperSonarController.toasts.value.forEach { PaperSonarController.dismiss(it.uid) }
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(title: String) = offMain {
        app.repository.createNewNote().also {
            app.repository.saveNote(it, title, "#CBE1F5", listOf(NoteLineEntity(noteId = it, text = "text")))
        }
    }

    private fun damaged(): Long = note("Broken").also {
        app.database.openHelper.writableDatabase.execSQL("UPDATE notes SET meta = 'PTV3:broken' WHERE id = $it")
        DecryptCache.clear()
    }

    private fun shown(text: String) = waitUntil(text, runTimers = true) {
        rule.waitForIdle()
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun theEditorShowsItAsUnreadableAndDeletesOnlyAfterAsking() {
        val id = damaged()
        var isBack = false
        val editor = stopAtEnd(NoteEditorViewModel(id, app.repository))
        rule.setContent { PaperTabsTheme { PaperSheetProvider { NoteEditorScreen(editor, { isBack = true }, {}, {}, {}) } } }
        shown("This note can't be read")
        assertTrue("no text stays in memory", editor.uiState.value.run { title.isEmpty() && lines.all { it.text.isEmpty() } })
        rule.onNodeWithText("Delete note").performClick()
        shown("Delete this note for good?")
        rule.onNodeWithText("Cancel").performClick()
        waitUntil("asks no more", runTimers = true) {
            rule.waitForIdle()
            rule.onAllNodesWithText("Delete this note for good?").fetchSemanticsNodes().isEmpty()
        }
        assertEquals("Broken", offMain { app.repository.getNoteWithLines(id) }!!.note.title)
        rule.onNodeWithText("Delete note").performClick()
        shown("Delete for good")
        rule.onNodeWithText("Delete for good").performClick()
        waitUntil("left", runTimers = true) { rule.waitForIdle(); isBack }
        offMain { app.repository.saves.awaitIdle(10_000) }
        assertNull(offMain { app.repository.getNoteWithLines(id) })
    }

    @Test
    fun theBoardKeepsItAndSaysWhy() {
        val ids = setOf(note("Fine"), damaged())
        assertTrue(offMain { app.repository.getAllNotesOnce() }.none { it.hasLostText })
        val board = stopAtEnd(MainBoardViewModel(app.repository))
        rule.setContent { board.uiState.collectAsState() }
        waitUntil("board", runTimers = true) { rule.waitForIdle(); board.uiState.value.notes.count { !it.isPreview } == 2 }
        val kept = "A note here can't be read, so nothing was changed. Open it if you want to delete it."
        for (change in listOf<() -> Any>({ board.trash(ids) }, { board.canChange(ids) }, { board.bulkSetPinned(ids, true) }, { board.bulkUpdateColor(ids, "#FFF3B0") })) {
            PaperSonarController.toasts.value.forEach { PaperSonarController.dismiss(it.uid) }
            rule.runOnIdle { change() }
            waitUntil("said", runTimers = true) { rule.waitForIdle(); PaperSonarController.toasts.value.any { it.message == kept } }
            assertTrue(PaperSonarController.toasts.value.none { "trash" in it.message })
        }
        offMain { app.repository.saves.awaitIdle(10_000) }
        val notes = offMain { app.repository.getAllNotesOnce() }
        assertEquals(setOf("Fine" to false, "Broken" to false), notes.map { it.note.title to it.note.isPinned }.toSet())
        assertEquals("#CBE1F5", notes.single { it.note.title == "Fine" }.note.colorHex)
    }
}
