// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.Context
import android.content.res.Resources
import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.repository.KeepReport
import xyz.liecosys.papertabs.data.repository.NewNote
import xyz.liecosys.papertabs.data.repository.NotFromKeep
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.importKeep
import xyz.liecosys.papertabs.data.repository.importNotes
import xyz.liecosys.papertabs.ui.components.plainError
import xyz.liecosys.papertabs.ui.editor.parseNote

internal class FileProblem(val name: String, val reason: String)

internal class ImportReport(
    val noteIds: List<Long>,
    val chosen: Int,
    val problems: List<FileProblem>
)

internal class FileImport(
    private val repository: NoteRepository,
    private val read: (Uri) -> Result<TextFile>,
    private val nameOf: (Uri) -> String,
    private val isZip: (Uri) -> Boolean = { false }
) {
    suspend fun run(uris: List<Uri>, folderId: Long?, onProgress: (Int, Int) -> Unit): ImportReport =
        withContext(Dispatchers.IO) {
            val problems = mutableListOf<FileProblem>()
            val (zips, texts) = uris.partition(isZip)
            val fromKeep = zips.map { importKeep(it, problems, onProgress) }
            val total = texts.size.coerceAtMost(TextLimits.FILES)
            val notes = texts.take(TextLimits.FILES).mapIndexedNotNull { index, uri ->
                onProgress(index + 1, total)
                read(uri).mapCatching { file ->
                    val parsed = parseNote(file.name, file.text)
                    if (parsed.isCut) problems += FileProblem(file.name, text(R.string.file_cut))
                    NewNote(
                        title = parsed.title,
                        lines = parsed.lines.map { QuickCaptureLineInput(it.text, it.lineType, it.isChecked, isIndented = it.isIndented) }
                    )
                }.getOrElse { failure ->
                    if (failure is CancellationException) throw failure
                    problems += FileProblem(nameOf(uri), plainError(::text, failure, R.string.file_unreadable))
                    null
                }
            }
            texts.drop(TextLimits.FILES).forEach {
                problems += FileProblem(nameOf(it), repository.text(R.string.file_over_limit, TextLimits.FILES))
            }
            ImportReport(
                noteIds = repository.importNotes(notes, folderId) + fromKeep.flatMap { it?.noteIds.orEmpty() },
                chosen = texts.size + fromKeep.sumOf { it?.found ?: 1 },
                problems = problems
            )
        }

    private suspend fun importKeep(uri: Uri, problems: MutableList<FileProblem>, onProgress: (Int, Int) -> Unit): KeepReport? = try {
        repository.importKeep(uri, onProgress).also {
            if (it.unreadable > 0) problems += FileProblem(nameOf(uri), repository.text(R.string.keep_notes_unreadable, it.unreadable))
            if (it.missingFiles > 0) problems += FileProblem(nameOf(uri), repository.text(R.string.keep_files_missing, it.missingFiles))
        }
    } catch (problem: NotFromKeep) {
        problems += FileProblem(nameOf(uri), text(R.string.keep_not_found))
        null
    } catch (problem: IOException) {
        problems += FileProblem(nameOf(uri), text(R.string.file_unreadable))
        null
    }

    private fun text(id: Int) = repository.text(id)

    companion object {
        fun from(context: Context, repository: NoteRepository) = FileImport(
            repository,
            read = { readTextFile(context, it) },
            nameOf = { resolveBoardImportName(context, it) },
            isZip = {
                context.contentResolver.getType(it) == "application/zip" || resolveBoardImportName(context, it).endsWith(".zip", ignoreCase = true)
            }
        )
    }
}

internal fun importMessage(resources: Resources, report: ImportReport): String {
    val made = report.noteIds.size
    val problem = report.problems.singleOrNull()
    val imported = when {
        made == 0 && problem != null -> null
        made < report.chosen -> resources.getString(R.string.imported_some, made, report.chosen)
        else -> resources.getQuantityString(R.plurals.imported_notes, made, made)
    }
    return listOfNotNull(imported, problem?.let { resources.getString(R.string.file_problem, it.name, it.reason) }).joinToString(". ")
}
