// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import android.content.Context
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
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class NoteRepository(
    private val database: PaperTabsDatabase,
    private val noteDao: NoteDao,
    private val appContext: Context
) {
    private val vault: NoteCryptoVault by lazy { NoteCryptoVault.getInstance(appContext) }

    private fun decryptCached(stored: String, aad: String): DecryptResult {
        if (stored.isEmpty()) return vault.decryptChecked(stored, aad)
        val key = "$aad\u0000$stored"
        DecryptCache.get(key)?.let { return DecryptResult.Success(it) }
        val res = vault.decryptChecked(stored, aad)
        if (res is DecryptResult.Success) DecryptCache.put(key, res.text)
        return res
    }

    private fun decryptNote(item: NoteWithLines): NoteWithLines {
        val noteId = item.note.id
        var anyError = false
        var sealed = false
        val decryptedTitle = when (val res = decryptCached(item.note.title, "note:$noteId:title")) {
            is DecryptResult.Success -> res.text
            is DecryptResult.Failure -> {
                anyError = true
                ""
            }
        }
        val decryptedLines = item.lines.map { line ->
            val aad = "note:$noteId:line"
            val inner = if (LockedNoteVault.isWrapped(line.text)) LockedNoteVault.unwrap(line.text, aad) else line.text
            if (inner == null) {
                anyError = true
                sealed = true
                line.copy(text = "")
            } else {
                when (val res = decryptCached(inner, aad)) {
                    is DecryptResult.Success -> line.copy(text = res.text)
                    is DecryptResult.Failure -> {
                        anyError = true
                        line.copy(text = "")
                    }
                }
            }
        }
        return item.copy(
            note = item.note.copy(title = decryptedTitle),
            lines = decryptedLines
        ).apply {
            hasDecryptError = anyError
            isSealed = sealed
        }
    }

    private fun encryptLineText(noteId: Long, text: String, locked: Boolean): String {
        val aad = "note:$noteId:line"
        val inner = vault.encrypt(text, aad)
        if (!locked || inner.isEmpty() || !LockedNoteVault.isUnsealed()) return inner
        val wrapped = LockedNoteVault.wrap(inner, aad) ?: return inner
        return if (LockedNoteVault.unwrap(wrapped, aad) == inner) wrapped else inner
    }

    private fun unwrapLineToVault(noteId: Long, stored: String): String? {
        if (!LockedNoteVault.isWrapped(stored)) return stored
        return LockedNoteVault.unwrap(stored, "note:$noteId:line")
    }

    suspend fun migrateLockedNotes(): Int = withContext(Dispatchers.Default) {
        if (!LockedNoteVault.isUnsealed()) return@withContext 0
        var changed = 0
        val locked = noteDao.getLockedNotesWithLinesOnce()
        for (item in locked) {
            val noteId = item.note.id
            val aad = "note:$noteId:line"
            val updates = item.lines.mapNotNull { line ->
                if (line.text.isEmpty() || LockedNoteVault.isWrapped(line.text)) return@mapNotNull null
                if (vault.decryptChecked(line.text, aad) !is DecryptResult.Success) return@mapNotNull null
                val wrapped = LockedNoteVault.wrap(line.text, aad) ?: return@mapNotNull null
                if (LockedNoteVault.unwrap(wrapped, aad) != line.text) return@mapNotNull null
                line.copy(text = wrapped)
            }
            if (updates.isEmpty()) continue
            database.withTransaction {
                if (noteDao.isNoteLocked(noteId) == true) {
                    updates.forEach { noteDao.updateLine(it) }
                    changed += updates.size
                }
            }
        }
        val strays = noteDao.getAllUnlockedNotesWithLinesIncludingTrash()
        for (item in strays) {
            val noteId = item.note.id
            val updates = item.lines.mapNotNull { line ->
                if (!LockedNoteVault.isWrapped(line.text)) return@mapNotNull null
                val inner = unwrapLineToVault(noteId, line.text) ?: return@mapNotNull null
                line.copy(text = inner)
            }
            if (updates.isEmpty()) continue
            database.withTransaction {
                if (noteDao.isNoteLocked(noteId) == false) {
                    updates.forEach { noteDao.updateLine(it) }
                    changed += updates.size
                }
            }
        }
        changed
    }

    fun observeAllNotes(): Flow<List<NoteWithLines>> =
        noteDao.observeAllNotesWithLines()
            .map { list -> list.map(::decryptNote) }
            .flowOn(Dispatchers.Default)

    fun observeTrashedNotes(): Flow<List<NoteWithLines>> =
        noteDao.observeTrashedNotesWithLines()
            .map { list -> list.map(::decryptNote) }
            .flowOn(Dispatchers.Default)

    suspend fun getAllNotesOnce(): List<NoteWithLines> = withContext(Dispatchers.Default) {
        noteDao.getAllNotesWithLinesOnce().map(::decryptNote)
    }

    suspend fun getActiveNoteCountOnce(): Int = withContext(Dispatchers.IO) {
        noteDao.getActiveNoteCountOnce()
    }

    suspend fun hasAnyLockedNotes(): Boolean = withContext(Dispatchers.IO) {
        noteDao.hasAnyLockedNotesOnce()
    }

    suspend fun isNoteLocked(noteId: Long): Boolean = withContext(Dispatchers.IO) {
        noteDao.isNoteLocked(noteId) ?: false
    }

    suspend fun getUnlockedNotesOnce(): List<NoteWithLines> = withContext(Dispatchers.Default) {
        noteDao.getUnlockedNotesWithLinesOnce().map(::decryptNote)
    }

    suspend fun getNoteWithLines(noteId: Long): NoteWithLines? = withContext(Dispatchers.Default) {
        noteDao.getNoteWithLines(noteId)?.let(::decryptNote)
    }

    suspend fun createNewNote(): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val nextOrder = noteDao.getNextSortOrder()
        val newNote = NoteEntity(
            title = "",
            colorHex = FontStyleStore.defaultNoteColor.value,
            sortOrder = nextOrder,
            createdAt = now,
            updatedAt = now
        )
        val initialLine = NoteLineEntity(
            noteId = 0L,
            text = "",
            isChecklist = false,
            isChecked = false,
            lineOrder = 0
        )
        val newId = noteDao.insertNoteWithLines(newNote, listOf(initialLine))
        PaperNoteWidgetUpdater.updateAll(appContext)
        newId
    }

    data class QuickCaptureLineInput(
        val text: String,
        val lineType: String,
        val isChecked: Boolean = false
    )

    suspend fun createNoteFromQuickCaptureLines(
        title: String,
        lines: List<QuickCaptureLineInput>,
        colorHex: String
    ): Long = withContext(Dispatchers.Default) {
        val cleanTitle = title.trim().take(MAX_QUICK_CAPTURE_TITLE_CHARS)
        val boundedLines = lines.take(MAX_QUICK_CAPTURE_LINES).map {
            it.copy(text = it.text.take(MAX_QUICK_CAPTURE_CHARS))
        }
        val newId = database.withTransaction {
            val now = System.currentTimeMillis()
            val nextOrder = noteDao.getNextSortOrder()
            val newNote = NoteEntity(
                title = "",
                colorHex = colorHex,
                sortOrder = nextOrder,
                createdAt = now,
                updatedAt = now
            )
            val id = noteDao.insertNoteWithLines(newNote, emptyList())
            val lineEntities = if (boundedLines.isEmpty()) {
                listOf(
                    NoteLineEntity(
                        noteId = id,
                        text = "",
                        isChecklist = false,
                        isChecked = false,
                        lineOrder = 0,
                        lineType = NoteLineEntity.TYPE_TEXT
                    )
                )
            } else {
                boundedLines.mapIndexed { idx, line ->
                    val isCheck = line.lineType == NoteLineEntity.TYPE_CHECKBOX
                    NoteLineEntity(
                        noteId = id,
                        text = line.text,
                        isChecklist = isCheck,
                        isChecked = if (isCheck) line.isChecked else false,
                        lineOrder = idx,
                        lineType = line.lineType
                    )
                }
            }
            val encryptedTitle = vault.encrypt(cleanTitle, "note:$id:title")
            val encryptedLines = lineEntities.map { line ->
                line.copy(text = encryptLineText(id, line.text, locked = false))
            }
            noteDao.saveNoteWithLines(
                noteId = id,
                encryptedTitle = encryptedTitle,
                colorHex = colorHex,
                updatedAt = now,
                lines = encryptedLines
            )
            id
        }
        PaperNoteWidgetUpdater.updateAll(appContext)
        newId
    }

    suspend fun saveNote(
        noteId: Long,
        title: String,
        colorHex: String,
        lines: List<NoteLineEntity>
    ): List<Long> = withContext(Dispatchers.Default) {
        val encryptedTitle = vault.encrypt(title, "note:$noteId:title")
        val sourceLines = if (lines.isEmpty()) {
            listOf(NoteLineEntity(noteId = noteId, text = "", isChecklist = false, isChecked = false, lineOrder = 0))
        } else {
            lines
        }
        val locked = noteDao.isNoteLocked(noteId) == true
        val encryptedLines = sourceLines.map { line ->
            line.copy(text = encryptLineText(noteId, line.text, locked))
        }
        val lineIds = noteDao.saveNoteWithLines(
            noteId = noteId,
            encryptedTitle = encryptedTitle,
            colorHex = colorHex,
            updatedAt = System.currentTimeMillis(),
            lines = encryptedLines
        )
        PaperNoteWidgetUpdater.updateAll(appContext)
        lineIds
    }

    suspend fun setPinned(noteId: Long, isPinned: Boolean) {
        noteDao.setPinned(noteId, isPinned)
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun setLocked(noteId: Long, isLocked: Boolean) = withContext(Dispatchers.Default) {
        val raw = noteDao.getNoteWithLines(noteId) ?: return@withContext
        if (raw.note.isLocked == isLocked) return@withContext
        val rewritten = raw.lines.map { line ->
            val inner = unwrapLineToVault(noteId, line.text)
                ?: throw IllegalStateException("Unlock with your fingerprint or PIN first.")
            val next = if (isLocked && inner.isNotEmpty() && LockedNoteVault.isUnsealed()) {
                LockedNoteVault.wrap(inner, "note:$noteId:line")
                    ?.takeIf { LockedNoteVault.unwrap(it, "note:$noteId:line") == inner }
                    ?: inner
            } else {
                inner
            }
            line.copy(text = next)
        }
        database.withTransaction {
            noteDao.setLocked(noteId, isLocked)
            rewritten.forEachIndexed { index, line ->
                if (line.text != raw.lines[index].text) noteDao.updateLine(line)
            }
        }
        PaperNoteWidgetUpdater.updateAll(appContext)
    }


    suspend fun setReminder(noteId: Long, reminderAt: Long?, repeat: String? = null) {
        noteDao.setReminder(noteId, reminderAt, repeat)
        if (reminderAt != null && reminderAt > System.currentTimeMillis()) {
            NoteReminderScheduler.scheduleReminder(appContext, noteId, reminderAt)
        } else {
            NoteReminderScheduler.cancelReminder(appContext, noteId)
        }
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun clearReminderAfterFire(noteId: Long) {
        noteDao.setReminder(noteId, null, null)
        NoteReminderScheduler.cancelReminder(appContext, noteId)
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun setDestruct(noteId: Long, destructAt: Long?, notifyMinutes: Int?) {
        noteDao.setDestruct(noteId, destructAt, notifyMinutes)
        if (destructAt != null && destructAt > System.currentTimeMillis()) {
            NoteReminderScheduler.scheduleDestruct(appContext, noteId, destructAt, notifyMinutes)
        } else {
            NoteReminderScheduler.cancelDestruct(appContext, noteId)
        }
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    private fun cancelNoteNotifications(noteId: Long) {
        val nm = appContext.getSystemService(android.app.NotificationManager::class.java) ?: return
        nm.cancel(NoteReminderScheduler.notificationIdFor(noteId))
        nm.cancel(NoteReminderScheduler.destructWarnNotificationIdFor(noteId))
    }

    suspend fun cleanupExpiredDestructNotes() {
        val now = System.currentTimeMillis()
        val expired = noteDao.getExpiredDestructNotes(now)
        expired.forEach { note ->
            NoteReminderScheduler.cancelReminder(appContext, note.id)
            NoteReminderScheduler.cancelDestruct(appContext, note.id)
            cancelNoteNotifications(note.id)
            noteDao.permanentlyDeleteById(note.id)
        }
        if (expired.isNotEmpty()) {
            PaperNoteWidgetUpdater.updateAll(appContext)
        }
    }

    suspend fun rescheduleUpcomingReminders() {
        val now = System.currentTimeMillis()
        noteDao.getOverdueReminderNotes(now).forEach { note ->
            val overdueIntent = android.content.Intent(
                appContext,
                xyz.liecosys.papertabs.reminder.NoteReminderReceiver::class.java
            ).apply {
                putExtra(NoteReminderScheduler.EXTRA_REMINDER_NOTE_ID, note.id)
            }
            appContext.sendBroadcast(overdueIntent)
        }
        noteDao.getUpcomingReminderNotes(now).forEach { note ->
            val target = note.reminderAt ?: return@forEach
            if (target > now) {
                NoteReminderScheduler.scheduleReminder(appContext, note.id, target)
            }
        }
        NoteReminderScheduler.pendingSnoozes(appContext).forEach { (snoozeNoteId, snoozeAt) ->
            val snoozeNote = noteDao.getNoteWithLines(snoozeNoteId)?.note
            if (snoozeNote == null) {
                NoteReminderScheduler.removeSnoozeRecord(appContext, snoozeNoteId)
            } else if (snoozeNote.deletedAt == null) {
                if (snoozeAt > now) {
                    NoteReminderScheduler.scheduleSnoozeReminder(appContext, snoozeNoteId, snoozeAt)
                } else {
                    val snoozeIntent = android.content.Intent(
                        appContext,
                        xyz.liecosys.papertabs.reminder.NoteReminderReceiver::class.java
                    ).apply {
                        putExtra(NoteReminderScheduler.EXTRA_REMINDER_NOTE_ID, snoozeNoteId)
                        putExtra("extra_is_snooze", true)
                    }
                    appContext.sendBroadcast(snoozeIntent)
                }
            }
        }
        noteDao.getUpcomingDestructNotes(now).forEach { note ->
            val destructAt = note.destructAt ?: return@forEach
            if (destructAt > now) {
                NoteReminderScheduler.scheduleDestruct(
                    appContext,
                    note.id,
                    destructAt,
                    note.destructNotifyMinutes
                )
            }
        }
        cleanupExpiredDestructNotes()
    }

    suspend fun bulkSetPinned(noteIds: List<Long>, isPinned: Boolean) {
        if (noteIds.isEmpty()) return
        noteIds.chunked(500).forEach { noteDao.bulkSetPinned(it, isPinned) }
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun bulkUpdateColor(noteIds: List<Long>, colorHex: String) {
        if (noteIds.isEmpty()) return
        val now = System.currentTimeMillis()
        noteIds.chunked(500).forEach { noteDao.bulkUpdateColor(it, colorHex, now) }
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun bulkMoveToTrash(noteIds: List<Long>) {
        if (noteIds.isEmpty()) return
        noteIds.forEach {
            NoteReminderScheduler.cancelReminder(appContext, it)
            cancelNoteNotifications(it)
        }
        val now = System.currentTimeMillis()
        noteIds.chunked(500).forEach { noteDao.bulkSoftDelete(it, now) }
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun duplicateNote(noteId: Long): Long? = withContext(Dispatchers.Default) {
        val source = getNoteWithLines(noteId) ?: return@withContext null
        if (source.hasDecryptError) return@withContext null
        val now = System.currentTimeMillis()
        val nextOrder = noteDao.getNextSortOrder()
        val newNote = NoteEntity(
            title = "",
            colorHex = source.note.colorHex,
            sortOrder = nextOrder,
            isPinned = false,
            isLocked = source.note.isLocked,
            folderId = source.note.folderId,
            createdAt = now,
            updatedAt = now
        )
        val newId = noteDao.insertNoteWithLines(newNote, emptyList())
        val copyTitle = if (source.note.title.isBlank()) "" else "${source.note.title} (copy)"
        saveNote(
            noteId = newId,
            title = copyTitle,
            colorHex = source.note.colorHex,
            lines = source.sortedLines().map { it.copy(id = 0L, noteId = newId) }
        )
        newId
    }

    suspend fun moveToTrash(noteId: Long): NoteWithLines? {
        val snapshot = getNoteWithLines(noteId)
        NoteReminderScheduler.cancelReminder(appContext, noteId)
        cancelNoteNotifications(noteId)
        noteDao.softDeleteNoteById(noteId, System.currentTimeMillis())
        PaperNoteWidgetUpdater.updateAll(appContext)
        return snapshot
    }

    suspend fun restoreFromTrash(noteId: Long) {
        noteDao.restoreFromTrash(noteId)
        val restored = noteDao.getNoteWithLines(noteId)?.note
        val now = System.currentTimeMillis()
        val reminderAt = restored?.reminderAt
        if (reminderAt != null && reminderAt > now) {
            NoteReminderScheduler.scheduleReminder(appContext, noteId, reminderAt)
        }
        val destructAt = restored?.destructAt
        if (destructAt != null && destructAt > now) {
            NoteReminderScheduler.scheduleDestruct(appContext, noteId, destructAt, restored.destructNotifyMinutes)
        }
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun permanentlyDelete(noteId: Long) {
        NoteReminderScheduler.cancelReminder(appContext, noteId)
        NoteReminderScheduler.cancelDestruct(appContext, noteId)
        cancelNoteNotifications(noteId)
        noteDao.permanentlyDeleteById(noteId)
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun emptyTrash() {
        noteDao.emptyTrash()
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun purgeExpiredTrash(retentionDays: Long = 30L) {
        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 60L * 60L * 1000L
        noteDao.purgeExpiredTrash(cutoff)
    }

    suspend fun toggleWidgetLine(noteId: Long, lineId: Long) {
        noteDao.toggleWidgetLine(noteId, lineId, System.currentTimeMillis())
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun updateBoardOrder(orderedNoteIds: List<Long>) {
        if (orderedNoteIds.isEmpty()) return
        val orders = orderedNoteIds.mapIndexed { index, id -> id to index }
        noteDao.updateSortOrders(orders)
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    private fun decryptFolder(folder: FolderEntity): FolderEntity {
        return when (val res = vault.decryptChecked(folder.name, "folder:${folder.id}:name")) {
            is DecryptResult.Success -> folder.copy(name = res.text)
            is DecryptResult.Failure -> folder.copy(name = "Folder")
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
        val cleanName = name.trim().ifBlank { "New Folder" }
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
                    createdAt = System.currentTimeMillis()
                )
            )
            val encryptedName = vault.encrypt(cleanName, "folder:$insertedId:name")
            noteDao.updateFolderName(insertedId, encryptedName)
            insertedId
        }
        newId
    }

    suspend fun renameFolder(folderId: Long, newName: String) = withContext(Dispatchers.Default) {
        val cleanName = newName.trim()
        if (cleanName.isBlank()) return@withContext
        val encryptedName = vault.encrypt(cleanName, "folder:$folderId:name")
        noteDao.updateFolderName(folderId, encryptedName)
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

    suspend fun deleteFolderMoveToRoot(folderId: Long) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val ids = collectFolderSubtreeIds(folderId)
            ids.chunked(500).forEach { chunk ->
                noteDao.moveNotesToFolder(chunk, null)
                noteDao.deleteFoldersByIds(chunk)
            }
        }
    }

    suspend fun deleteFolderMoveToParent(folderId: Long) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val targetParent = noteDao.getFolderById(folderId)?.parentId
            val ids = collectFolderSubtreeIds(folderId)
            ids.chunked(500).forEach { chunk ->
                noteDao.moveNotesToFolder(chunk, targetParent)
                noteDao.deleteFoldersByIds(chunk)
            }
        }
    }

    suspend fun deleteFolderAndTrashNotes(folderId: Long) = withContext(Dispatchers.IO) {
        val ids = collectFolderSubtreeIds(folderId)
        val noteIds = ids.chunked(500).flatMap { noteDao.getActiveNoteIdsInFolders(it) }
        noteIds.forEach { id ->
            NoteReminderScheduler.cancelReminder(appContext, id)
            cancelNoteNotifications(id)
        }
        val now = System.currentTimeMillis()
        database.withTransaction {
            noteIds.chunked(500).forEach { chunk ->
                noteDao.bulkSoftDelete(chunk, now)
            }
            ids.chunked(500).forEach { chunk ->
                noteDao.moveNotesToFolder(chunk, null)
                noteDao.deleteFoldersByIds(chunk)
            }
        }
        PaperNoteWidgetUpdater.updateAll(appContext)
    }

    suspend fun setNoteFolder(noteId: Long, folderId: Long?) = withContext(Dispatchers.IO) {
        noteDao.setNoteFolder(noteId, folderId)
    }

    suspend fun bulkSetNoteFolder(noteIds: List<Long>, folderId: Long?) = withContext(Dispatchers.IO) {
        if (noteIds.isEmpty()) return@withContext
        noteIds.chunked(500).forEach { noteDao.bulkSetNoteFolder(it, folderId) }
    }

    suspend fun importBackupPayload(payload: BackupPayload): Int = withContext(Dispatchers.Default) {
        val scheduledReminders = mutableListOf<Pair<Long, Long>>()
        val scheduledDestructs = mutableListOf<Triple<Long, Long, Int?>>()

        val imported = database.withTransaction {
            val folderIdMap = mutableMapOf<Long, Long>()
            var nextFolderOrder = noteDao.getNextFolderSortOrder()

            BackupCryptoManager.normalizeFolders(payload.folders).forEach { f ->
                val mappedParent = f.parentId?.let { folderIdMap[it] }
                val newFid = noteDao.insertFolder(
                    FolderEntity(
                        name = "",
                        parentId = mappedParent,
                        sortOrder = nextFolderOrder++,
                        createdAt = f.createdAt
                    )
                )
                noteDao.updateFolderName(newFid, vault.encrypt(f.name.trim().ifBlank { "Folder" }, "folder:$newFid:name"))
                folderIdMap[f.id] = newFid
            }

            var count = 0
            var nextOrder = noteDao.getNextSortOrder()
            val now = System.currentTimeMillis()
            for (dto in payload.notes) {
                if (dto.destructAt != null && dto.destructAt <= now) continue
                val validReminder = dto.reminderAt?.let { at ->
                    if (at > now) at
                    else NoteReminderScheduler.computeNextOccurrence(at, dto.reminderRepeat)
                }
                val validDestruct = dto.destructAt?.takeIf { it > now }
                val mappedFolderId = dto.folderId?.let { folderIdMap[it] }
                val newNote = NoteEntity(
                    title = "",
                    colorHex = dto.colorHex,
                    sortOrder = nextOrder++,
                    isPinned = dto.isPinned,
                    isLocked = dto.isLocked,
                    folderId = mappedFolderId,
                    reminderAt = validReminder,
                    reminderRepeat = if (validReminder != null) dto.reminderRepeat else null,
                    destructAt = validDestruct,
                    destructNotifyMinutes = if (validDestruct != null) dto.destructNotifyMinutes else null,
                    createdAt = dto.createdAt,
                    updatedAt = dto.updatedAt
                )
                val newId = noteDao.insertNoteWithLines(newNote, emptyList())
                val lineEntities = dto.lines.mapIndexed { idx, line ->
                    NoteLineEntity(
                        noteId = newId,
                        text = line.text,
                        isChecklist = line.isChecklist || line.lineType == NoteLineEntity.TYPE_CHECKBOX,
                        isChecked = line.isChecked,
                        lineOrder = idx,
                        lineType = line.lineType
                    )
                }
                val encryptedTitle = vault.encrypt(dto.title, "note:$newId:title")
                val sourceLines = if (lineEntities.isEmpty()) {
                    listOf(NoteLineEntity(noteId = newId, text = "", isChecklist = false, isChecked = false, lineOrder = 0))
                } else {
                    lineEntities
                }
                val encryptedLines = sourceLines.map { line ->
                    line.copy(text = encryptLineText(newId, line.text, dto.isLocked))
                }
                noteDao.saveNoteWithLines(
                    noteId = newId,
                    encryptedTitle = encryptedTitle,
                    colorHex = dto.colorHex,
                    updatedAt = dto.updatedAt,
                    lines = encryptedLines
                )
                if (validReminder != null) scheduledReminders.add(newId to validReminder)
                if (validDestruct != null) scheduledDestructs.add(Triple(newId, validDestruct, dto.destructNotifyMinutes))
                count++
            }
            count
        }

        scheduledReminders.forEach { (id, at) -> NoteReminderScheduler.scheduleReminder(appContext, id, at) }
        scheduledDestructs.forEach { (id, at, notifyMins) -> NoteReminderScheduler.scheduleDestruct(appContext, id, at, notifyMins) }
        payload.settings?.let { restoredSettings ->
            withContext(Dispatchers.Main) {
                FontStyleStore.applyBackupSettings(appContext, restoredSettings)
            }
        }
        PaperNoteWidgetUpdater.updateAll(appContext)
        imported
    }

    companion object {
        private const val MAX_QUICK_CAPTURE_TITLE_CHARS = 500
        private const val MAX_QUICK_CAPTURE_CHARS = 50_000
        private const val MAX_QUICK_CAPTURE_LINES = 500
    }
}
