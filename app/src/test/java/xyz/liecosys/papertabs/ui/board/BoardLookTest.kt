package xyz.liecosys.papertabs.ui.board

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.observeAllNotes
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitFor
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardLookTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    private lateinit var model: MainBoardViewModel

    @Before
    fun unlock() {
        waitForVault(app)
        AppLockSession.unlock()
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun board(count: Int, pinned: Int, others: Int = 0): List<Long> {
        val ids = offMain {
            List(count) { n ->
                app.repository.createNewNote().also { id ->
                    app.repository.saveNote(id, "Note $n", "#F6F2B8", listOf(NoteLineEntity(noteId = id, text = "milk")))
                    if (n < pinned) app.repository.setPinned(id, true)
                }
            }
        }
        model = stopAtEnd(MainBoardViewModel(app.repository))
        rule.setContent { PaperTabsTheme { PaperSheetProvider { MainBoardScreen(model, {}, {}) } } }
        rule.waitFor { model.uiState.value.notes.size == count + others }
        rule.waitForIdle()
        return ids
    }

    @Test
    fun pinnedNotesHaveALabelAndTheGapsAreEven() {
        board(6, pinned = 2)
        rule.onNodeWithText("Pinned").assertIsDisplayed()
        val label = rule.onNodeWithText("Pinned").fetchSemanticsNode().boundsInRoot.top
        listOf("Note 0", "Note 1", "Note 2").forEach {
            assertTrue(it, rule.onNodeWithText(it, substring = true).fetchSemanticsNode().boundsInRoot.top > label)
        }
    }

    @Test
    fun allCardsLeanTheSameWay() {
        assertTrue((1L..8L).all { cardSource(it, "#F6F2B8").tilt < 0f })
    }

    @Test
    fun theOtherNotesHaveALabelBelowThePinnedOnes() {
        board(4, pinned = 2)
        val label = rule.onNode(hasText("No folder") and isHeading()).fetchSemanticsNode().boundsInRoot
        listOf("Note 0", "Note 1").forEach { assertTrue(it, cardOf(it).bottom <= label.top) }
        listOf("Note 2", "Note 3").forEach { assertTrue(it, cardOf(it).top >= label.bottom) }
    }

    @Test
    fun notesInAFolderStandUnderItsNameAndDraggingStaysThere() {
        val (inside, alsoInside, outside) = offMain {
            val work = app.repository.createFolder("Work")
            listOf("In A" to work, "In B" to work, "Free" to null).map { (title, folder) ->
                app.repository.createNewNote(folder).also {
                    app.repository.saveNote(it, title, "#F6F2B8", listOf(NoteLineEntity(noteId = it, text = "milk")))
                }
            }
        }
        board(1, pinned = 1, others = 3)
        val work = rule.onNode(hasText("Work") and isHeading()).fetchSemanticsNode().boundsInRoot
        val others = rule.onNode(hasText("No folder") and isHeading()).fetchSemanticsNode().boundsInRoot
        assertTrue(cardOf("Note 0").bottom <= work.top)
        listOf("In A", "In B").forEach { assertTrue(it, cardOf(it).top >= work.bottom && cardOf(it).bottom <= others.top) }
        assertTrue(cardOf("Free").top >= others.bottom)

        val shown = listOf(alsoInside, inside, outside)
        rule.runOnIdle { model.placeNoteInDrag(inside, outside, shown) }
        assertEquals(null, model.placing.value)
        rule.runOnIdle { model.placeNoteInDrag(inside, alsoInside, shown); model.commitPlace(inside) }
        rule.waitFor { model.placing.value == null }
        val stored = offMain { app.repository.observeAllNotes().first() }.map { it.note }.associateBy { it.id }
        fun place(id: Long) = stored.getValue(id).let { it.placedAt ?: it.updatedAt }
        assertTrue(place(inside) > place(alsoInside))
        assertEquals(null, stored.getValue(outside).placedAt)
        rule.runOnIdle { model.moveNoteInDrag(inside, outside) }
        rule.waitForIdle()
        assertTrue(cardOf("In A").bottom <= rule.onNode(hasText("No folder") and isHeading()).fetchSemanticsNode().boundsInRoot.top)
    }

    @Test
    fun onlyPinnedNotesNeedNoSecondLabel() {
        board(2, pinned = 2)
        rule.onNode(hasText("No folder") and isHeading()).assertDoesNotExist()
    }

    private fun cardOf(title: String) = rule.onNodeWithText(title, substring = true).fetchSemanticsNode().boundsInRoot

    @Test
    fun cardsInTheGridHaveOneSizeAndInTheListTheirOwn() {
        offMain {
            app.repository.createNewNote().also { id ->
                app.repository.saveNote(id, "Long", "#F6F2B8", List(12) { NoteLineEntity(noteId = id, text = "row $it", lineOrder = it) })
            }
        }
        board(1, pinned = 0, others = 1)
        assertEquals(cardOf("Note 0").height, cardOf("Long").height, 12f)
        try {
            rule.runOnIdle { AppSettings.isListView.set(app, true) }
            rule.waitForIdle()
            assertTrue(cardOf("Long").height > cardOf("Note 0").height * 1.5f)
        } finally {
            AppSettings.isListView.set(app, false)
        }
    }

    @Test
    fun goingBackInTheMenuNeverShowsItsTitleTwiceOrJumps() {
        board(2, pinned = 0)
        rule.onNodeWithContentDescription("More options").performClick()
        rule.waitForIdle()
        fun title() = rule.onAllNodesWithText("Sort and filter").fetchSemanticsNodes()
        val home = title().single().boundsInRoot
        rule.onNodeWithText("Sort and filter").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Sort and filter").performClick()
        repeat(40) {
            rule.mainClock.advanceTimeByFrame()
            assertEquals(home.left, title().single().boundsInRoot.left, 1f)
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(home, title().single().boundsInRoot)
        rule.onNodeWithText("Select notes").assertIsDisplayed()
    }

    @Test
    fun withoutPinnedNotesThereIsNoLabel() {
        board(2, pinned = 0)
        rule.onNodeWithText("Pinned").assertDoesNotExist()
    }

    @Test
    fun pinnedAndOtherNotesDoNotMixWhileDragging() {
        val ids = board(4, pinned = 2)
        rule.runOnIdle { model.moveNoteInDrag(ids[0], ids[3]) }
        rule.waitForIdle()
        assertEquals(setOf(ids[0], ids[1]), model.uiState.value.notes.take(2).map { it.note.id }.toSet())
    }

    private fun note(lines: List<String>, title: String = "Shopping", type: String = NoteLineEntity.TYPE_CHECKBOX) = NoteWithLines(
        NoteEntity(id = 7, title = title, colorHex = "#F6F2B8"),
        lines.mapIndexed { n, text ->
            NoteLineEntity(
                id = n + 1L,
                noteId = 7,
                text = text,
                lineType = type,
                isChecklist = type == NoteLineEntity.TYPE_CHECKBOX,
                lineOrder = n
            )
        }
    )

    private fun heightOf(note: NoteWithLines): Int =
        NotePicture(app, note, PictureColors(note.note.colorHex)).drawn().run { height.also { recycle() } }

    @Test
    fun aLongNoteBecomesAPictureThatStopsInTime() {
        val heights = listOf(
            heightOf(note(List(60) { "item $it" })),
            heightOf(note(List(5_000) { "item $it" })),
            heightOf(note(listOf("word ".repeat(4_000)), type = NoteLineEntity.TYPE_TEXT))
        )
        assertTrue("$heights", heights.all { it in 2_800..3_200 })
        val short = heightOf(note(listOf("milk")))
        assertTrue("$short", short < 520)
    }

    @Test
    fun theSharedPictureBringsAPreview() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        offMain { NoteSharing.shareNoteAsPng(activity, note(listOf("milk"))) }
        val chooser = shadowOf(activity).nextStartedActivity
        val sent = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("Shopping", sent.getStringExtra(Intent.EXTRA_TITLE))
        assertEquals(sent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java), sent.clipData!!.getItemAt(0).uri)
        assertFalse(sent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0)
    }
}
