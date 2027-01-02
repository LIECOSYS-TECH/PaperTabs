// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import androidx.room.withTransaction
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.local.DamagedNotes
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.OldDetails
import xyz.liecosys.papertabs.data.local.OversizedLine
import xyz.liecosys.papertabs.data.local.VaultCanaryEntity
import xyz.liecosys.papertabs.data.local.WideRows
import xyz.liecosys.papertabs.data.pictures.PictureLine
import xyz.liecosys.papertabs.data.security.DecryptResult
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.ui.components.PaperSonarController

private const val WIDE_WINDOW_MARGIN = 4L * 1024 * 1024
private const val STORED_PIECE_CHARS = 500_000
private const val MAX_STORED_CHARS = 1_000_000
private const val KEY_LINES_ARE_SHORT = "all_lines_are_short"
private const val BLANK_NOTE_MS = 60L * 60L * 1000L
private const val CAMERA_FOLDER = "camera"

suspend fun NoteRepository.makeReadable() = withContext(Dispatchers.Default) {
    val prefs = AppStorage.settings(appContext)
    if (prefs.getBoolean(KEY_LINES_ARE_SHORT, false)) return@withContext
    runCatching { splitOversizedLines() }.onSuccess { allShort ->
        if (allShort) prefs.edit().putBoolean(KEY_LINES_ARE_SHORT, true).apply()
    }
}

suspend fun NoteRepository.tidyUp() = withContext(Dispatchers.IO) {
    runCatching { noteDao.deleteBlankNotes(System.currentTimeMillis() - BLANK_NOTE_MS) }
    runCatching { noteDao.forgetMissingFolders() }
    runCatching {
        if (!DamagedNotes.isSetAside(appContext) && noteDao.getAllNoteIdsOnce().isNotEmpty()) {
            pictures.keepOnly(noteDao.getPictureBlobs().toSet() + VoiceInbox.blobs(appContext), System.currentTimeMillis() - BLANK_NOTE_MS)
        }
    }
    runCatching {
        File(appContext.cacheDir, CAMERA_FOLDER).listFiles()
            ?.filter { it.lastModified() < System.currentTimeMillis() - BLANK_NOTE_MS }
            ?.forEach { it.delete() }
    }
}

suspend fun NoteRepository.fillNewFields() = withContext(Dispatchers.Default) {
    runCatching { noteDao.fillMissingUuids() }
    runCatching {
        if (noteDao.getVaultCanary() == null) {
            noteDao.saveVaultCanary(VaultCanaryEntity(canary = vault.newCanary()))
        }
    }
}

internal suspend fun NoteRepository.splitOversizedLines(): Boolean {
    val oversized = noteDao.getOversizedLines(MAX_STORED_CHARS)
    val left = oversized.filterNot { runCatching { splitOversizedLine(it) }.getOrDefault(false) }
    WideRows.windowBytes = if (left.isEmpty()) 0L else left.maxOf { it.length } + WIDE_WINDOW_MARGIN
    return left.isEmpty()
}

private suspend fun NoteRepository.splitOversizedLine(row: OversizedLine): Boolean {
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

internal fun NoteRepository.splitLongLines(lines: List<NoteLineEntity>): List<NoteLineEntity> {
    if (lines.none { it.text.length > LongText.MAX_LINE_CHARS }) return lines
    return lines.flatMap { line ->
        LongText.split(line.text).also(::announceSplit).mapIndexed { index, part ->
            line.copy(id = if (index == 0) line.id else 0L, text = part, uuid = if (index == 0) line.uuid else null)
        }
    }
}

fun NoteRepository.announceSplit(parts: List<String>) {
    if (parts.size < 2) return
    PaperSonarController.show(appContext.getString(R.string.long_text_split, parts.size))
}

internal suspend fun NoteRepository.forgetDeletedText() = withContext(Dispatchers.IO) { runCatching {
    database.emptyTheLog()
    OldDetails.forgetCopy(appContext, evenNow = true)
} }

suspend fun NoteRepository.rescheduleTimers() {
    val now = System.currentTimeMillis()
    noteDao.getUpcomingDestructNotes(now).forEach { note ->
        NoteReminderScheduler.scheduleDestruct(appContext, note.id, note.destructAt ?: return@forEach, note.destructNotifyMinutes)
    }
    cleanupExpiredDestructNotes()
}
