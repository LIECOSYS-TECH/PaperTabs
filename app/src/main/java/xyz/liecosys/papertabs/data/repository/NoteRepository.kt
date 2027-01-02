// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import android.content.Context
import androidx.room.withTransaction
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureLine
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.placesAfterMove
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.widget.EditorWidgetRefresh
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

private const val DELIVERY_MS = 10_000L

class NewNote(
    val title: String,
    val lines: List<QuickCaptureLineInput>,
    val colorHex: String? = null,
    val folderId: Long? = null,
    val isPinned: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

enum class NotesGo { ToUnfiled, ToParent, ToTrash }

class NoteRepository(
    internal val database: PaperTabsDatabase,
    internal val noteDao: NoteDao,
    internal val appContext: Context
) {
    val saves = SaveTracker()
    val drafts = QuickDrafts(noteDao, appContext)

    fun text(id: Int, vararg args: Any): String = appContext.getString(id, *args)

    fun quantityText(id: Int, count: Int): String = appContext.resources.getQuantityString(id, count, count)

    internal val vault: NoteCryptoVault by lazy { NoteCryptoVault.getInstance(appContext) }
    internal val boardReading = Mutex()

    suspend fun getActiveNoteCountOnce(): Int = withContext(Dispatchers.IO) {
        noteDao.getActiveNoteCountOnce()
    }

    suspend fun isEmpty(): Boolean = withContext(Dispatchers.IO) {
        noteDao.getActiveNoteCountOnce() == 0 && noteDao.getTrashedNoteCountOnce() == 0 && noteDao.getAllFoldersOnce().isEmpty()
    }

    suspend fun getTrashedNoteCountOnce(): Int = withContext(Dispatchers.IO) {
        noteDao.getTrashedNoteCountOnce()
    }

    suspend fun hasAnyLockedNotesOrTrash(): Boolean = withContext(Dispatchers.IO) {
        noteDao.hasAnyLockedNotesOrTrash()
    }

    suspend fun isNoteLocked(noteId: Long): Boolean = withContext(Dispatchers.IO) {
        noteDao.isNoteLocked(noteId) ?: false
    }

    suspend fun lockOf(noteId: Long): Boolean? = noteDao.isNoteLocked(noteId)

    fun observeNote(noteId: Long): Flow<NoteEntity?> = noteDao.observeNote(noteId).distinctUntilChanged()

    suspend fun getNoteRow(noteId: Long): NoteEntity? = noteDao.getNote(noteId)

    class SeenLine(val id: Long, val text: String, val isChecked: Boolean, val picture: String?)

    suspend fun saveNote(
        noteId: Long,
        title: String,
        colorHex: String,
        lines: List<NoteLineEntity>,
        updatedAt: Long = System.currentTimeMillis(),
        seen: List<SeenLine>? = null,
        onUnseen: () -> Unit = {}
    ): List<Long> = withContext(Dispatchers.Default) {
        val sourceLines = splitLongLines(lines).ifEmpty {
            listOf(NoteLineEntity(noteId = noteId, text = "", isChecklist = false, isChecked = false, lineOrder = 0))
        }
        val lineIds = database.withTransaction {
            val locked = noteDao.isNoteLocked(noteId) == true
            val stored = noteDao.getLinesForNote(noteId)
            val storedById = stored.associateBy { it.id }
            val storedTitle = noteDao.getNoteTitle(noteId)
            val newTitle = titleToStore(noteId, title)
            val seenById = seen?.associateBy { it.id }.orEmpty()
            var hasUnseen = false
            val given = sourceLines.map { line ->
                val row = storedById[line.id]
                val known = seenById[line.id]
                val before = row?.text
                val unchanged = before != null && (PictureLine.blobOf(before) == null) == (line.picture == null) &&
                    isStoredAs(noteId, before, line.picture ?: line.text, locked)
                val isNewerHere = !unchanged && before != null && known != null && known.text == line.text &&
                    known.picture == line.picture &&
                    (before.isEmpty() || isWrapped(before) == locked)
                val isTickedHere = row != null && known != null && row.isChecklist && line.isChecklist &&
                    known.isChecked == line.isChecked && row.isChecked != line.isChecked
                hasUnseen = hasUnseen || isNewerHere || isTickedHere
                line.copy(
                    text = if (before != null && (unchanged || isNewerHere)) before else encryptLine(noteId, line, locked),
                    isChecked = if (isTickedHere) !line.isChecked else line.isChecked
                )
            }
            val givenBlobs = given.mapNotNullTo(HashSet()) { PictureLine.blobOf(it.text) }
            val givenIds = given.mapTo(HashSet()) { it.id }
            val added = if (seen == null) emptyList() else stored.filter { row ->
                row.id !in seenById && row.id !in givenIds && PictureLine.blobOf(row.text).let { it == null || it !in givenBlobs }
            }
            val newLines = withAdded(given, added, stored)
            val isEdit = newTitle != storedTitle || !holdsTheSame(stored, newLines)
            val ids = noteDao.saveNoteWithLines(
                noteId = noteId,
                encryptedTitle = newTitle,
                colorHex = colorHex,
                updatedAt = if (isEdit) updatedAt else noteDao.getUpdatedAt(noteId) ?: updatedAt,
                lines = newLines,
                stored = stored
            ).ifEmpty { throw NoteGoneException() }
            if (hasUnseen || added.isNotEmpty()) onUnseen()
            val addedIds = added.mapTo(HashSet()) { it.id }
            ids.filterNot { it in addedIds }
        }
        EditorWidgetRefresh.noteSaved(appContext, noteId)
        lineIds
    }

    private fun withAdded(given: List<NoteLineEntity>, added: List<NoteLineEntity>, stored: List<NoteLineEntity>): List<NoteLineEntity> {
        if (added.isEmpty()) return given
        val rows = given.toMutableList()
        val before = stored.zipWithNext { a, b -> b.id to a.id }.toMap()
        added.forEach { line ->
            val previous = before[line.id]
            val at = if (previous == null) 0 else rows.indexOfFirst { it.id == previous } + 1
            rows.add(if (previous != null && at == 0) rows.size else at, line)
        }
        return rows
    }

    suspend fun deliverWaiting() {
        VoiceInbox.deliverNow(appContext as PaperTabsApp)
        saves.awaitIdle(DELIVERY_MS)
    }

    fun countWaiting(): Int = VoiceInbox.blobs(appContext).size

    suspend fun lastEditOf(noteId: Long): Long? = noteDao.getUpdatedAt(noteId)

    private fun holdsTheSame(stored: List<NoteLineEntity>, lines: List<NoteLineEntity>): Boolean {
        val before = stored.sortedBy { it.lineOrder }
        return before.size == lines.size && before.indices.all { index ->
            val old = before[index]
            val new = lines[index]
            old.id == new.id && old.text == new.text && old.isChecked == new.isChecked &&
                old.isChecklist == new.isChecklist && old.lineType == new.lineType && old.isIndented == new.isIndented
        }
    }

    suspend fun setPinned(noteId: Long, isPinned: Boolean) {
        noteDao.setPinned(noteId, isPinned)
        PaperNoteWidgetUpdater.request(appContext)
    }

    val reminders = NoteReminders(noteDao, appContext, this)

    suspend fun checkReminders() = reminders.check()

    suspend fun setReminderByUser(noteId: Long, plan: ReminderPlan?) = reminders.setByUser(noteId, plan)

    suspend fun ringNextTime(note: NoteEntity) = reminders.ringNextTime(note)

    suspend fun reminderCameDue(note: NoteEntity) = reminders.cameDue(note)

    suspend fun snoozeCameDue(note: NoteEntity) = reminders.snoozeCameDue(note)

    suspend fun snoozeReminder(noteId: Long, until: Long, about: Long?) = reminders.snooze(noteId, until, about)

    suspend fun cancelSnooze(noteId: Long) = reminders.cancelSnooze(noteId)

    suspend fun finishReminder(noteId: Long, about: Long?) = reminders.finish(noteId, about)

    val pictures = PictureStore(appContext)
    internal val holders: MutableSet<PictureHolder> = ConcurrentHashMap.newKeySet()
    internal val burned: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    internal suspend fun allOrNone(noteIds: List<Long>, write: suspend (List<Long>) -> Unit) =
        database.withTransaction { noteIds.chunked(500).forEach { write(it) } }

    suspend fun bulkSetPinned(noteIds: List<Long>, isPinned: Boolean) {
        if (noteIds.isEmpty()) return
        allOrNone(noteIds) { noteDao.bulkSetPinned(it, isPinned) }
        PaperNoteWidgetUpdater.request(appContext)
    }

    suspend fun bulkUpdateColor(noteIds: List<Long>, colorHex: String) {
        if (noteIds.isEmpty()) return
        allOrNone(noteIds) { noteDao.bulkUpdateColor(it, colorHex) }
        PaperNoteWidgetUpdater.request(appContext)
    }

    suspend fun setLineChecked(noteId: Long, lineId: Long, isChecked: Boolean, keepsPlace: Boolean = false): Boolean {
        val isSaved = noteDao.setLineChecked(
            noteId, lineId, isChecked, AppSettings.autoSortChecked.value, System.currentTimeMillis(), keepsPlace
        )
        if (isSaved) PaperNoteWidgetUpdater.updateAll(appContext)
        return isSaved
    }

    suspend fun updateBoardOrder(orderedNoteIds: List<Long>, movedAmong: List<Long> = orderedNoteIds) {
        if (movedAmong.isEmpty()) return
        val places = movedAmong.chunked(500).flatMap { noteDao.getSortOrders(it) }.map { it.sortOrder }.sorted()
        val canSwap = places.size == movedAmong.size && places.zipWithNext().all { (a, b) -> a < b }
        val orders = if (canSwap) movedAmong.zip(places) else orderedNoteIds.mapIndexed { index, id -> id to index }
        noteDao.updateSortOrders(orders)
        PaperNoteWidgetUpdater.request(appContext)
    }

    suspend fun placeAmongEdited(noteId: Long, order: List<Long>) {
        database.withTransaction {
            val places = order.chunked(500).flatMap { noteDao.getEditPlaces(it) }.associate { it.id to it.place }
            placesAfterMove(noteId, order.filter { it in places }, places).forEach { (id, place) -> noteDao.setPlacedAt(id, place) }
        }
        PaperNoteWidgetUpdater.request(appContext)
    }
}

internal class PictureHolder {
    val blobs: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val wanted: MutableSet<String> = ConcurrentHashMap.newKeySet()
}

internal class Retouch(val picture: Picture, val isCrop: Boolean)

internal fun String.folderName() = substringAfterLast('\n')

internal fun String.outerFolder() = substringBeforeLast('\n', "").ifBlank { null }

internal fun String.withMoments(renamed: Map<String, String>): String {
    val picture = if (renamed.isEmpty()) null else Picture.read(this)
    val voice = picture?.voice?.takeIf { it.moments.isNotEmpty() } ?: return this
    return picture.copy(voice = voice.copy(moments = voice.moments.mapKeys { renamed[it.key] ?: it.key })).write()
}
