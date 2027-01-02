// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureLine
import xyz.liecosys.papertabs.data.security.DecryptResult
import xyz.liecosys.papertabs.data.security.LockedKeyException
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater
import xyz.liecosys.papertabs.widget.WidgetTextRenderer

internal fun NoteRepository.encryptLineText(noteId: Long, text: String, locked: Boolean): String {
    val aad = "note:$noteId:line"
    val inner = vault.encrypt(text, aad)
    if (inner.isNotEmpty()) DecryptCache.put(DecryptCache.keyOf(aad, inner), text)
    return if (locked) LockedNoteVault.wrapChecked(inner, aad) else inner
}

internal fun NoteRepository.encryptLine(noteId: Long, line: NoteLineEntity, locked: Boolean): String {
    val picture = line.picture ?: return encryptLineText(noteId, line.text, locked)
    val blob = requireNotNull(Picture.read(picture)).blob
    return PictureLine.stored(blob, encryptLineText(noteId, picture, locked))
}

internal fun NoteRepository.isWrapped(stored: String) = LockedNoteVault.isWrapped(PictureLine.body(stored))

internal fun NoteRepository.unwrapLineToVault(noteId: Long, stored: String): String? {
    if (!isWrapped(stored)) return stored
    val inner = LockedNoteVault.unwrap(PictureLine.body(stored), "note:$noteId:line") ?: return null
    return PictureLine.stored(PictureLine.blobOf(stored), inner)
}

suspend fun NoteRepository.migrateLockedNotes(): Int = withContext(Dispatchers.Default) {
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

internal suspend fun NoteRepository.titleToStore(noteId: Long, title: String): String {
    val aad = "note:$noteId:title"
    val before = noteDao.getNoteTitle(noteId)
    if (before != null && (decryptCached(before, aad) as? DecryptResult.Success)?.text == title) return before
    return vault.encrypt(title, aad).also { if (it.isNotEmpty()) DecryptCache.put(DecryptCache.keyOf(aad, it), title) }
}

internal fun NoteRepository.isStoredAs(noteId: Long, stored: String, text: String, locked: Boolean): Boolean {
    if (stored.isEmpty() || text.isEmpty()) return stored == text
    if (isWrapped(stored) != locked) return false
    val inner = unwrapLineToVault(noteId, stored) ?: return false
    return (decryptCached(PictureLine.body(inner), "note:$noteId:line") as? DecryptResult.Success)?.text == text
}

suspend fun NoteRepository.setLocked(noteId: Long, isLocked: Boolean) = withContext(Dispatchers.Default) {
    val raw = noteDao.getNoteWithLines(noteId) ?: return@withContext
    if (raw.note.isLocked == isLocked) return@withContext
    if (isLocked && !LockedNoteVault.isUnsealed()) throw LockedKeyException()
    val rewritten = raw.lines.map { line ->
        val inner = unwrapLineToVault(noteId, line.text)
            ?: throw LockedKeyException()
        val body = PictureLine.body(inner)
        line.copy(
            text = PictureLine.stored(
                PictureLine.blobOf(inner),
                if (isLocked) LockedNoteVault.wrapChecked(body, "note:$noteId:line") else body
            )
        )
    }
    database.withTransaction {
        val now = noteDao.getLinesForNote(noteId).associate { it.id to it.text }
        check(now == raw.lines.associate { it.id to it.text }) { "The note changed meanwhile." }
        noteDao.setLocked(noteId, isLocked)
        noteDao.updateLineTexts(rewritten.filterIndexed { index, line -> line.text != raw.lines[index].text })
    }
    forgetRetouch(noteId)
    VoicePlayer.noteLocked(noteId, isLocked)
    if (isLocked) {
        ReminderNotices.cancelReminder(appContext, noteId)
        ReminderNotices.cancelDestruct(appContext, noteId)
    }
    if (isLocked) WidgetTextRenderer.forget()
    PaperNoteWidgetUpdater.updateAll(appContext)
}
