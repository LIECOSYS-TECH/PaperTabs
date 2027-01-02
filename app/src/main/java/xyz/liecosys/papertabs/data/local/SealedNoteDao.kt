// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import android.database.SQLException
import android.database.sqlite.SQLiteDatabaseCorruptException
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.pictures.PictureLine
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.ui.editor.sortCheckedWithinBlocks

private const val AT_ONCE = 900
private const val READ_TOGETHER = 24

private val BoardOrder = compareByDescending<NoteEntity> { it.isPinned }.thenBy { it.sortOrder }.thenByDescending { it.updatedAt }

private val NoteEntity.isActive get() = deletedAt == null

private fun NoteEntity.isLive(nowMs: Long) = destructAt == null || destructAt > nowMs

class DamagedNoteException : IllegalStateException("The details of this note can't be read.")

internal class SealedNoteDao(
    private val database: PaperTabsDatabase,
    private val vaultOf: () -> NoteCryptoVault
) : NoteDao {
    private val rows = database.rowDao()

    private class Read(val row: NoteRow, val details: NoteDetails) {
        val note = details.note.copy(id = row.id, title = row.title, uuid = row.uuid)
    }

    private suspend fun open(): NoteCryptoVault {
        val vault = NoteCryptoVault.openOne() ?: withContext(Dispatchers.IO) { vaultOf() }
        OldDetails.seal(database, vault)
        return vault
    }

    private suspend fun <T> inOneGo(work: suspend (NoteCryptoVault) -> T): T {
        val vault = open()
        return database.withTransaction { work(vault) }
    }

    private suspend fun detailsOf(row: NoteRow, vault: NoteCryptoVault): NoteDetails {
        DetailCache.get(row.id, row.meta)?.let { return it }
        vault.openNote(row.id, row.meta)?.let { details ->
            DetailCache.put(row.id, row.meta, details)
            return details
        }
        return NoteDetails(
            note = NoteEntity(isLocked = rows.hasWrappedLines(row.id), createdAt = 0L, updatedAt = 0L, uuid = null),
            lines = rows.lines(row.id).map {
                LineDetail(
                    it.id,
                    if (PictureLine.blobOf(it.text) == null) NoteLineEntity.TYPE_TEXT else NoteLineEntity.TYPE_PICTURE,
                    isChecklist = false,
                    isChecked = false
                )
            },
            isDamaged = true
        )
    }

    private suspend fun read(found: List<NoteRow>, vault: NoteCryptoVault): List<Read> {
        val unread = found.filter { DetailCache.get(it.id, it.meta) == null }
        if (unread.size > READ_TOGETHER) {
            coroutineScope {
                unread.chunked(READ_TOGETHER).map { some ->
                    async(Dispatchers.Default) {
                        some.forEach { row -> vault.openNote(row.id, row.meta)?.let { DetailCache.put(row.id, row.meta, it) } }
                    }
                }.awaitAll()
            }
        }
        return found.map { Read(it, detailsOf(it, vault)) }
    }

    private suspend fun all(vault: NoteCryptoVault) = read(rows.allNotes(), vault)

    private suspend fun some(ids: List<Long>, vault: NoteCryptoVault) =
        read(ids.distinct().chunked(AT_ONCE).flatMap { rows.notes(it) }, vault)

    private suspend fun one(id: Long, vault: NoteCryptoVault): Read? = rows.note(id)?.let { Read(it, detailsOf(it, vault)) }

    private suspend fun <T> withReadable(work: (List<NoteEntity>) -> T): T {
        val vault = open()
        return work(all(vault).filterNot { it.details.isDamaged }.map { it.note })
    }

    private suspend fun <T> withAll(work: (List<NoteEntity>) -> T): T {
        val vault = open()
        return work(all(vault).map { it.note })
    }

    private fun Read.readable(): Read = if (details.isDamaged) throw DamagedNoteException() else this

    private suspend fun write(before: Read, note: NoteEntity, vault: NoteCryptoVault, lines: List<LineDetail> = before.details.lines) {
        before.readable()
        val details = NoteDetails(note.copy(id = 0L, title = "", uuid = null), lines)
        if (details == before.details) return
        val meta = vault.sealNote(before.row.id, note, lines)
        rows.setMeta(before.row.id, meta)
        DetailCache.put(before.row.id, meta, details)
    }

    private suspend fun change(ids: List<Long>, edit: (NoteEntity) -> NoteEntity) = inOneGo { vault ->
        some(ids, vault).forEach { write(it, edit(it.note), vault) }
    }

    private suspend fun change(id: Long, edit: (NoteEntity) -> NoteEntity) = change(listOf(id), edit)

    private suspend fun changeReadable(ids: List<Long>, edit: (NoteEntity) -> NoteEntity) = inOneGo { vault ->
        some(ids, vault).filterNot { it.details.isDamaged }.forEach { write(it, edit(it.note), vault) }
    }

    private suspend fun changeAll(which: (NoteEntity) -> Boolean, edit: (NoteEntity) -> NoteEntity) = inOneGo { vault ->
        all(vault).filter { !it.details.isDamaged && which(it.note) }.forEach { write(it, edit(it.note), vault) }
    }

    private fun linesOf(noteId: Long, found: List<LineRow>, details: NoteDetails): List<NoteLineEntity> {
        val left = found.associateByTo(LinkedHashMap()) { it.id }
        val known = details.lines.mapNotNull { detail -> left.remove(detail.id)?.let { it to detail } }
        val stray = left.values.map { it to LineDetail(it.id, NoteLineEntity.TYPE_TEXT, isChecklist = false, isChecked = false) }
        return (known + stray).mapIndexed { index, (row, detail) ->
            NoteLineEntity(row.id, noteId, row.text, detail.isChecklist, detail.isChecked, index, detail.type, row.uuid, isIndented = detail.isIndented)
        }
    }

    private suspend fun whole(read: Read) = noteOf(read, linesOf(read.row.id, rows.lines(read.row.id), read.details))

    private fun noteOf(read: Read, lines: List<NoteLineEntity>) =
        NoteWithLines(read.note, lines).also { it.isDamaged = read.details.isDamaged }

    private suspend fun whole(which: (NoteEntity) -> Boolean, order: Comparator<NoteEntity>? = null): List<NoteWithLines> =
        inOneGo { vault ->
            coroutineScope {
                val found = rows.allNotes()
                val reading = async(Dispatchers.Default) { read(found, vault).filter { which(it.note) } }
                val early = if (order == null) null else rows.allLines()
                val chosen = reading.await()
                val lines = (early ?: chosen.map { it.row.id }.chunked(AT_ONCE).flatMap { rows.linesOf(it) }).groupBy { it.noteId }
                val notes = chosen.map { noteOf(it, linesOf(it.row.id, lines[it.row.id].orEmpty(), it.details)) }
                if (order == null) notes else notes.sortedWith { a, b -> order.compare(a.note, b.note) }
            }
        }

    private fun <T> watch(vararg tables: String, read: suspend () -> T): Flow<T> =
        database.invalidationTracker.createFlow(*tables).map { read() }.retryWhen { problem, _ ->
            (problem is SQLException && (problem is SQLiteDatabaseCorruptException || DamagedNotes.isFound.value)).also {
                if (it) DamagedNotes.isFound.first { isFound -> !isFound }
            }
        }.flowOn(Dispatchers.IO)

    override fun observeAllNotesWithLines() = watch("notes", "note_lines") { whole({ it.isActive }, BoardOrder) }

    override suspend fun getAllNotesWithLinesOnce(nowMs: Long) = whole({ it.isActive && it.isLive(nowMs) }, BoardOrder)

    override suspend fun getFirstOpenNotes(
        limit: Int,
        byEdit: Boolean,
        nowMs: Long,
        folders: Set<Long>?
    ): List<NoteEntity> = withReadable { notes ->
        val order = compareByDescending<NoteEntity> { it.isPinned }
            .thenBy { if (byEdit && !it.isPinned) 0 else it.sortOrder }
            .thenByDescending { if (byEdit) it.placedAt ?: it.updatedAt else it.updatedAt }
        val open = notes.filter { it.isActive && !it.isLocked && it.isLive(nowMs) && (folders == null || it.folderId in folders) }
            .sortedWith(order)
        if (limit < 0) open else open.take(limit)
    }

    override suspend fun countOpenNotes(nowMs: Long, folders: Set<Long>?) = withReadable { notes ->
        notes.count { it.isActive && !it.isLocked && it.isLive(nowMs) && (folders == null || it.folderId in folders) }
    }

    private suspend fun written(noteIds: List<Long>, vault: NoteCryptoVault): Map<Long, List<LineDetail>> {
        val filled = noteIds.chunked(AT_ONCE).flatMap { rows.writtenLines(it) }.mapTo(HashSet()) { it.id }
        return some(noteIds, vault).associate { read -> read.row.id to read.details.lines.filter { it.id in filled } }
    }

    override suspend fun getFirstLines(noteIds: List<Long>): List<NoteLineEntity> = inOneGo { vault ->
        val first = written(noteIds, vault).mapValues { it.value.take(3) }
        val texts = first.values.flatten().map { it.id }.chunked(AT_ONCE).flatMap { rows.linesByIds(it) }.associateBy { it.id }
        first.toSortedMap().flatMap { (noteId, lines) ->
            lines.mapIndexedNotNull { index, line ->
                val row = texts[line.id] ?: return@mapIndexedNotNull null
                NoteLineEntity(line.id, noteId, row.text, line.isChecklist, line.isChecked, index, line.type, row.uuid, isIndented = line.isIndented)
            }
        }
    }

    override suspend fun countBoxes(noteIds: List<Long>): List<BoxCount> = inOneGo { vault ->
        written(noteIds, vault).mapNotNull { (noteId, lines) ->
            val boxes = lines.filter { it.isChecklist }
            if (boxes.isEmpty()) null else BoxCount(noteId, boxes.size, boxes.count { it.isChecked })
        }
    }

    override fun observeTrashedNotesWithLines() =
        watch("notes", "note_lines") { whole({ !it.isActive }).sortedByDescending { it.note.deletedAt } }

    override fun observeNoteWithLines(noteId: Long) = watch("notes", "note_lines") {
        inOneGo { vault -> one(noteId, vault)?.let { whole(it) } }
    }

    override fun observeMostRecentNoteWithLines(nowMs: Long) = watch("notes", "note_lines") { getMostRecentNoteWithLines(nowMs) }

    override suspend fun getNoteWithLines(noteId: Long, nowMs: Long): NoteWithLines? = inOneGo { vault ->
        one(noteId, vault)?.takeIf { it.note.isLive(nowMs) }?.let { whole(it) }
    }

    override suspend fun getLockedNotesWithLinesOnce() = whole({ it.isLocked })

    override suspend fun getAllUnlockedNotesWithLinesIncludingTrash() = whole({ !it.isLocked })

    override suspend fun getMostRecentNoteWithLines(nowMs: Long): NoteWithLines? = inOneGo { vault ->
        all(vault).filter {
            !it.details.isDamaged && it.note.isActive && !it.note.isLocked && it.note.isLive(nowMs)
        }.maxByOrNull { it.note.updatedAt }
            ?.let { whole(it) }
    }

    override suspend fun getNotesWithReminder() = withAll { notes ->
        notes.filter { it.isActive && (it.reminderAt != null || it.snoozeUntil != null) }
    }

    override suspend fun getUpcomingDestructNotes(nowMs: Long) = withAll { notes ->
        notes.filter { it.destructAt != null && it.destructAt > nowMs }
    }

    override suspend fun getExpiredDestructNotes(nowMs: Long) = withAll { notes -> notes.filter { !it.isLive(nowMs) } }

    override fun observeNote(noteId: Long) = watch("notes") { getNote(noteId) }

    override suspend fun getNote(noteId: Long): NoteEntity? = one(noteId, open())?.note

    override suspend fun deleteIfExpired(noteId: Long, nowMs: Long): Int = inOneGo { vault ->
        if (one(noteId, vault)?.note?.isLive(nowMs) != false) 0 else rows.deleteNotes(listOf(noteId))
    }

    override suspend fun getFirstSortOrder() = withAll { notes -> (notes.minOfOrNull { it.sortOrder } ?: 1) - 1 }

    override suspend fun makeRoomAfter(sortOrder: Int) =
        changeAll({ it.sortOrder > sortOrder }) { it.copy(sortOrder = it.sortOrder + 1) }

    override suspend fun deleteBlankNotes(beforeMs: Long): Int = inOneGo { vault ->
        val blank = all(vault).filter { read ->
            val note = read.note
            !read.details.isDamaged && note.title.isEmpty() && note.reminderAt == null && note.destructAt == null &&
                note.createdAt < beforeMs && note.updatedAt < beforeMs
        }.map { it.row.id }
        val filled = blank.chunked(AT_ONCE).flatMap { rows.writtenLines(it) }.mapTo(HashSet()) { it.noteId }
        blank.filterNot { it in filled }.chunked(AT_ONCE).sumOf { rows.deleteNotes(it) }
    }

    override suspend fun forgetMissingFolders() = inOneGo { vault ->
        val here = rows.folders().mapTo(HashSet()) { it.id }
        all(vault).filter {
            !it.details.isDamaged && it.note.folderId != null && it.note.folderId !in here
        }.forEach { write(it, it.note.copy(folderId = null), vault) }
    }

    override suspend fun getNotesInFolders(folderIds: List<Long>) = withAll { notes ->
        notes.mapNotNull { note -> note.folderId?.takeIf { it in folderIds }?.let { NoteInFolder(note.id, it) } }
    }

    override suspend fun getActiveNoteCountOnce(nowMs: Long) = withAll { notes -> notes.count { it.isActive && it.isLive(nowMs) } }

    override suspend fun getTrashedNoteCountOnce(nowMs: Long) = withAll { notes -> notes.count { !it.isActive && it.isLive(nowMs) } }

    override suspend fun fillMissingUuids() = inOneGo {
        rows.fillNoteUuids()
        rows.fillLineUuids()
        rows.fillFolderUuids()
    }

    override suspend fun getNoteUuidsAmong(uuids: List<String>) = rows.noteUuidsAmong(uuids)

    override suspend fun getLineUuidsAmong(uuids: List<String>) = rows.lineUuidsAmong(uuids)

    override suspend fun saveVaultCanary(canary: VaultCanaryEntity) = rows.saveCanary(canary)

    override suspend fun getVaultCanary() = rows.canary()

    override suspend fun hasAnyLockedNotesOrTrash() = withAll { notes -> notes.any { it.isLocked } }

    override suspend fun isNoteLocked(noteId: Long): Boolean? = getNote(noteId)?.isLocked

    override suspend fun getAllNoteIdsOnce() = rows.noteIds()

    override suspend fun updateSortOrders(orders: List<Pair<Long, Int>>) {
        val places = orders.toMap()
        changeReadable(places.keys.toList()) { it.copy(sortOrder = places.getValue(it.id)) }
    }

    override suspend fun insertNote(note: NoteEntity): Long = insertNoteWithLines(note, emptyList())

    override suspend fun insertNoteWithLines(note: NoteEntity, lines: List<NoteLineEntity>): Long = inOneGo { vault ->
        val id = rows.insertNote(NoteRow(note.id, note.title, "", note.uuid))
        val ids = if (lines.isEmpty()) emptyList() else rows.insertLines(lines.map { LineRow(0L, id, it.text, it.uuid ?: newUuid()) })
        rows.setMeta(id, vault.sealNote(id, note, lines.mapIndexed { index, line -> line.detail(ids[index]) }))
        id
    }

    override suspend fun setPinned(noteId: Long, isPinned: Boolean) = change(noteId) { it.copy(isPinned = isPinned) }

    override suspend fun setLocked(noteId: Long, isLocked: Boolean) = change(noteId) { it.copy(isLocked = isLocked) }

    override suspend fun setReminder(
        noteId: Long,
        reminderAt: Long?,
        repeat: String?,
        localTime: String?,
        zone: String?,
        shownAt: Long?,
        snoozeUntil: Long?
    ) = change(noteId) {
        it.copy(
            reminderAt = reminderAt,
            reminderRepeat = repeat,
            reminderLocalTime = localTime,
            reminderZone = zone,
            reminderShownAt = shownAt,
            snoozeUntil = snoozeUntil
        )
    }

    override suspend fun setReminderMoment(noteId: Long, reminderAt: Long) = change(noteId) { it.copy(reminderAt = reminderAt) }

    override suspend fun moveReminder(noteId: Long, reminderAt: Long, localTime: String, zone: String) =
        change(noteId) { it.copy(reminderAt = reminderAt, reminderLocalTime = localTime, reminderZone = zone) }

    override suspend fun setReminderShown(noteId: Long, shownAt: Long) = change(noteId) { it.copy(reminderShownAt = shownAt) }

    override suspend fun setSnooze(noteId: Long, snoozeUntil: Long?, shownAt: Long?) =
        change(noteId) { it.copy(snoozeUntil = snoozeUntil, reminderShownAt = shownAt) }

    override suspend fun setDestruct(noteId: Long, destructAt: Long?, notifyMinutes: Int?) =
        change(noteId) { it.copy(destructAt = destructAt, destructNotifyMinutes = notifyMinutes) }

    override suspend fun bulkSetPinned(noteIds: List<Long>, isPinned: Boolean) = change(noteIds) { it.copy(isPinned = isPinned) }

    override suspend fun bulkUpdateColor(noteIds: List<Long>, colorHex: String) = change(noteIds) { it.copy(colorHex = colorHex) }

    override suspend fun bulkSoftDelete(noteIds: List<Long>, deletedAt: Long) = change(noteIds) { it.copy(deletedAt = deletedAt) }

    override suspend fun softDeleteNoteById(noteId: Long, deletedAt: Long) = change(noteId) { it.copy(deletedAt = deletedAt) }

    override suspend fun restoreFromTrash(noteId: Long) = change(noteId) { it.copy(deletedAt = null, trashedFolderName = null) }

    override suspend fun setTrashedFolderName(noteId: Long, encryptedName: String?) = change(noteId) {
        it.copy(trashedFolderName = encryptedName)
    }

    override suspend fun getTrashedAmong(noteIds: List<Long>) = some(noteIds, open()).filter { !it.note.isActive }.map { it.row.id }

    override suspend fun permanentlyDeleteById(noteId: Long) {
        rows.deleteNotes(listOf(noteId))
    }

    override suspend fun getTrashedIds(beforeMs: Long) = withAll { notes ->
        notes.filter { it.deletedAt != null && it.deletedAt < beforeMs }.map { it.id }
    }

    override suspend fun deleteTrashed(noteIds: List<Long>) = inOneGo { vault ->
        some(noteIds, vault).filter { !it.note.isActive }.map { it.row.id }.chunked(AT_ONCE).forEach { rows.deleteNotes(it) }
    }

    override suspend fun getTitles() = inOneGo { vault ->
        all(vault).filter { it.note.isActive }.map { NoteTitle(it.row.id, it.row.title) }
    }

    override suspend fun getEditPlaces(noteIds: List<Long>) =
        some(noteIds, open()).map { EditPlace(it.row.id, it.note.placedAt ?: it.note.updatedAt) }

    override suspend fun setPlacedAt(noteId: Long, placedAt: Long) = changeReadable(listOf(noteId)) { it.copy(placedAt = placedAt) }

    override suspend fun getSortOrders(noteIds: List<Long>) = some(noteIds, open()).map { NotePlace(it.row.id, it.note.sortOrder) }

    override suspend fun getUpdatedAt(noteId: Long): Long? = getNote(noteId)?.updatedAt

    override suspend fun touchNoteUpdated(noteId: Long, updatedAt: Long) = change(noteId) {
        it.copy(updatedAt = updatedAt, placedAt = null)
    }

    override suspend fun setLineChecked(
        noteId: Long,
        lineId: Long,
        isChecked: Boolean,
        sorts: Boolean,
        updatedAt: Long,
        keepsPlace: Boolean
    ): Boolean =
        inOneGo { vault ->
            val before = one(noteId, vault)?.takeIf {
                !it.details.isDamaged && it.note.isActive && !it.note.isLocked
            } ?: return@inOneGo false
            if (before.details.lines.none { it.id == lineId && it.isChecked != isChecked }) return@inOneGo false
            val ticked = before.details.lines.map { if (it.id == lineId) it.copy(isChecked = isChecked) else it }
            val lines = if (sorts) sortCheckedWithinBlocks(ticked, { it.isChecklist }, { it.isChecked }, { it.isIndented }) else ticked
            val place = if (keepsPlace) before.note.placedAt ?: before.note.updatedAt else null
            write(before, before.note.copy(updatedAt = updatedAt, placedAt = place), vault, lines)
            true
        }

    override suspend fun insertLines(lines: List<NoteLineEntity>): List<Long> = inOneGo { vault ->
        some(lines.map { it.noteId }, vault).forEach { it.readable() }
        val ids = rows.insertLines(lines.map { LineRow(it.id, it.noteId, it.text, it.uuid ?: newUuid()) })
        lines.zip(ids).groupBy { it.first.noteId }.forEach { (noteId, added) ->
            val before = one(noteId, vault) ?: return@forEach
            val new = added.mapTo(HashSet()) { it.second }
            val kept = before.details.lines.filterNot { it.id in new }.mapIndexed { index, line -> index to line }
            val all = (kept + added.map { (line, id) -> line.lineOrder to line.detail(id) }).sortedBy { it.first }.map { it.second }
            write(before, before.note, vault, all)
        }
        ids
    }

    override suspend fun updateLineTexts(lines: List<NoteLineEntity>) = inOneGo { vault ->
        some(lines.map { it.noteId }, vault).forEach { it.readable() }
        lines.forEach { rows.setLine(it.id, it.text, it.uuid) }
    }

    override suspend fun getLinesForNote(noteId: Long): List<NoteLineEntity> = inOneGo { vault ->
        one(noteId, vault)?.let { linesOf(noteId, rows.lines(noteId), it.details) }.orEmpty()
    }

    override suspend fun getNoteTitle(noteId: Long) = rows.title(noteId)

    override suspend fun getOversizedLines(maxLength: Int): List<OversizedLine> {
        open()
        return rows.oversizedLines(maxLength)
    }

    override suspend fun getLineTextPiece(lineId: Long, from: Int, count: Int) = rows.linePiece(lineId, from, count)

    override suspend fun getLineWithoutText(lineId: Long): NoteLineEntity? = inOneGo { vault ->
        val row = rows.lineWithoutText(lineId) ?: return@inOneGo null
        val lines = one(row.noteId, vault)?.details?.lines.orEmpty()
        val index = lines.indexOfFirst { it.id == lineId }
        val detail = lines.getOrNull(index) ?: LineDetail(lineId, NoteLineEntity.TYPE_TEXT, isChecklist = false, isChecked = false)
        NoteLineEntity(lineId, row.noteId, "", detail.isChecklist, detail.isChecked, index.coerceAtLeast(0), detail.type, row.uuid, isIndented = detail.isIndented)
    }

    override suspend fun replaceLineWithParts(line: NoteLineEntity, texts: List<String>) = inOneGo { vault ->
        one(line.noteId, vault)?.readable()
        rows.setLine(line.id, texts.first(), line.uuid)
        val added = rows.insertLines(texts.drop(1).map { LineRow(0L, line.noteId, it, newUuid()) })
        val before = one(line.noteId, vault) ?: return@inOneGo
        val lines = before.details.lines.flatMap { detail ->
            if (detail.id == line.id) listOf(detail) + added.map { detail.copy(id = it) } else listOf(detail)
        }
        write(before, before.note, vault, lines)
    }

    override suspend fun saveNoteWithLines(
        noteId: Long,
        encryptedTitle: String,
        colorHex: String,
        updatedAt: Long,
        lines: List<NoteLineEntity>,
        stored: List<NoteLineEntity>
    ): List<Long> = inOneGo { vault ->
        val note = one(noteId, vault)?.readable()?.note?.takeIf { it.isActive } ?: return@inOneGo emptyList()

        val existing = stored.associateBy { it.id }
        val kept = lines.mapNotNullTo(HashSet()) { line -> line.id.takeIf { it in existing } }
        existing.keys.filterNot { it in kept }.chunked(AT_ONCE).forEach { rows.deleteLines(it) }

        val resultIds = LongArray(lines.size)
        val toInsert = mutableListOf<Pair<Int, LineRow>>()
        val written = HashSet<Long>()
        val usedUuids = kept.mapNotNullTo(HashSet()) { existing.getValue(it).uuid }
        fun freeUuid(wanted: String?) = wanted?.takeIf(usedUuids::add) ?: newUuid()
        lines.forEachIndexed { index, line ->
            val before = existing[line.id]
            if (before != null && written.add(line.id)) {
                val uuid = before.uuid ?: freeUuid(line.uuid)
                if (before.text != line.text || before.uuid != uuid) rows.setLine(line.id, line.text, uuid)
                resultIds[index] = line.id
            } else {
                toInsert.add(index to LineRow(0L, noteId, line.text, freeUuid(line.uuid)))
            }
        }
        if (toInsert.isNotEmpty()) {
            rows.insertLines(toInsert.map { it.second }).forEachIndexed { at, id -> resultIds[toInsert[at].first] = id }
        }
        val edited = note.copy(
            colorHex = colorHex,
            placedAt = note.placedAt.takeIf { note.updatedAt == updatedAt },
            updatedAt = updatedAt
        )
        val details = lines.mapIndexed { index, line -> line.detail(resultIds[index]) }
        rows.setContent(noteId, encryptedTitle, vault.sealNote(noteId, edited, details))
        resultIds.toList()
    }

    override suspend fun getLatestDraft(exceptId: Int) = rows.latestDraft(exceptId)

    override suspend fun hasDraft(exceptId: Int) = rows.hasDraft(exceptId)

    override suspend fun getNextDraftId() = rows.nextDraftId()

    override suspend fun saveDraft(draft: QuickCaptureDraftEntity) = rows.saveDraft(draft)

    override suspend fun deleteDraft(draftId: Int) = rows.deleteDraft(draftId)

    private fun folderOf(row: FolderRow, vault: NoteCryptoVault): FolderEntity =
        (vault.openFolder(row.id, row.meta) ?: FolderEntity(name = "", createdAt = 0L)).copy(id = row.id, name = row.name, uuid = row.uuid)

    private suspend fun changeFolder(id: Long, edit: (FolderEntity) -> FolderEntity) = inOneGo { vault ->
        val row = rows.folder(id) ?: return@inOneGo
        if (vault.openFolder(row.id, row.meta) == null) return@inOneGo
        val before = folderOf(row, vault)
        val after = edit(before)
        if (after != before) rows.setFolderMeta(id, vault.sealFolder(id, after))
    }

    override fun observeAllFolders() = watch("folders") { getAllFoldersOnce() }

    override suspend fun getAllFoldersOnce(): List<FolderEntity> {
        val vault = open()
        return rows.folders().map { folderOf(it, vault) }.sortedWith(compareBy({ it.sortOrder }, { it.createdAt }))
    }

    override suspend fun getFolderById(folderId: Long): FolderEntity? {
        val vault = open()
        return rows.folder(folderId)?.let { folderOf(it, vault) }
    }

    override suspend fun getNextFolderSortOrder() = (getAllFoldersOnce().maxOfOrNull { it.sortOrder } ?: -1) + 1

    override suspend fun insertFolder(folder: FolderEntity): Long = inOneGo { vault ->
        val id = rows.insertFolder(FolderRow(folder.id, folder.name, "", folder.uuid))
        rows.setFolderMeta(id, vault.sealFolder(id, folder))
        id
    }

    override suspend fun updateFolderName(folderId: Long, encryptedName: String) = rows.setFolderName(folderId, encryptedName)

    override suspend fun setFolderOrder(folderId: Long, sortOrder: Int) = changeFolder(folderId) { it.copy(sortOrder = sortOrder) }

    override suspend fun deleteFoldersByIds(folderIds: List<Long>) = rows.deleteFolders(folderIds)

    override suspend fun moveNotesToFolder(fromFolderIds: List<Long>, targetFolderId: Long?) =
        changeAll({ it.folderId != null && it.folderId in fromFolderIds }) { it.copy(folderId = targetFolderId) }

    override suspend fun getActiveNoteIdsInFolders(folderIds: List<Long>) = withAll { notes ->
        notes.filter { it.isActive && it.folderId != null && it.folderId in folderIds }.map { it.id }
    }

    override suspend fun setNoteFolder(noteId: Long, folderId: Long?) = change(noteId) { it.copy(folderId = folderId) }

    override suspend fun bulkSetNoteFolder(noteIds: List<Long>, folderId: Long?) = change(noteIds) { it.copy(folderId = folderId) }

    override suspend fun fileUnfiled(noteIds: List<Long>, folderId: Long) =
        change(noteIds) { if (it.folderId == null) it.copy(folderId = folderId) else it }

    override suspend fun getPictureBlobs() = rows.pictureBlobs()

    override suspend fun getPictureBlobsOf(noteIds: List<Long>) = noteIds.chunked(AT_ONCE).flatMap { rows.pictureBlobsOf(it) }
}
