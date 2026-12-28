// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import java.io.File
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureLine
import xyz.liecosys.papertabs.data.pictures.PictureStore
import java.util.concurrent.ConcurrentHashMap
import xyz.liecosys.papertabs.data.local.newUuid
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import xyz.liecosys.papertabs.data.placesAfterMove
import xyz.liecosys.papertabs.data.nextCopyTitle
import xyz.liecosys.papertabs.widget.WidgetTextRenderer
import xyz.liecosys.papertabs.ui.board.RestoreChoice
import xyz.liecosys.papertabs.data.security.BackupNoteDto
import xyz.liecosys.papertabs.data.cleanLine
import xyz.liecosys.papertabs.data.TextLimits
import kotlinx.coroutines.NonCancellable
import xyz.liecosys.papertabs.data.security.LockedKeyException
import android.content.Context
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.local.NoteInFolder
import xyz.liecosys.papertabs.data.local.OldDetails
import xyz.liecosys.papertabs.data.local.OversizedLine
import xyz.liecosys.papertabs.data.local.VaultCanaryEntity
import xyz.liecosys.papertabs.data.local.WideRows
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.widget.EditorWidgetRefresh
import androidx.room.withTransaction
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.security.BackupCryptoManager
import xyz.liecosys.papertabs.data.security.BackupPayload
import xyz.liecosys.papertabs.data.security.DecryptResult
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import java.time.ZoneId
import xyz.liecosys.papertabs.reminder.DestructWarning
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.withContext

class NewNote(
    val title: String,
    val lines: List<NoteRepository.QuickCaptureLineInput>,
    val colorHex: String? = null
)

enum class NotesGo { ToUnfiled, ToParent, ToTrash }

