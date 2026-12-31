package xyz.liecosys.papertabs.ui.board

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en")
class BoardOrderTest {
    private fun note(id: Long, title: String = "", edited: Long = id, made: Long = id, pinned: Boolean = false, color: String = "#CBE1F5") =
        NoteWithLines(
            NoteEntity(id = id, title = title, updatedAt = edited, createdAt = made, isPinned = pinned, colorHex = color),
            emptyList()
        )

    private fun List<NoteWithLines>.ids(sort: BoardSortMode, just: JustEdited? = null) = inOrderOf(sort, true, just).map { it.note.id }

    @Test
    fun theLastEditedNoteIsOnTopBelowThePinnedOnesWhichStayPut() {
        val stored = listOf(
            note(1, edited = 5, pinned = true),
            note(2, edited = 90, pinned = true),
            note(3, edited = 10),
            note(4, edited = 40),
            note(5, edited = 20)
        )
        assertEquals(listOf(1L, 2L, 4L, 5L, 3L), stored.ids(BoardSortMode.NEWEST))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), stored.ids(BoardSortMode.NEWEST, JustEdited(3, 50)))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), stored.ids(BoardSortMode.MANUAL))
        assertEquals(BoardSortMode.NEWEST, BoardSortMode.of(""))
    }

    @Test
    fun titlesFollowTheAlphabetAndUntitledNotesComeLast() {
        val stored = listOf(note(1), note(2, "zoo"), note(3, "\u00C4pfel"), note(4, "Birne"), note(5, "apple"))
        assertEquals(listOf(3L, 5L, 4L, 2L, 1L), stored.ids(BoardSortMode.TITLE_AZ))
    }

    @Test
    fun coloursFollowTheDots() {
        val stored = listOf(note(1, color = "#DFC2E6"), note(2, color = "#F6F2B8"), note(3, color = "#CBE1F5"), note(4, color = "#C8E6CE"))
        assertEquals(listOf(3L, 2L, 4L, 1L), stored.ids(BoardSortMode.COLOR))
    }

    @Test
    fun dateCreatedDoesNotCareAboutEdits() {
        assertEquals(listOf(2L, 1L), listOf(note(1, edited = 99, made = 1), note(2, edited = 2, made = 2)).ids(BoardSortMode.CREATED))
    }

    private val work = FolderEntity(id = 1, name = "Work")
    private val home = FolderEntity(id = 2, name = "Home")
    private val inWork = FolderEntity(id = 3, name = "Ideas", parentId = 1)

    private fun inFolder(id: Long, folder: Long?, pinned: Boolean = false) =
        NoteWithLines(NoteEntity(id = id, title = "", folderId = folder, isPinned = pinned), emptyList())

    @Test
    fun everyFolderHasASectionBetweenPinnedAndOthers() {
        val notes = listOf(
            inFolder(1, 2, pinned = true),
            inFolder(2, null),
            inFolder(3, 2),
            inFolder(4, 3),
            inFolder(5, 1),
            inFolder(6, 2),
            inFolder(7, 99)
        )
        val sections = sectionsOf(notes, listOf(work, home, inWork))
        assertEquals(listOf("pinned", "folder-1", "folder-3", "folder-2", "others"), sections.map { it.key })
        assertEquals(
            listOf(listOf(1L), listOf(5L), listOf(4L), listOf(3L, 6L), listOf(2L, 7L)),
            sections.map { part -> part.notes.map { it.note.id } }
        )
        assertEquals(listOf(1, 3, 5, 7, 8, 10, 11), (0..6).map(sections::placeOf))
    }

    @Test
    fun oneSectionNeedsALabelOnlyIfItSaysSomething() {
        assertEquals(listOf(false), sectionsOf(listOf(inFolder(1, null)), listOf(work)).map { it.hasLabel })
        assertEquals(listOf(true), sectionsOf(listOf(inFolder(1, 1)), listOf(work)).map { it.hasLabel })
        assertEquals(listOf(false), sectionsOf(listOf(inFolder(1, 1)), listOf(work), openFolderId = 1).map { it.hasLabel })
        assertEquals(
            listOf(true, true),
            sectionsOf(listOf(inFolder(1, 1), inFolder(2, 3)), listOf(work, inWork), openFolderId = 1).map { it.hasLabel }
        )
        assertEquals(listOf(0, 1), (0..1).map(sectionsOf(listOf(inFolder(1, null), inFolder(2, null)), emptyList())::placeOf))
    }
}
