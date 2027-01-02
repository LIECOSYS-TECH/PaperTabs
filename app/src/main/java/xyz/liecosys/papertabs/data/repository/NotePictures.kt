// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import androidx.room.withTransaction
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.local.DamagedNotes
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureLine
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.voice.VoiceHolder
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.widget.EditorWidgetRefresh

private const val RETOUCHED = "retouched"

suspend fun NoteRepository.pictureBlobs(): Set<String> = withContext(Dispatchers.IO) { noteDao.getPictureBlobs().toSet() }

suspend fun NoteRepository.picturesHere(): Map<String, Picture> = withContext(Dispatchers.Default) {
    decryptNotes(noteDao.getLockedNotesWithLinesOnce() + noteDao.getAllUnlockedNotesWithLinesIncludingTrash())
        .flatMap { it.lines }.mapNotNull { line -> line.picture?.let(Picture::read) }.associateBy { it.blob }
}

internal suspend fun NoteRepository.removeIfBlank(noteId: Long, except: VoiceHolder) {
    val note = getNoteWithLines(noteId) ?: return
    val isBlank = !note.hasDecryptError && !note.isSealed && note.note.title.isBlank() && note.note.reminderAt == null &&
        note.note.destructAt == null &&
        note.lines.all { it.text.isBlank() && it.picture == null }
    if (
        isBlank &&
        !VoiceInbox.isWaitingFor(appContext, noteId) &&
        !VoiceInbox.isHeld(noteId, except) &&
        VoiceRecorder.live.value?.noteId != noteId
    ) permanentlyDelete(noteId)
}

suspend fun NoteRepository.gotSomethingNew(noteId: Long, known: Set<String>): Boolean =
    noteDao.getPictureBlobsOf(listOf(noteId)).any { it !in known }

internal fun NoteRepository.hold(holder: PictureHolder) {
    holders += holder
}

internal suspend fun NoteRepository.letGo(holder: PictureHolder) {
    holders -= holder
    if (holder.wanted.isNotEmpty()) forgetPictures(holder.wanted.toList())
}

suspend fun NoteRepository.forgetPictures(blobs: List<String>) = withContext(Dispatchers.IO) {
    val free = blobs.filter { blob -> holders.none { holder -> (blob in holder.blobs).also { if (it) holder.wanted += blob } } }
    runCatching { pictures.delete(free - noteDao.getPictureBlobs().toSet() - VoiceInbox.blobs(appContext)) }
}

internal val NoteRepository.retouched get() = File(appContext.filesDir, RETOUCHED)

internal fun NoteRepository.keepRetouch(noteId: Long, retouch: Retouch, locked: Boolean) = runCatching {
    val line = NoteLineEntity(
        noteId = noteId,
        text = "",
        isChecklist = false,
        isChecked = false,
        lineOrder = 0,
        lineType = NoteLineEntity.TYPE_PICTURE,
        picture = retouch.picture.write()
    )
    val draft = File(appContext.filesDir, "$RETOUCHED.new")
    draft.writeText("$noteId\n${retouch.isCrop}\n${encryptLine(noteId, line, locked)}")
    check(draft.renameTo(retouched))
}.isSuccess

internal suspend fun NoteRepository.retouchOf(noteId: Long): Retouch? = withContext(Dispatchers.Default) {
    runCatching {
        val (id, isCrop, stored) = retouched.takeIf { it.isFile }?.readText()?.split('\n', limit = 3) ?: return@runCatching null
        if (id.toLong() != noteId) return@runCatching null
        val line = NoteLineEntity(
            noteId = noteId,
            text = stored,
            isChecklist = false,
            isChecked = false,
            lineOrder = 0,
            lineType = NoteLineEntity.TYPE_PICTURE
        )
        decryptLine(noteId, line).takeUnless { it.failed }?.line?.picture?.let(Picture::read)?.let { Retouch(it, isCrop.toBoolean()) }
    }.getOrNull()
}

internal fun NoteRepository.forgetRetouch(noteId: Long) {
    runCatching { if (retouched.isFile && retouched.bufferedReader().use { it.readLine() } == noteId.toString()) retouched.delete() }
}

suspend fun NoteRepository.hasPicture(blob: String): Boolean = withContext(Dispatchers.IO) { blob in noteDao.getPictureBlobs() }

suspend fun NoteRepository.addVoice(noteId: Long, written: String, replaces: String? = null, wasLocked: Boolean = false): Boolean =
    withContext(Dispatchers.Default) {
        val voice = Picture.read(written) ?: return@withContext true
        val added = database.withTransaction {
            val locked = noteDao.isNoteLocked(noteId)
            if (locked == null) return@withTransaction null
            if (locked && !LockedNoteVault.isUnsealed()) return@withTransaction false
            val stored = noteDao.getLinesForNote(noteId).sortedBy { it.lineOrder }
            val blobs = stored.map { line -> unwrapLineToVault(noteId, line.text)?.let(PictureLine::blobOf) }
            if (voice.blob in blobs) return@withTransaction true
            val old = replaces?.let { stored.getOrNull(blobs.indexOf(it)) }
            val line = NoteLineEntity(
                noteId = noteId,
                text = "",
                isChecklist = false,
                isChecked = false,
                lineOrder = 0,
                lineType = NoteLineEntity.TYPE_PICTURE,
                picture = written
            )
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
                colorHex = noteDao.getNote(noteId)?.colorHex ?: AppSettings.defaultNoteColor.value,
                updatedAt = System.currentTimeMillis(),
                lines = rows.mapIndexed { index, row -> row.copy(lineOrder = index) },
                stored = stored
            )
            true
        }
        if (added == null) {
            if (wasBurned(noteId)) return@withContext true
            if (wasLocked) return@withContext !DamagedNotes.isSetAside(appContext)
            importNotes(
                listOf(
                    NewNote(
                        "",
                        listOf(
                            QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = written),
                            QuickCaptureLineInput("", NoteLineEntity.TYPE_TEXT)
                        )
                    )
                ),
                null
            )
            return@withContext true
        }
        if (added) EditorWidgetRefresh.noteSaved(appContext, noteId)
        added
    }