class NoteRepository(
    private val database: PaperTabsDatabase,
    private val noteDao: NoteDao,
    private val appContext: Context
) {
    val saves = SaveTracker()
    val drafts = QuickDrafts(noteDao, appContext)

    fun text(id: Int, vararg args: Any): String = appContext.getString(id, *args)
    fun quantityText(id: Int, count: Int): String = appContext.resources.getQuantityString(id, count, count)

    private val vault: NoteCryptoVault by lazy { NoteCryptoVault.getInstance(appContext) }

    private fun decryptCached(stored: String, aad: String): DecryptResult {
        if (stored.isEmpty()) return vault.decryptChecked(stored, aad)
        val key = DecryptCache.keyOf(aad, stored)
        DecryptCache.get(key)?.let { return DecryptResult.Success(it) }
        val res = vault.decryptChecked(stored, aad)
        if (res is DecryptResult.Success) DecryptCache.put(key, res.text)
        return res
    }

    private class ReadLine(val line: NoteLineEntity, val failed: Boolean = false, val sealed: Boolean = false)

    private fun NoteLineEntity.holding(stored: String, plain: String) =
        if (PictureLine.blobOf(stored) == null) copy(text = plain) else copy(text = "", picture = plain)

    private fun decryptLine(noteId: Long, line: NoteLineEntity): ReadLine {
        val aad = "note:$noteId:line"
        val inner = unwrapLineToVault(noteId, line.text)
            ?: return ReadLine(line.copy(text = ""), failed = true, sealed = true)
        return when (val res = decryptCached(PictureLine.body(inner), aad)) {
            is DecryptResult.Success -> ReadLine(line.holding(inner, res.text))
            is DecryptResult.Failure -> ReadLine(line.copy(text = ""), failed = true)
        }
    }

    private suspend fun decryptNote(item: NoteWithLines): NoteWithLines = coroutineScope {
        val noteId = item.note.id
        val title = decryptCached(item.note.title, "note:$noteId:title")
        val read = item.lines.chunked(DECRYPT_CHUNK)
            .map { chunk -> async(Dispatchers.Default) { chunk.map { decryptLine(noteId, it) } } }
            .awaitAll()
            .flatten()
        item.copy(
            note = item.note.copy(title = (title as? DecryptResult.Success)?.text.orEmpty()),
            lines = read.map { it.line }
        ).apply {
            isDamaged = item.isDamaged
            hasLostText = title is DecryptResult.Failure || read.any { it.failed }
            hasDecryptError = isDamaged || hasLostText
            isSealed = read.any { it.sealed }
            goneFolder = goneFolderOf(item.note)
        }
    }

    private fun goneFolderOf(note: NoteEntity): String? {
        val stored = note.trashedFolderName?.takeIf { note.folderId == null } ?: return null
        return (decryptCached(stored, "note:${note.id}:folder") as? DecryptResult.Success)?.text?.ifBlank { null }
    }

    private fun previewNote(item: NoteWithLines): NoteWithLines {
        val noteId = item.note.id
        var written = 0
        val lines = item.sortedLines().map { line ->
            if (line.text.isEmpty()) return@map line
            if (item.note.isLocked) return@map line.copy(text = "")
            if (written >= PREVIEW_LINES && PictureLine.blobOf(line.text) == null) return@map line.copy(text = NOT_READ_YET)
            decryptLine(noteId, line).line.also { if (it.text.isNotBlank()) written++ }
        }
        val title = decryptCached(item.note.title, "note:$noteId:title")
        return item.copy(
            note = item.note.copy(title = (title as? DecryptResult.Success)?.text.orEmpty()),
            lines = lines
        ).apply {
            isPreview = item.lines.size > PREVIEW_LINES
            isDamaged = item.isDamaged
            hasDecryptError = isDamaged
        }
    }

    private fun readForBoard(item: NoteWithLines, before: ReadyNote?): NoteWithLines {
        if (before != null && before.stored == item && !item.isDamaged) return before.shown
        val noteId = item.note.id
        val title = if (before != null && before.stored.note.title == item.note.title) {
            before.shown.note.title
        } else {
            (decryptCached(item.note.title, "note:$noteId:title") as? DecryptResult.Success)?.text
        }
        var hasFailed = title == null
        var isSealed = false
        val lines = item.lines.map { line ->
            if (line.text.isEmpty()) return@map line
            if (item.note.isLocked) {
                isSealed = true
                return@map line.copy(text = "")
            }
            before?.shownAs(line)?.let { return@map it }
            val read = readLine(noteId, line)
            hasFailed = hasFailed || read.failed
            isSealed = isSealed || read.sealed
            read.line
        }
        val shownTitle = title.orEmpty().takeUnless { item.isDamaged && FontStyleStore.hideLockedTitles.value }.orEmpty()
        return NoteWithLines(item.note.copy(title = shownTitle), lines).also {
            it.isDamaged = item.isDamaged
            it.hasDecryptError = item.isDamaged || hasFailed || isSealed
            it.isSealed = isSealed && !item.isDamaged
            it.goneFolder = goneFolderOf(item.note)
        }
    }

    private fun readLine(noteId: Long, line: NoteLineEntity): ReadLine {
        val aad = "note:$noteId:line"
        val inner = unwrapLineToVault(noteId, line.text) ?: return ReadLine(line.copy(text = ""), failed = true, sealed = true)
        val body = PictureLine.body(inner)
        val text = DecryptCache.get(DecryptCache.keyOf(aad, body)) ?: (vault.decryptChecked(body, aad) as? DecryptResult.Success)?.text
        return ReadLine(if (text == null) line.copy(text = "") else line.holding(inner, text), failed = text == null)
    }

    private suspend fun readForBoard(stored: List<NoteWithLines>, ready: ReadyNotes): List<NoteWithLines> = coroutineScope {
        val before = ready.now()
        val read = stored.map { item ->
            async(Dispatchers.Default) { ReadyNote(item, readForBoard(item, before.notes[item.note.id])) }
        }.awaitAll()
        ready.keep(before, read)
        read.map { it.shown }
    }

    private suspend fun decryptNotes(items: List<NoteWithLines>): List<NoteWithLines> = coroutineScope {
        items.map { async(Dispatchers.Default) { decryptNote(it) } }.awaitAll()
    }

    private fun encryptLineText(noteId: Long, text: String, locked: Boolean): String {
        val aad = "note:$noteId:line"
        val inner = vault.encrypt(text, aad)
        if (inner.isNotEmpty()) DecryptCache.put(DecryptCache.keyOf(aad, inner), text)
        return if (locked) LockedNoteVault.wrapChecked(inner, aad) else inner
    }

    private fun encryptLine(noteId: Long, line: NoteLineEntity, locked: Boolean): String {
        val picture = line.picture ?: return encryptLineText(noteId, line.text, locked)
        val blob = requireNotNull(Picture.read(picture)).blob
        return PictureLine.stored(blob, encryptLineText(noteId, picture, locked))
    }

    private fun isWrapped(stored: String) = LockedNoteVault.isWrapped(PictureLine.body(stored))

    private fun unwrapLineToVault(noteId: Long, stored: String): String? {
        if (!isWrapped(stored)) return stored
        val inner = LockedNoteVault.unwrap(PictureLine.body(stored), "note:$noteId:line") ?: return null
        return PictureLine.stored(PictureLine.blobOf(stored), inner)
    }

    suspend fun makeReadable() = withContext(Dispatchers.Default) {
        val prefs = appContext.getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_LINES_ARE_SHORT, false)) return@withContext
        runCatching { splitOversizedLines() }.onSuccess { allShort ->
            if (allShort) prefs.edit().putBoolean(KEY_LINES_ARE_SHORT, true).apply()
        }
    }

    suspend fun tidyUp() = withContext(Dispatchers.IO) {
        runCatching { noteDao.deleteBlankNotes(System.currentTimeMillis() - BLANK_NOTE_MS) }
        runCatching { noteDao.forgetMissingFolders() }
        runCatching { pictures.keepOnly(noteDao.getPictureBlobs().toSet() + VoiceInbox.blobs(appContext), System.currentTimeMillis() - BLANK_NOTE_MS) }
        runCatching {
            File(appContext.cacheDir, CAMERA_FOLDER).listFiles()
                ?.filter { it.lastModified() < System.currentTimeMillis() - BLANK_NOTE_MS }
                ?.forEach { it.delete() }
        }
    }

    suspend fun fillNewFields() = withContext(Dispatchers.Default) {
        runCatching { noteDao.fillMissingUuids() }
        runCatching {
            if (noteDao.getVaultCanary() == null) {
                noteDao.saveVaultCanary(VaultCanaryEntity(canary = vault.newCanary()))
            }
        }
    }

    private suspend fun splitOversizedLines(): Boolean {
        val oversized = noteDao.getOversizedLines(MAX_STORED_CHARS)
        val left = oversized.filterNot { runCatching { splitOversizedLine(it) }.getOrDefault(false) }
        WideRows.windowBytes = if (left.isEmpty()) 0L else left.maxOf { it.length } + WIDE_WINDOW_MARGIN
        return left.isEmpty()
    }

    private suspend fun splitOversizedLine(row: OversizedLine): Boolean {
        val stored = StringBuilder(row.length)
        while (stored.length < row.length) {
            val piece = noteDao.getLineTextPiece(row.id, stored.length + 1, STORED_PIECE_CHARS)
            if (piece.isNullOrEmpty()) return false
            stored.append(piece)
        }
        val inner = unwrapLineToVault(row.noteId, stored.toString()) ?: return false
        if (PictureLine.blobOf(inner) != null) return false
        val text = vault.decryptChecked(inner, "note:${row.noteId}:line")
        if (text !is DecryptResult.Success) return false
        database.withTransaction {
            val line = noteDao.getLineWithoutText(row.id) ?: return@withTransaction
            val locked = noteDao.isNoteLocked(row.noteId) == true
            noteDao.replaceLineWithParts(
                line,
                LongText.split(text.text).map { encryptLineText(row.noteId, it, locked) }
            )
        }
        return true
    }

    private fun splitLongLines(lines: List<NoteLineEntity>): List<NoteLineEntity> {
        if (lines.none { it.text.length > LongText.MAX_LINE_CHARS }) return lines
        return lines.flatMap { line ->
            LongText.split(line.text).also(::announceSplit).mapIndexed { index, part ->
                line.copy(id = if (index == 0) line.id else 0L, text = part, uuid = if (index == 0) line.uuid else null)
            }
        }
    }

    fun announceSplit(parts: List<String>) {
        if (parts.size < 2) return
        PaperSonarController.show(appContext.getString(R.string.long_text_split, parts.size))
    }

    suspend fun migrateLockedNotes(): Int = withContext(Dispatchers.Default) {
        if (!LockedNoteVault.isUnsealed()) return@withContext 0
        splitOversizedLines()
        var changed = 0
        val locked = noteDao.getLockedNotesWithLinesOnce().filterNot { it.isDamaged }
        for (item in locked) {
            val noteId = item.note.id
            val aad = "note:$noteId:line"
            val updates = item.lines.mapNotNull { line ->
                if (line.text.isEmpty() || isWrapped(line.text)) return@mapNotNull null
                val body = PictureLine.body(line.text)
                if (vault.decryptChecked(body, aad) !is DecryptResult.Success) return@mapNotNull null
                val wrapped = LockedNoteVault.wrap(body, aad) ?: return@mapNotNull null
                if (LockedNoteVault.unwrap(wrapped, aad) != body) return@mapNotNull null
                line.copy(text = PictureLine.stored(PictureLine.blobOf(line.text), wrapped))
            }
            if (updates.isEmpty()) continue
            database.withTransaction {
                if (noteDao.isNoteLocked(noteId) == true) {
                    val now = noteDao.getLinesForNote(noteId).associate { it.id to it.text }
                    val before = item.lines.associate { it.id to it.text }
                    val still = updates.filter { now[it.id] == before[it.id] }
                    noteDao.updateLineTexts(still)
                    changed += still.size
                }
            }
        }
        val strays = noteDao.getAllUnlockedNotesWithLinesIncludingTrash().filterNot { it.isDamaged }
        for (item in strays) {
            val noteId = item.note.id
            val updates = item.lines.mapNotNull { line ->
                if (!isWrapped(line.text)) return@mapNotNull null
                val inner = unwrapLineToVault(noteId, line.text) ?: return@mapNotNull null
                line.copy(text = inner)
            }
            if (updates.isEmpty()) continue
            database.withTransaction {
                if (noteDao.isNoteLocked(noteId) == false) {
                    val now = noteDao.getLinesForNote(noteId).associate { it.id to it.text }
                    val before = item.lines.associate { it.id to it.text }
                    val still = updates.filter { now[it.id] == before[it.id] }
                    noteDao.updateLineTexts(still)
                    changed += still.size
                }
            }
        }
        changed
    }

    private val boardReading = Mutex()

    private fun needsPreview(stored: List<NoteWithLines>) =
        DecryptCache.board.now().notes.isEmpty() && stored.sumOf { it.lines.size } > PREVIEW_ABOVE_LINES

    private suspend fun previewsOf(stored: List<NoteWithLines>): List<NoteWithLines> = boardReading.withLock {
        coroutineScope { stored.map { async(Dispatchers.Default) { previewNote(it) } }.awaitAll() }
    }

    suspend fun readBoardAhead() = withContext(Dispatchers.Default) {
        val stored = noteDao.observeAllNotesWithLines().first()
        if (needsPreview(stored)) previewsOf(stored) else boardReading.withLock { readForBoard(stored, DecryptCache.board) }
    }

    fun observeAllNotes(): Flow<List<NoteWithLines>> =
        noteDao.observeAllNotesWithLines()
            .transform { stored ->
                if (needsPreview(stored)) emit(previewsOf(stored))
                emit(boardReading.withLock { readForBoard(stored, DecryptCache.board) })
            }
            .withoutExpired()
            .flowOn(Dispatchers.Default)

    fun observeTrashedNotes(): Flow<List<NoteWithLines>> =
        noteDao.observeTrashedNotesWithLines()
            .map { readForBoard(it, DecryptCache.trash) }
            .withoutExpired()
            .flowOn(Dispatchers.Default)

    suspend fun pictureBlobs(): Set<String> = withContext(Dispatchers.IO) { noteDao.getPictureBlobs().toSet() }

    suspend fun getAllNotesOnce(): List<NoteWithLines> = withContext(Dispatchers.Default) {
        decryptNotes(noteDao.getAllNotesWithLinesOnce())
    }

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

    suspend fun hasAnyLockedNotes(): Boolean = withContext(Dispatchers.IO) {
        noteDao.hasAnyLockedNotesOnce()
    }

    suspend fun isNoteLocked(noteId: Long): Boolean = withContext(Dispatchers.IO) {
        noteDao.isNoteLocked(noteId) ?: false
    }

    suspend fun getNoteWithLines(noteId: Long): NoteWithLines? = withContext(Dispatchers.Default) {
        noteDao.getNoteWithLines(noteId)?.let { decryptNote(it) }
    }

    fun observeNote(noteId: Long): Flow<NoteEntity?> = noteDao.observeNote(noteId).distinctUntilChanged()

    suspend fun getNotesWithTimer(): List<NoteEntity> = withContext(Dispatchers.Default) {
        noteDao.getUpcomingDestructNotes(System.currentTimeMillis())
            .filter { it.deletedAt == null }
            .mapNotNull { getNoteWithLines(it.id)?.note }
    }

    suspend fun getNoteRow(noteId: Long): NoteEntity? = noteDao.getNote(noteId)

    private suspend fun existingFolder(folderId: Long?): Long? = folderId?.takeIf { noteDao.getFolderById(it) != null }

    suspend fun createNewNote(folderId: Long? = null, colorHex: String? = null, asChecklist: Boolean = false): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val newNote = NoteEntity(
            title = "",
            colorHex = colorHex ?: FontStyleStore.defaultNoteColor.value,
            createdAt = now,
            updatedAt = now
        )
        val initialLine = NoteLineEntity(
            noteId = 0L,
            text = "",
            isChecklist = asChecklist,
            isChecked = false,
            lineOrder = 0,
            lineType = if (asChecklist) NoteLineEntity.TYPE_CHECKBOX else NoteLineEntity.TYPE_TEXT
        )
        val newId = database.withTransaction {
            noteDao.insertNoteWithLines(
                newNote.copy(sortOrder = noteDao.getFirstSortOrder(), folderId = existingFolder(folderId)),
                listOf(initialLine)
            )
        }
        PaperNoteWidgetUpdater.request(appContext)
        newId
    }

    data class QuickCaptureLineInput(
        val text: String,
        val lineType: String,
        val isChecked: Boolean = false, val picture: String? = null)

    suspend fun createNoteFromQuickCaptureLines(
        title: String,
        lines: List<QuickCaptureLineInput>,
        colorHex: String,
        folderId: Long? = null
    ): Long = importNotes(listOf(NewNote(title.trim(), lines, colorHex)), folderId).single()

    suspend fun importNotes(notes: List<NewNote>, folderId: Long?): List<Long> = withContext(Dispatchers.Default) {
        if (notes.isEmpty()) return@withContext emptyList()
        val ids = database.withTransaction {
            val folder = existingFolder(folderId)
            val firstOrder = noteDao.getFirstSortOrder() - notes.size + 1
            notes.mapIndexed { index, note -> insertWritten(note, folder, firstOrder + index) }
        }
        PaperNoteWidgetUpdater.request(appContext)
        ids
    }

    private suspend fun insertWritten(note: NewNote, folderId: Long?, sortOrder: Int): Long {
        val now = System.currentTimeMillis()
        val color = note.colorHex ?: FontStyleStore.defaultNoteColor.value
        val id = noteDao.insertNoteWithLines(
            NoteEntity(title = "", colorHex = color, sortOrder = sortOrder, folderId = folderId, createdAt = now, updatedAt = now),
            emptyList()
        )
        val lines = note.lines.ifEmpty { listOf(QuickCaptureLineInput("", NoteLineEntity.TYPE_TEXT)) }.mapIndexed { index, line ->
            val isBox = line.lineType == NoteLineEntity.TYPE_CHECKBOX
            NoteLineEntity(
                noteId = id,
                text = line.text,
                isChecklist = isBox,
                isChecked = isBox && line.isChecked,
                lineOrder = index,
                lineType = line.lineType,
                picture = line.picture
            )
        }
        noteDao.saveNoteWithLines(
            noteId = id,
            encryptedTitle = vault.encrypt(note.title, "note:$id:title"),
            colorHex = color,
            updatedAt = now,
            lines = splitLongLines(lines).map { it.copy(text = encryptLine(id, it, locked = false)) },
            stored = emptyList()
        )
        return id
    }

    suspend fun saveNote(
        noteId: Long,
        title: String,
        colorHex: String,
        lines: List<NoteLineEntity>,
        updatedAt: Long = System.currentTimeMillis()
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
            val newLines = sourceLines.map { line ->
                val before = storedById[line.id]?.text
                val unchanged = before != null && (PictureLine.blobOf(before) == null) == (line.picture == null) &&
                    isStoredAs(noteId, before, line.picture ?: line.text, locked)
                line.copy(text = if (unchanged) before else encryptLine(noteId, line, locked))
            }
            val isEdit = newTitle != storedTitle || !holdsTheSame(stored, newLines)
            noteDao.saveNoteWithLines(
                noteId = noteId,
                encryptedTitle = newTitle,
                colorHex = colorHex,
                updatedAt = if (isEdit) updatedAt else noteDao.getUpdatedAt(noteId) ?: updatedAt,
                lines = newLines,
                stored = stored
            ).ifEmpty { throw NoteGoneException() }
        }
        EditorWidgetRefresh.noteSaved(appContext, noteId)
        lineIds
    }

    suspend fun lastEditOf(noteId: Long): Long? = noteDao.getUpdatedAt(noteId)

    private fun holdsTheSame(stored: List<NoteLineEntity>, lines: List<NoteLineEntity>): Boolean {
        val before = stored.sortedBy { it.lineOrder }
        return before.size == lines.size && before.indices.all { index ->
            val old = before[index]
            val new = lines[index]
            old.id == new.id && old.text == new.text && old.isChecked == new.isChecked &&
                old.isChecklist == new.isChecklist && old.lineType == new.lineType
        }
    }

    private suspend fun titleToStore(noteId: Long, title: String): String {
        val aad = "note:$noteId:title"
        val before = noteDao.getNoteTitle(noteId)
        if (before != null && (decryptCached(before, aad) as? DecryptResult.Success)?.text == title) return before
        return vault.encrypt(title, aad).also { if (it.isNotEmpty()) DecryptCache.put(DecryptCache.keyOf(aad, it), title) }
    }

    private fun isStoredAs(noteId: Long, stored: String, text: String, locked: Boolean): Boolean {
        if (stored.isEmpty() || text.isEmpty()) return stored == text
        if (isWrapped(stored) != locked) return false
        val inner = unwrapLineToVault(noteId, stored) ?: return false
        return (decryptCached(PictureLine.body(inner), "note:$noteId:line") as? DecryptResult.Success)?.text == text
    }

    suspend fun setPinned(noteId: Long, isPinned: Boolean) {
        noteDao.setPinned(noteId, isPinned)
        PaperNoteWidgetUpdater.request(appContext)
    }

    suspend fun setLocked(noteId: Long, isLocked: Boolean) = withContext(Dispatchers.Default) {
        val raw = noteDao.getNoteWithLines(noteId) ?: return@withContext
        if (raw.note.isLocked == isLocked) return@withContext
        if (isLocked && !LockedNoteVault.isUnsealed()) throw LockedKeyException()
        val rewritten = raw.lines.map { line ->
            val inner = unwrapLineToVault(noteId, line.text)
                ?: throw LockedKeyException()
            val body = PictureLine.body(inner)
            line.copy(text = PictureLine.stored(PictureLine.blobOf(inner), if (isLocked) LockedNoteVault.wrapChecked(body, "note:$noteId:line") else body))
        }
        database.withTransaction {
            val now = noteDao.getLinesForNote(noteId).associate { it.id to it.text }
            check(now == raw.lines.associate { it.id to it.text }) { "The note changed meanwhile." }
            noteDao.setLocked(noteId, isLocked)
            noteDao.updateLineTexts(rewritten.filterIndexed { index, line -> line.text != raw.lines[index].text })
        }
        if (isLocked) WidgetTextRenderer.forget()
        PaperNoteWidgetUpdater.updateAll(appContext)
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

    suspend fun setDestruct(noteId: Long, destructAt: Long?, notifyMinutes: Int?) {
        val before = noteDao.getNote(noteId)
        noteDao.setDestruct(noteId, destructAt, notifyMinutes)
        runCatching {
            if (destructAt != null && destructAt > System.currentTimeMillis()) {
                NoteReminderScheduler.scheduleDestruct(appContext, noteId, destructAt, notifyMinutes, warnNowIfLate = true)
            } else {
                NoteReminderScheduler.cancelDestruct(appContext, noteId)
            }
        }.onFailure {
            noteDao.setDestruct(noteId, before?.destructAt, before?.destructNotifyMinutes)
            throw it
        }
        ReminderNotices.cancelDestruct(appContext, noteId)
        PaperNoteWidgetUpdater.request(appContext)
    }

    suspend fun keepNote(noteId: Long, about: Long?): Boolean {
        val destructAt = noteDao.getNote(noteId)?.destructAt ?: return false
        if (about != null && about != destructAt) return false
        setDestruct(noteId, null, null)
        return true
    }

    private fun silence(noteId: Long) {
        NoteReminderScheduler.cancelReminder(appContext, noteId)
        ReminderNotices.cancelReminder(appContext, noteId)
        ReminderNotices.cancelDestruct(appContext, noteId)
    }

    private fun silenceForGood(noteId: Long) {
        silence(noteId)
        NoteReminderScheduler.cancelDestruct(appContext, noteId)
    }

    val pictures = PictureStore(appContext)

    suspend fun forgetPictures(blobs: List<String>) = withContext(Dispatchers.IO) {
        runCatching { pictures.delete(blobs - noteDao.getPictureBlobs().toSet() - VoiceInbox.blobs(appContext)) }
    }

    suspend fun hasPicture(blob: String): Boolean = withContext(Dispatchers.IO) { blob in noteDao.getPictureBlobs() }

    suspend fun addVoice(noteId: Long, written: String, replaces: String? = null): Boolean = withContext(Dispatchers.Default) {
        val voice = Picture.read(written) ?: return@withContext true
        val added = database.withTransaction {
            val locked = noteDao.isNoteLocked(noteId)
            if (locked == null) return@withTransaction null
            if (locked && !LockedNoteVault.isUnsealed()) return@withTransaction false
            val stored = noteDao.getLinesForNote(noteId).sortedBy { it.lineOrder }
            val blobs = stored.map { line -> unwrapLineToVault(noteId, line.text)?.let(PictureLine::blobOf) }
            if (voice.blob in blobs) return@withTransaction true
            val old = replaces?.let { stored.getOrNull(blobs.indexOf(it)) }
            val line = NoteLineEntity(noteId = noteId, text = "", isChecklist = false, isChecked = false, lineOrder = 0, lineType = NoteLineEntity.TYPE_PICTURE, picture = written)
            val sealed = line.copy(text = encryptLine(noteId, line, locked))
            val rows = stored.toMutableList()
            if (old != null) {
                rows[rows.indexOf(old)] = old.copy(text = sealed.text)
            } else {
                val last = stored.lastOrNull()
                val at = if (last != null && last.text.isEmpty()) rows.lastIndex else rows.size
                rows.add(at, sealed)
                if (at == rows.lastIndex) rows.add(line.copy(text = "", lineType = NoteLineEntity.TYPE_TEXT, picture = null))
            }
            noteDao.saveNoteWithLines(
                noteId = noteId,
                encryptedTitle = noteDao.getNoteTitle(noteId) ?: "",
                colorHex = noteDao.getNote(noteId)?.colorHex ?: FontStyleStore.defaultNoteColor.value,
                updatedAt = System.currentTimeMillis(),
                lines = rows.mapIndexed { index, row -> row.copy(lineOrder = index) },
                stored = stored
            )
            true
        }
        if (added == null) {
            importNotes(listOf(NewNote("", listOf(QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = written), QuickCaptureLineInput("", NoteLineEntity.TYPE_TEXT)))), null)
            return@withContext true
        }
        if (added) EditorWidgetRefresh.noteSaved(appContext, noteId)
        added
    }

    private suspend fun forgetDeletedText() = withContext(Dispatchers.IO) { runCatching {
        database.emptyTheLog()
        OldDetails.forgetCopy(appContext, evenNow = true)
    } }

    private val burned: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    fun wasBurned(noteId: Long): Boolean = noteId in burned

    suspend fun selfDestruct(noteId: Long, untilMs: Long = System.currentTimeMillis()): Boolean {
        val destructAt = noteDao.getNote(noteId)?.destructAt ?: return false
        burned += noteId
        val blobs = noteDao.getPictureBlobsOf(listOf(noteId))
        if (noteDao.deleteIfExpired(noteId, untilMs) == 0) {
            burned -= noteId
            return false
        }
        silenceForGood(noteId)
        forgetDeletedText()
        forgetPictures(blobs)
        DestructWarning.sayDeleted(appContext, noteId, destructAt)
        PaperNoteWidgetUpdater.updateAll(appContext)
        return true
    }

    suspend fun cleanupExpiredDestructNotes() {
        noteDao.getExpiredDestructNotes(System.currentTimeMillis()).forEach { selfDestruct(it.id) }
    }

    suspend fun rescheduleTimers() {
        val now = System.currentTimeMillis()
        noteDao.getUpcomingDestructNotes(now).forEach { note ->
            NoteReminderScheduler.scheduleDestruct(appContext, note.id, note.destructAt ?: return@forEach, note.destructNotifyMinutes)
        }
        cleanupExpiredDestructNotes()
    }

    private suspend fun allOrNone(noteIds: List<Long>, write: suspend (List<Long>) -> Unit) =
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

    suspend fun bulkMoveToTrash(noteIds: List<Long>) {
        if (noteIds.isEmpty()) return
        val now = System.currentTimeMillis()
        allOrNone(noteIds) { noteDao.bulkSoftDelete(it, now) }
        noteIds.forEach(::silence)
        PaperNoteWidgetUpdater.request(appContext)
    }

    private suspend fun titlesInUse(): Set<String> = noteDao.getTitles().mapNotNullTo(HashSet()) { note ->
        (decryptCached(note.title, "note:${note.id}:title") as? DecryptResult.Success)?.text
    }

    class Duplicate(val noteId: Long, val hasTimer: Boolean, val leftReminder: Boolean)

    suspend fun duplicateNote(noteId: Long): Duplicate? = withContext(Dispatchers.Default) {
        val source = getNoteWithLines(noteId) ?: return@withContext null
        if (source.hasDecryptError) return@withContext null
        val now = System.currentTimeMillis()
        val newNote = NoteEntity(
            title = "",
            colorHex = source.note.colorHex,
            isPinned = false,
            isLocked = source.note.isLocked,
            folderId = source.note.folderId,
            destructAt = source.note.destructAt,
            destructNotifyMinutes = source.note.destructNotifyMinutes,
            createdAt = now,
            updatedAt = now
        )
        val newId = database.withTransaction {
            val order = noteDao.getNote(noteId)?.sortOrder ?: source.note.sortOrder
            noteDao.makeRoomAfter(order)
            noteDao.insertNoteWithLines(newNote.copy(sortOrder = order + 1), emptyList())
        }
        val copyTitle = if (source.note.title.isBlank()) "" else nextCopyTitle(source.note.title, titlesInUse(), text(R.string.copy_word))
        runCatching {
            saveNote(
                noteId = newId,
                title = copyTitle,
                colorHex = source.note.colorHex,
                lines = source.sortedLines().map { it.copy(id = 0L, noteId = newId, uuid = null) }
            )
        }.onFailure {
            withContext(NonCancellable) { noteDao.permanentlyDeleteById(newId) }
            throw it
        }
        newNote.destructAt?.let {
            NoteReminderScheduler.scheduleDestruct(appContext, newId, it, newNote.destructNotifyMinutes)
        }
        Duplicate(newId, hasTimer = newNote.destructAt != null, leftReminder = source.note.reminderAt != null)
    }

    suspend fun moveToTrash(noteId: Long) {
        noteDao.softDeleteNoteById(noteId, System.currentTimeMillis())
        silence(noteId)
        PaperNoteWidgetUpdater.request(appContext)
    }

    suspend fun restoreFromTrash(noteId: Long): String? {
        val gone = noteDao.getNote(noteId)?.let(::goneFolderOf)
        val same = gone?.let { folderCalled(it) }
        database.withTransaction {
            noteDao.restoreFromTrash(noteId)
            if (same != null) noteDao.fileUnfiled(listOf(noteId), same)
        }
        noteDao.getNote(noteId)?.let { restored ->
            reminders.wake(restored)
            val destructAt = restored.destructAt
            if (destructAt != null && destructAt > System.currentTimeMillis()) {
                NoteReminderScheduler.scheduleDestruct(appContext, noteId, destructAt, restored.destructNotifyMinutes)
            }
        }
        PaperNoteWidgetUpdater.request(appContext)
        return gone.takeIf { same == null }
    }

    private suspend fun folderCalled(name: String): Long? =
        getAllFoldersOnce().firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }?.id

    suspend fun putBackInto(name: String, noteIds: List<Long>) {
        val folderId = folderCalled(name) ?: createFolder(name)
        noteIds.chunked(500).forEach { noteDao.fileUnfiled(it, folderId) }
    }

    suspend fun permanentlyDelete(noteId: Long) {
        silenceForGood(noteId)
        val blobs = noteDao.getPictureBlobsOf(listOf(noteId))
        noteDao.permanentlyDeleteById(noteId)
        forgetDeletedText()
        forgetPictures(blobs)
        PaperNoteWidgetUpdater.request(appContext)
    }

    suspend fun emptyTrash() = deleteForever(noteDao.getTrashedIds())

    suspend fun deleteForever(noteIds: List<Long>) {
        deleteTrashed(noteIds)
        PaperNoteWidgetUpdater.request(appContext)
    }

    suspend fun purgeExpiredTrash(retentionDays: Long = 30L) =
        deleteTrashed(noteDao.getTrashedIds(System.currentTimeMillis() - retentionDays * DAY_MS))

    private suspend fun deleteTrashed(noteIds: List<Long>) {
        if (noteIds.isEmpty()) return
        val blobs = noteDao.getPictureBlobsOf(noteIds)
        noteIds.chunked(500).forEach { ids ->
            ids.forEach(::silenceForGood)
            noteDao.deleteTrashed(ids)
        }
        forgetDeletedText()
        forgetPictures(blobs)
    }

    suspend fun setWidgetLineChecked(noteId: Long, lineId: Long, isChecked: Boolean): Boolean {
        val isSaved = noteDao.setWidgetLineChecked(
            noteId, lineId, isChecked, FontStyleStore.autoSortChecked.value, System.currentTimeMillis()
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

    private fun decryptFolder(folder: FolderEntity): FolderEntity {
        return when (val res = vault.decryptChecked(folder.name, "folder:${folder.id}:name")) {
            is DecryptResult.Success -> folder.copy(name = res.text)
            is DecryptResult.Failure -> folder.copy(name = text(R.string.folder))
        }
    }

    fun observeAllFolders(): Flow<List<FolderEntity>> =
        noteDao.observeAllFolders()
            .map { list -> list.map(::decryptFolder) }
            .flowOn(Dispatchers.Default)

    suspend fun getAllFoldersOnce(): List<FolderEntity> = withContext(Dispatchers.Default) {
        noteDao.getAllFoldersOnce().map(::decryptFolder)
    }

    suspend fun createFolder(name: String, parentId: Long? = null): Long = withContext(Dispatchers.Default) {
        val cleanName = cleanLine(name, TextLimits.FOLDER).trim().ifBlank { text(R.string.new_folder) }
        val resolvedParentId = if (parentId != null) {
            val parent = noteDao.getFolderById(parentId)

            if (parent != null && parent.parentId != null) parent.parentId else parent?.id
        } else {
            null
        }
        val newId = database.withTransaction {
            val order = noteDao.getNextFolderSortOrder()
            val insertedId = noteDao.insertFolder(
                FolderEntity(
                    name = "",
                    parentId = resolvedParentId,
                    sortOrder = order,
                    createdAt = System.currentTimeMillis(),
                    uuid = newUuid()
                )
            )
            val encryptedName = vault.encrypt(cleanName, "folder:$insertedId:name")
            noteDao.updateFolderName(insertedId, encryptedName)
            insertedId
        }
        newId
    }

    suspend fun renameFolder(folderId: Long, newName: String) = withContext(Dispatchers.Default) {
        val cleanName = cleanLine(newName, TextLimits.FOLDER).trim()
        if (cleanName.isBlank()) return@withContext
        val encryptedName = vault.encrypt(cleanName, "folder:$folderId:name")
        noteDao.updateFolderName(folderId, encryptedName)
    }

    suspend fun setFolderOrder(folderIds: List<Long>) = database.withTransaction {
        folderIds.forEachIndexed { index, id -> noteDao.setFolderOrder(id, index) }
    }

    private suspend fun collectFolderSubtreeIds(rootId: Long): List<Long> {
        val all = noteDao.getAllFoldersOnce()
        val result = mutableListOf(rootId)
        val queue = ArrayDeque<Long>()
        queue.add(rootId)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            all.filter { it.parentId == current }.forEach { child ->
                if (child.id !in result) {
                    result.add(child.id)
                    queue.add(child.id)
                }
            }
        }
        return result
    }

    class DeletedFolder internal constructor(
        internal val folders: List<FolderEntity>,
        internal val notes: List<NoteInFolder>,
        internal val trashed: List<Long>
    )

    suspend fun deleteFolder(folderId: Long, notesGo: NotesGo): DeletedFolder = withContext(Dispatchers.IO) {
        val deleted = database.withTransaction {
            val ids = collectFolderSubtreeIds(folderId)
            val folders = noteDao.getAllFoldersOnce().filter { it.id in ids }
            val notes = ids.chunked(500).flatMap { noteDao.getNotesInFolders(it) }
            val target = if (notesGo == NotesGo.ToParent) folders.firstOrNull { it.id == folderId }?.parentId else null
            val trashed = if (notesGo == NotesGo.ToTrash) {
                ids.chunked(500).flatMap { noteDao.getActiveNoteIdsInFolders(it) }
            } else {
                emptyList()
            }
            val now = System.currentTimeMillis()
            trashed.chunked(500).forEach { noteDao.bulkSoftDelete(it, now) }
            if (target == null) rememberFolders(folders, notes)
            ids.chunked(500).forEach { chunk ->
                noteDao.moveNotesToFolder(chunk, target)
                noteDao.deleteFoldersByIds(chunk)
            }
            DeletedFolder(folders, notes, trashed)
        }
        deleted.trashed.forEach(::silence)
        PaperNoteWidgetUpdater.request(appContext)
        deleted
    }

    private suspend fun rememberFolders(folders: List<FolderEntity>, notes: List<NoteInFolder>) {
        val names = folders.associate { folder ->
            folder.id to (vault.decryptChecked(folder.name, "folder:${folder.id}:name") as? DecryptResult.Success)?.text
        }
        val inTrash = notes.map { it.id }.chunked(500).flatMapTo(HashSet()) { noteDao.getTrashedAmong(it) }
        notes.filter { it.id in inTrash }.forEach { note ->
            val name = names[note.folderId]?.ifBlank { null } ?: return@forEach
            noteDao.setTrashedFolderName(note.id, vault.encrypt(name, "note:${note.id}:folder"))
        }
    }

    suspend fun restoreFolder(deleted: DeletedFolder) = withContext(Dispatchers.IO) {
        database.withTransaction {
            deleted.folders.forEach { noteDao.insertFolder(it) }
            deleted.notes.groupBy { it.folderId }.forEach { (folderId, notes) ->
                notes.map { it.id }.chunked(500).forEach { noteDao.bulkSetNoteFolder(it, folderId) }
            }
            deleted.notes.forEach { noteDao.setTrashedFolderName(it.id, null) }
        }
        deleted.trashed.forEach { restoreFromTrash(it) }
    }

    suspend fun setNoteFolder(noteId: Long, folderId: Long?) = bulkSetNoteFolder(listOf(noteId), folderId)

    suspend fun bulkSetNoteFolder(noteIds: List<Long>, folderId: Long?) = withContext(Dispatchers.IO) {
        if (noteIds.isEmpty()) return@withContext
        database.withTransaction {
            check(folderId == existingFolder(folderId)) { "The folder is gone." }
            noteIds.chunked(500).forEach { noteDao.bulkSetNoteFolder(it, folderId) }
        }
    }

    data class ImportResult(
        val imported: Int,
        val lockedLeftOut: Int = 0,
        val alreadyHere: Int = 0,
        val expired: Int = 0,
        val folders: Int = 0,
        val settings: Boolean = false
    )

    private data class LineKey(val text: String, val type: String, val isChecked: Boolean)

    private data class NoteKey(val title: String, val createdAt: Long, val lines: List<LineKey>)

    private class NotesHere(val whole: Set<NoteKey>, val sealed: Set<Pair<String, Long>>, val uuids: Set<String>)

    private fun textOrPicture(text: String, picture: String?) = picture?.let { Picture.read(it)?.blob } ?: text

    private suspend fun notesHere(): NotesHere {
        val (sealed, whole) = getAllNotesOnce().partition { it.hasDecryptError }
        return NotesHere(
            whole.mapTo(HashSet()) { item ->
                NoteKey(item.note.title, item.note.createdAt, item.sortedLines().map { LineKey(textOrPicture(it.text, it.picture), it.lineType, it.isChecked) })
            },
            sealed.mapTo(HashSet()) { it.note.title to it.note.createdAt },
            (sealed.filterNot { it.isDamaged } + whole).mapNotNullTo(HashSet()) { it.note.uuid }
        )
    }

    private fun NotesHere.has(note: BackupNoteDto): Boolean {
        if (note.uuid != null && note.uuid in uuids) return true
        val lines = note.lines
            .flatMap { line -> LongText.split(textOrPicture(line.text, line.picture)).map { LineKey(it, line.lineType, line.isChecked) } }
            .ifEmpty { listOf(LineKey("", NoteLineEntity.TYPE_TEXT, false)) }
        return NoteKey(note.title, note.createdAt, lines) in whole || (note.title to note.createdAt) in sealed
    }

    suspend fun countMissing(payload: BackupPayload): Int = withContext(Dispatchers.Default) {
        val here = notesHere()
        payload.notes.count { !here.has(it) }
    }

    suspend fun importBackupPayload(
        payload: BackupPayload,
        choice: RestoreChoice = RestoreChoice(),
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): ImportResult = withContext(Dispatchers.Default) {
        val startedAt = System.currentTimeMillis()
        val here = if (choice.onlyMissing) notesHere() else null
        val (gone, running) = payload.notes.partition { (it.destructAt ?: Long.MAX_VALUE) <= startedAt }
        val wanted = running.filter { here?.has(it) != true }
        val lockedCount = wanted.count { it.isLocked }
        if (lockedCount > 0 && !choice.skipLocked && !LockedNoteVault.isUnsealed()) throw LockedKeyException()
        val allFolders = getAllFoldersOnce()
        val foldersHere = if (choice.onlyMissing) allFolders.associate { (it.name to it.parentId) to it.id } else emptyMap()
        val folderUuidsHere = if (choice.onlyMissing) allFolders.filter { it.uuid != null }.associate { it.uuid to it.id } else emptyMap()
        var newFolders = 0
        val rowsToWake = mutableListOf<Long>()
        val scheduledDestructs = mutableListOf<Triple<Long, Long, Int?>>()

        val imported = database.withTransaction {
            val folderIdMap = mutableMapOf<Long, Long>()
            val taken = allFolders.mapNotNullTo(HashSet()) { it.uuid }
            wanted.mapNotNull { it.uuid }.chunked(500).forEach { taken += noteDao.getNoteUuidsAmong(it) }
            wanted.flatMap { note -> note.lines.mapNotNull { it.uuid } }.chunked(500).forEach { taken += noteDao.getLineUuidsAmong(it) }
            fun freeUuid(wished: String?) = wished?.takeIf(taken::add) ?: newUuid()
            var nextFolderOrder = noteDao.getNextFolderSortOrder()

            BackupCryptoManager.normalizeFolders(payload.folders).forEach { f ->
                val mappedParent = f.parentId?.let { folderIdMap[it] }
                val name = f.name.trim().ifBlank { text(R.string.folder) }
                folderIdMap[f.id] = f.uuid?.let(folderUuidsHere::get) ?: foldersHere[name to mappedParent] ?: noteDao.insertFolder(
                    FolderEntity(
                        name = "",
                        parentId = mappedParent,
                        sortOrder = nextFolderOrder++,
                        createdAt = f.createdAt,
                        uuid = freeUuid(f.uuid)
                    )
                ).also { newFid ->
                    noteDao.updateFolderName(newFid, vault.encrypt(name, "folder:$newFid:name"))
                    newFolders++
                }
            }

            var count = 0
            var nextOrder = noteDao.getFirstSortOrder() - wanted.size + 1
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault().id
            wanted.forEachIndexed { index, dto ->
                onProgress(index + 1, wanted.size)
                if (dto.isLocked && choice.skipLocked) return@forEachIndexed
                val validDestruct = dto.destructAt?.takeIf { it > now }
                val mappedFolderId = dto.folderId?.let { folderIdMap[it] }
                val newNote = NoteEntity(
                    title = "",
                    colorHex = dto.colorHex,
                    sortOrder = nextOrder++,
                    isPinned = dto.isPinned,
                    isLocked = dto.isLocked,
                    folderId = mappedFolderId,
                    reminderAt = dto.reminderAt,
                    reminderRepeat = dto.reminderRepeat.takeIf { dto.reminderAt != null },
                    reminderLocalTime = dto.reminderLocalTime,
                    reminderZone = zone.takeIf { dto.reminderLocalTime != null },
                    destructAt = validDestruct,
                    destructNotifyMinutes = if (validDestruct != null) dto.destructNotifyMinutes else null,
                    createdAt = dto.createdAt,
                    updatedAt = dto.updatedAt,
                    placedAt = dto.placedAt,
                    uuid = freeUuid(dto.uuid)
                )
                val newId = noteDao.insertNoteWithLines(newNote, emptyList())
                val lineEntities = dto.lines.mapIndexed { idx, line ->
                    NoteLineEntity(
                        noteId = newId,
                        text = line.text,
                        isChecklist = line.isChecklist || line.lineType == NoteLineEntity.TYPE_CHECKBOX,
                        isChecked = line.isChecked,
                        lineOrder = idx,
                        lineType = line.lineType,
                        uuid = freeUuid(line.uuid),
                        picture = line.picture
                    )
                }
                val encryptedTitle = vault.encrypt(dto.title, "note:$newId:title")
                val sourceLines = if (lineEntities.isEmpty()) {
                    listOf(NoteLineEntity(noteId = newId, text = "", isChecklist = false, isChecked = false, lineOrder = 0))
                } else {
                    lineEntities
                }
                val encryptedLines = splitLongLines(sourceLines).map { line ->
                    line.copy(text = encryptLine(newId, line, dto.isLocked))
                }
                noteDao.saveNoteWithLines(
                    noteId = newId,
                    encryptedTitle = encryptedTitle,
                    colorHex = dto.colorHex,
                    updatedAt = dto.updatedAt,
                    lines = encryptedLines,
                    stored = emptyList()
                )
                if (dto.reminderAt != null) rowsToWake.add(newId)
                if (validDestruct != null) scheduledDestructs.add(Triple(newId, validDestruct, dto.destructNotifyMinutes))
                count++
            }
            count
        }

        rowsToWake.forEach { id -> noteDao.getNote(id)?.let { reminders.wake(it) } }
        scheduledDestructs.forEach { (id, at, notifyMins) -> NoteReminderScheduler.scheduleDestruct(appContext, id, at, notifyMins) }
        payload.settings?.takeIf { choice.withSettings }?.let { restoredSettings ->
            withContext(Dispatchers.Main) {
                FontStyleStore.applyBackupSettings(appContext, restoredSettings)
            }
        }
        PaperNoteWidgetUpdater.request(appContext)
        ImportResult(
            imported = imported,
            lockedLeftOut = if (choice.skipLocked) lockedCount else 0,
            alreadyHere = running.size - wanted.size,
            expired = gone.size,
            folders = newFolders,
            settings = payload.settings != null && choice.withSettings
        )
    }

    companion object {
        private const val CAMERA_FOLDER = "camera"
        private const val BLANK_NOTE_MS = 60L * 60L * 1000L
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private const val DECRYPT_CHUNK = 250
        private const val PREVIEW_LINES = 8
        private const val PREVIEW_ABOVE_LINES = 200
        private const val NOT_READ_YET = "…"
        private const val KEY_LINES_ARE_SHORT = "all_lines_are_short"
        private const val MAX_STORED_CHARS = 1_000_000
        private const val STORED_PIECE_CHARS = 500_000
        private const val WIDE_WINDOW_MARGIN = 4L * 1024 * 1024
    }
}
