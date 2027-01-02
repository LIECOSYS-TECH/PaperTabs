// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.pictures.PictureLine
import xyz.liecosys.papertabs.data.security.DecryptResult
import xyz.liecosys.papertabs.data.settings.AppSettings

private const val NOT_READ_YET = "…"
private const val PREVIEW_ABOVE_LINES = 200
private const val PREVIEW_LINES = 8
private const val DECRYPT_CHUNK = 250

internal fun NoteRepository.decryptCached(stored: String, aad: String): DecryptResult {
    if (stored.isEmpty()) return vault.decryptChecked(stored, aad)
    val key = DecryptCache.keyOf(aad, stored)
    DecryptCache.get(key)?.let { return DecryptResult.Success(it) }
    val res = vault.decryptChecked(stored, aad)
    if (res is DecryptResult.Success) DecryptCache.put(key, res.text)
    return res
}

internal class ReadLine(val line: NoteLineEntity, val failed: Boolean = false, val sealed: Boolean = false)

private fun NoteLineEntity.holding(stored: String, plain: String) =
    if (PictureLine.blobOf(stored) == null) copy(text = plain) else copy(text = "", picture = plain)

internal fun NoteRepository.decryptLine(noteId: Long, line: NoteLineEntity): ReadLine {
    val aad = "note:$noteId:line"
    val inner = unwrapLineToVault(noteId, line.text)
        ?: return ReadLine(line.copy(text = ""), failed = true, sealed = true)
    return when (val res = decryptCached(PictureLine.body(inner), aad)) {
        is DecryptResult.Success -> ReadLine(line.holding(inner, res.text))
        is DecryptResult.Failure -> ReadLine(line.copy(text = ""), failed = true)
    }
}

private suspend fun NoteRepository.decryptNote(item: NoteWithLines): NoteWithLines = coroutineScope {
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
        goneFolder = goneFolderOf(item.note)?.folderName()
    }
}

internal fun NoteRepository.goneFolderOf(note: NoteEntity): String? {
    val stored = note.trashedFolderName?.takeIf { note.folderId == null } ?: return null
    return (decryptCached(stored, "note:${note.id}:folder") as? DecryptResult.Success)?.text?.ifBlank { null }
}

private fun NoteRepository.previewNote(item: NoteWithLines): NoteWithLines {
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

private fun NoteRepository.readForBoard(item: NoteWithLines, before: ReadyNote?): NoteWithLines {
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
    val shownTitle = title.orEmpty().takeUnless { item.isDamaged && AppSettings.hideLockedTitles.value }.orEmpty()
    return NoteWithLines(item.note.copy(title = shownTitle), lines).also {
        it.isDamaged = item.isDamaged
        it.hasDecryptError = item.isDamaged || hasFailed || isSealed
        it.isSealed = isSealed && !item.isDamaged
        it.goneFolder = goneFolderOf(item.note)?.folderName()
    }
}

internal fun NoteRepository.readLine(noteId: Long, line: NoteLineEntity): ReadLine {
    val aad = "note:$noteId:line"
    val inner = unwrapLineToVault(noteId, line.text) ?: return ReadLine(line.copy(text = ""), failed = true, sealed = true)
    val body = PictureLine.body(inner)
    val text = DecryptCache.get(DecryptCache.keyOf(aad, body)) ?: (vault.decryptChecked(body, aad) as? DecryptResult.Success)?.text
    return ReadLine(if (text == null) line.copy(text = "") else line.holding(inner, text), failed = text == null)
}

private suspend fun NoteRepository.readForBoard(stored: List<NoteWithLines>, ready: ReadyNotes): List<NoteWithLines> = coroutineScope {
    val before = ready.now()
    val read = stored.map { item ->
        async(Dispatchers.Default) { ReadyNote(item, readForBoard(item, before.notes[item.note.id])) }
    }.awaitAll()
    ready.keep(before, read)
    read.map { it.shown }
}

internal suspend fun NoteRepository.decryptNotes(items: List<NoteWithLines>): List<NoteWithLines> = coroutineScope {
    items.map { async(Dispatchers.Default) { decryptNote(it) } }.awaitAll()
}

private fun NoteRepository.needsPreview(stored: List<NoteWithLines>) =
    DecryptCache.board.now().notes.isEmpty() && stored.sumOf { it.lines.size } > PREVIEW_ABOVE_LINES

private suspend fun NoteRepository.previewsOf(stored: List<NoteWithLines>): List<NoteWithLines> = boardReading.withLock {
    coroutineScope { stored.map { async(Dispatchers.Default) { previewNote(it) } }.awaitAll() }
}

suspend fun NoteRepository.readBoardAhead() = withContext(Dispatchers.Default) {
    val stored = noteDao.observeAllNotesWithLines().first()
    if (needsPreview(stored)) previewsOf(stored) else boardReading.withLock { readForBoard(stored, DecryptCache.board) }
}

fun NoteRepository.observeAllNotes(): Flow<List<NoteWithLines>> =
    noteDao.observeAllNotesWithLines()
        .transform { stored ->
            if (needsPreview(stored)) emit(previewsOf(stored))
            emit(boardReading.withLock { readForBoard(stored, DecryptCache.board) })
        }
        .withoutExpired()
        .flowOn(Dispatchers.Default)

fun NoteRepository.observeTrashedNotes(): Flow<List<NoteWithLines>> =
    noteDao.observeTrashedNotesWithLines()
        .map { readForBoard(it, DecryptCache.trash) }
        .withoutExpired()
        .flowOn(Dispatchers.Default)

suspend fun NoteRepository.getAllNotesOnce(): List<NoteWithLines> = withContext(Dispatchers.Default) {
    decryptNotes(noteDao.getAllNotesWithLinesOnce())
}

suspend fun NoteRepository.getNoteWithLines(noteId: Long): NoteWithLines? = withContext(Dispatchers.Default) {
    noteDao.getNoteWithLines(noteId)?.let { decryptNote(it) }
}

suspend fun NoteRepository.getNotesWithTimer(): List<NoteEntity> = withContext(Dispatchers.Default) {
    noteDao.getUpcomingDestructNotes(System.currentTimeMillis())
        .filter { it.deletedAt == null }
        .mapNotNull { getNoteWithLines(it.id)?.note }
}
