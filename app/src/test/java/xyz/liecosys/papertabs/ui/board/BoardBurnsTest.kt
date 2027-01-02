// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.selfDestruct
import xyz.liecosys.papertabs.data.repository.setDestruct
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.BURN_CARD_MS
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardBurnsTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val burns = BoardBurns()
    private var notes by mutableStateOf(emptyList<NoteWithLines>())
    private var now = 0L
    private var shown = emptyList<NoteWithLines>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(id: Long, dueAt: Long?, isLocked: Boolean = false) = NoteWithLines(
        NoteEntity(id = id, title = "Note $id", destructAt = dueAt, isLocked = isLocked),
        listOf(NoteLineEntity(noteId = id, text = "secret $id"))
    )

    private fun show(vararg first: NoteWithLines) {
        notes = first.toList()
        rule.setContent {
            PaperTabsTheme {
                Column {
                    shown = remember(notes, burns.version) { burns.follow(sectionsOf(notes, emptyList()), now) }.flatMap { it.notes }
                    shown.forEach { item ->
                        key(item.note.id) {
                            Box(Modifier.burning(item.note.id, burns).size(150.dp)) { Text(item.note.title) }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureToImage()
        rule.mainClock.autoAdvance = false
    }

    private fun leave(at: Long, vararg left: NoteWithLines) {
        now = at
        notes = left.toList()
        rule.waitForIdle()
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
    }

    @Test
    fun aDueNoteBurnsInItsPlaceAndIsSilent() {
        show(note(1, null), note(2, 1_000), note(3, null))
        leave(1_000, note(1, null), note(3, null))
        assertEquals(listOf(1L, 2L, 3L), shown.map { it.note.id })
        rule.onNodeWithText("Note 2").assertDoesNotExist()
        rule.mainClock.advanceTimeBy(BURN_CARD_MS / 2L)
        rule.onRoot().captureToImage()
        assertNotNull(burns.of(2))
        rule.mainClock.advanceTimeBy(BURN_CARD_MS.toLong())
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(100)
        assertNull(burns.of(2))
        assertEquals(listOf(1L, 3L), shown.map { it.note.id })
    }

    @Test
    fun aNoteDeletedByHandDoesNotBurn() {
        show(note(1, null), note(2, 5_000))
        leave(1_000, note(1, null))
        assertNull(burns.of(2))
        assertEquals(1, shown.size)
    }

    @Test
    fun aNoteOutOfSightJustLeaves() {
        burns.follow(sectionsOf(listOf(note(1, 1_000)), emptyList()), 0)
        assertTrue(burns.follow(emptyList(), 1_000, isInView = { false }).isEmpty())
        assertEquals(0, burns.count)
    }

    @Test
    fun lockingCutsTheBurn() {
        show(note(1, 1_000), note(2, 1_000))
        leave(1_000)
        assertNotNull(burns.of(1))
        rule.runOnUiThread { burns.clear() }
        repeat(3) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeByFrame()
        }
        assertNull(burns.of(1))
        assertNull(burns.of(2))
        assertTrue(shown.isEmpty())
    }

    @Test
    fun onTheBoardTheCardBurnsAndIsGone() {
        waitForVault(app)
        AppLockSession.unlock()
        val id = offMain {
            app.repository.createNewNote().also {
                app.repository.saveNote(it, "Due", "#CBE1F5", listOf(NoteLineEntity(noteId = it, text = "text")))
            }
        }
        val model = stopAtEnd(MainBoardViewModel(app.repository))
        rule.setContent { PaperTabsTheme { PaperSheetProvider(pill = true) { MainBoardScreen(model, {}, {}) } } }
        rule.waitFor { model.uiState.value.notes.size == 1 }
        rule.waitForIdle()
        val place = rule.onNodeWithText("Due").fetchSemanticsNode().boundsInRoot
        fun paper() = rule.onRoot().captureToImage().toPixelMap()[place.left.toInt() + 6, place.center.y.toInt()]
        fun Color.isLike(other: Color) = listOf(red - other.red, green - other.green, blue - other.blue).all { abs(it) < 0.05f }
        offMain { app.repository.setDestruct(id, System.currentTimeMillis() + 3_600_000, 0) }
        waitUntil("armed", timeoutMs = 60_000) { model.uiState.value.notes.singleOrNull()?.note?.destructAt != null }
        rule.waitForIdle()
        val before = paper()
        rule.mainClock.autoAdvance = false
        offMain { app.repository.selfDestruct(id, System.currentTimeMillis() + 7_200_000) }
        waitUntil("due", timeoutMs = 60_000) { model.uiState.value.isLoaded && model.uiState.value.notes.isEmpty() }
        repeat(3) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeByFrame()
        }
        assertTrue(before.isLike(paper()))
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertFalse(before.isLike(paper()))
        rule.onNodeWithText("Due").assertDoesNotExist()
        assertFalse(offMain { app.repository.getNoteRow(id) != null })
    }
}
