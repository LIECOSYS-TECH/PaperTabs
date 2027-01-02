// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.ByteBuffer
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureImport
import xyz.liecosys.papertabs.data.voice.CLEAR_BIT_RATE
import xyz.liecosys.papertabs.data.voice.VoiceImport
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal class KeepReport(val noteIds: List<Long>, val found: Int, val unreadable: Int, val missingFiles: Int)

internal suspend fun NoteRepository.importKeep(uri: Uri, onProgress: (Int, Int) -> Unit): KeepReport {
    fun open(): InputStream = appContext.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
    val archive = KeepArchive.notes(open())
    val wanted = archive.notes.flatMap { it.files }.associateBy { it.name }
    val kept = HashMap<String, String>()
    try {
        if (wanted.isNotEmpty()) {
            var done = 0
            KeepArchive.media(open(), wanted.keys) { name, bytes ->
                onProgress(++done, wanted.size)
                if (name !in kept) stored(bytes, wanted.getValue(name).isPicture)?.let { kept[name] = it }
            }
        }
        val folders = foldersFor(archive.notes)
        val notes = archive.notes.map { note ->
            val attached = note.files.mapNotNull { kept[it.name] }.map { QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = it) }
            NewNote(
                title = note.title,
                lines = note.lines + attached,
                colorHex = colorOf(note.color),
                folderId = note.folder?.let(folders::get),
                isPinned = note.isPinned,
                createdAt = note.createdAt,
                updatedAt = note.updatedAt
            )
        }
        val ids = importNotes(notes, null)
        return KeepReport(ids, archive.notes.size + archive.unreadable, archive.unreadable, wanted.size - kept.size)
    } catch (problem: Throwable) {
        pictures.delete(kept.values.mapNotNull { Picture.read(it)?.blob })
        throw problem
    }
}

private val KeepNote.folder: String? get() = label ?: if (isArchived) ARCHIVE else null

private const val ARCHIVE = "\u0000"

private suspend fun NoteRepository.foldersFor(notes: List<KeepNote>): Map<String, Long> {
    val known = getAllFoldersOnce().filter { it.parentId == null }.associateBy({ it.name.lowercase() }, { it.id }).toMutableMap()
    return notes.mapNotNull(KeepNote::folder).distinct().associateWith { name ->
        val shown = if (name == ARCHIVE) text(R.string.archive) else name
        known.getOrPut(shown.lowercase()) { createFolder(shown) }
    }
}

private fun NoteRepository.stored(bytes: ByteArray, isPicture: Boolean): String? = try {
    if (isPicture) {
        val ready = PictureImport.ready(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), isFull = true)
        pictures.add(ready.bytes, ready.width, ready.height).write()
    } else {
        val passing = File.createTempFile("keep", null, appContext.cacheDir)
        try {
            passing.writeBytes(bytes)
            VoiceImport.read(appContext, pictures, Uri.fromFile(passing), CLEAR_BIT_RATE)
        } finally {
            passing.delete()
        }
    }
} catch (problem: Exception) {
    null
} catch (problem: OutOfMemoryError) {
    null
}

private fun colorOf(keep: String): String? = when (keep) {
    "YELLOW" -> "#F6F2B8"
    "RED", "PINK" -> "#F5C6D6"
    "GREEN", "TEAL" -> "#C8E6CE"
    "ORANGE", "BROWN" -> "#F8DEC0"
    "PURPLE" -> "#DFC2E6"
    "BLUE", "CERULEAN" -> PaperPalette.DefaultColorHex
    else -> null
}
