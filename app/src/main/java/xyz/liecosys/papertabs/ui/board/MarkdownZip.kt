// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.ui.editor.MarkedLine
import xyz.liecosys.papertabs.ui.editor.NoteText
import xyz.liecosys.papertabs.ui.editor.safeFileName
import xyz.liecosys.papertabs.ui.editor.writeNote

internal class MarkdownExport(val written: Int, val lockedLeftOut: Int, val unreadable: Int, val missing: Int = 0)

internal suspend fun writeMarkdownZip(
    repository: NoteRepository,
    out: OutputStream,
    withLocked: Boolean,
    withPictures: Boolean = false,
    format: SketchFormat = SketchFormat.Png,
    only: Set<Long>? = null,
    onProgress: (Int, Int) -> Unit
): MarkdownExport = withContext(Dispatchers.IO) {
    val notes = repository.getAllNotesOnce().filter { only == null || it.note.id in only }
    val folders = repository.getAllFoldersOnce().associateBy { it.id }
    fun pathOf(folderId: Long?): String {
        val folder = folders[folderId] ?: return ""
        val parent = folder.parentId?.let { folders[it] }
        return listOfNotNull(parent, folder).joinToString("") { safeFileName(it.name, "Folder") + "/" }
    }

    val used = HashSet<String>()
    var written = 0
    var locked = 0
    var unreadable = 0
    var missing = 0
    ZipOutputStream(out).use { zip ->
        notes.forEachIndexed { index, item ->
            ensureActive()
            onProgress(index + 1, notes.size)
            if (item.note.isLocked && (!withLocked || item.isSealed)) {
                locked++
                return@forEachIndexed
            }
            if (item.hasLostText) {
                unreadable++
                return@forEachIndexed
            }
            val base = pathOf(item.note.folderId) + safeFileName(item.note.title, "Note_${index + 1}")
            val name = generateSequence(1) { it + 1 }
                .map { if (it == 1) "$base.md" else "${base}_$it.md" }
                .first { used.add(it.lowercase()) }
            if (withPictures) {
                missing += writeNoteWithPictures(
                    zip,
                    repository.pictures,
                    name.removeSuffix(".md"),
                    item.note.title,
                    item.sortedLines(),
                    format
                )
            } else {
                val lines = item.sortedLines().filter { it.lineType != NoteLineEntity.TYPE_PICTURE }
                    .map { MarkedLine(it.lineType, it.text, it.isChecked, it.isIndented) }
                zip.putNextEntry(ZipEntry(name))
                zip.write(writeNote(item.note.title, lines, NoteText.Markdown).toByteArray())
                zip.closeEntry()
            }
            written++
        }
    }
    MarkdownExport(written, locked, unreadable, missing)
}
