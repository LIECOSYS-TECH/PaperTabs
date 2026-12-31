package xyz.liecosys.papertabs.ui.board

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines

class BoardSearchTest {
    private fun note(id: Long, title: String, text: String = "", folder: Long? = null, locked: Boolean = false, reminder: Long? = null) =
        NoteWithLines(
            NoteEntity(id = id, title = title, folderId = folder, isLocked = locked, reminderAt = reminder),
            listOf(NoteLineEntity(id = id, noteId = id, text = text))
        )

    @Test
    fun fastTypingSearchesOnceForTheWholeWord() = runBlocking {
        val typed = MutableStateFlow("")
        val seen = mutableListOf<SearchHits>()
        val job = launch {
            searchHits(
                typed,
                MutableStateFlow(listOf(note(1, "Milk"), note(2, "x", "more milk"), note(3, "Mint"))),
                MutableStateFlow(false)
            ).toList(seen)
        }
        withTimeout(5_000) { while (seen.isEmpty()) yield() }
        "milk".indices.forEach { typed.value = "milk".take(it + 1); yield() }
        withTimeout(5_000) { while (seen.last().query != "milk") delay(5) }
        job.cancel()
        assertEquals(listOf("", "milk"), seen.map { it.query })
        assertEquals(setOf(1L, 2L), seen.last().noteIds)
    }

    @Test
    fun aSearchDuringThePreviewSaysThatItIsNotDone() = runBlocking {
        val half = note(1, "Milk").apply { isPreview = true }
        val notes = MutableStateFlow(listOf(half))
        val hits = searchHits(MutableStateFlow("bread"), notes, MutableStateFlow(false))
        assertTrue(hits.first { it.query == "bread" }.isStillLoading)
        notes.value = listOf(note(1, "Milk", "bread"))
        val done = hits.first { it.query == "bread" && !it.isStillLoading }
        assertEquals(setOf(1L), done.noteIds)
    }

    @Test
    fun aLockedNoteIsFoundByItsTitleOnlyIfThatShows() {
        val locked = note(1, "Diary", "secret", locked = true)
        assertTrue(locked.isFoundBy("diary", hideLockedTitles = false))
        assertEquals(false, locked.isFoundBy("diary", hideLockedTitles = true))
        assertEquals(false, locked.isFoundBy("secret", hideLockedTitles = false))
    }

    @Test
    fun aFolderCountsItsSubfolders() {
        val folders = listOf(
            FolderEntity(id = 1, name = "Work"),
            FolderEntity(id = 2, name = "Bills", parentId = 1),
            FolderEntity(id = 3, name = "Home")
        )
        val counts = NoteCounts.of(
            listOf(note(1, "a", folder = 1), note(2, "b", folder = 2), note(3, "c", reminder = 5), note(4, "d", folder = 2)),
            folders
        )
        assertEquals(NoteCounts(mapOf(1L to 3, 2L to 2), unfiled = 1, withTime = 1), counts)
    }

    @Test
    fun anAccentAloneFindsNothing() = runBlocking {
        val hits = searchHits(MutableStateFlow("\u0301"), MutableStateFlow(listOf(note(1, "Milk", "bread"))), MutableStateFlow(false))
        assertEquals(emptySet<Long>(), hits.first().noteIds)
    }
}
