// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.isEmptyDocument
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.ui.components.ProgressMessage
import xyz.liecosys.papertabs.ui.components.SonarTone

internal suspend fun MainBoardViewModel.importFiles(
    files: FileImport,
    uris: List<Uri>,
    folderId: Long?,
    onProgress: (Int, Int) -> Unit = { _, _ -> }
): ImportReport = files.run(uris, folderId, onProgress).also { showWhenReady(it.noteIds.firstOrNull()) }

internal fun MainBoardViewModel.fileImport(context: Context) = FileImport.from(context.applicationContext, repository)

fun MainBoardViewModel.exportMarkdown(
    context: Context,
    uri: Uri,
    withLocked: Boolean,
    withPictures: Boolean = false,
    format: SketchFormat = SketchFormat.Png,
    only: Set<Long>? = null
) {
    val app = context.applicationContext
    BackupWork.start(app, uri) {
        val progress = ProgressMessage("export-markdown")
        val isNewFile = withContext(Dispatchers.IO) { isEmptyDocument(app, uri) }
        try {
            val result = withContext(Dispatchers.IO) {
                val out = app.contentResolver.openOutputStream(uri, "wt") ?: error("no stream")
                writeMarkdownZip(repository, out, withLocked, withPictures, format, only) { done, total ->
                    progress.show(text(R.string.exporting_notes, done, total))
                }
            }
            val exported = app.resources.getQuantityString(R.plurals.exported_notes, result.written, result.written)
            val left = listOfNotNull(
                result.lockedLeftOut.takeIf { it > 0 }
                    ?.let { app.resources.getQuantityString(R.plurals.export_skipped_locked, it, it) },
                result.unreadable.takeIf { it > 0 }
                    ?.let { app.resources.getQuantityString(R.plurals.export_skipped_unreadable, it, it) },
                result.missing.takeIf { it > 0 }
                    ?.let { app.resources.getQuantityString(R.plurals.export_skipped_pictures, it, it) }
            )
            progress.finish(
                (listOf(exported) + left).joinToString(". "),
                if (left.isEmpty()) SonarTone.SUCCESS else SonarTone.WARNING
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (isNewFile) withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) } }
            progress.finish(text(if (isNewFile) R.string.export_failed else R.string.export_damaged), SonarTone.WARNING)
        }
    }
}
