// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.Clipboard
import java.nio.charset.StandardCharsets
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.isEmptyDocument
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.board.NoteSharing
import xyz.liecosys.papertabs.ui.board.writeNoteWithPictures
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.putText
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.written

internal class NoteExports(
    val markdown: ManagedActivityResultLauncher<String, Uri?>,
    val text: ManagedActivityResultLauncher<String, Uri?>,
    val zip: ManagedActivityResultLauncher<String, Uri?>
)

@Composable
internal fun NotePage.rememberExports() = NoteExports(
    markdown = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) write(uri, resources.getString(R.string.saved_markdown)) { viewModel.written(NoteText.Markdown) }
    },
    text = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val message = if (viewModel.shownPictures().isEmpty()) R.string.saved_plain else R.string.saved_plain_only
        if (uri != null) write(uri, resources.getString(message)) { viewModel.written(NoteText.Plain) }
    },
    zip = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) writeZip(uri) }
)

private fun NotePage.write(uri: Uri, doneMessage: String, format: () -> String) {
    AppLockSession.whenUnlocked {
        viewModel.whenReadable { readable ->
            val isNewFile = isEmptyDocument(context, uri)
            val saved = readable && runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(format().toByteArray(StandardCharsets.UTF_8))
                } ?: error("no stream")
            }.isSuccess
            if (!saved && isNewFile) runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            PaperSonarController.show(
                message = if (saved) doneMessage else resources.getString(R.string.export_failed),
                tone = if (saved) SonarTone.SUCCESS else SonarTone.DESTRUCTIVE,
                icon = PaperIcons.ExportFile
            )
        }
    }
}

private fun NotePage.writeZip(uri: Uri) {
    AppLockSession.whenUnlocked {
        viewModel.whenReadable { readable ->
            val app = context.applicationContext as PaperTabsApp
            val name = viewModel.suggestedExportBaseName()
            val title = viewModel.uiState.value.title
            val lines = viewModel.exportLines()
            val format = drawingsAs
            app.repository.saves.begin()
            app.appScope.launch(Dispatchers.Main) {
                val isNewFile = withContext(Dispatchers.IO) { isEmptyDocument(app, uri) }
                val missing = if (!readable) null else withContext(Dispatchers.IO) {
                    runCatching {
                        ZipOutputStream(app.contentResolver.openOutputStream(uri, "wt") ?: error("no stream")).use { zip ->
                            writeNoteWithPictures(zip, viewModel.pictures, name, title, lines, format)
                        }
                    }.getOrNull()
                }
                val saved = missing != null
                if (!saved && isNewFile) runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
                app.repository.saves.end()
                PaperSonarController.show(
                    message = when {
                        !saved -> app.getString(if (isNewFile || !readable) R.string.export_failed else R.string.export_damaged)
                        missing > 0 -> app.getString(R.string.saved_markdown) + ". " + app.resources.getQuantityString(
                            R.plurals.export_skipped_pictures,
                            missing,
                            missing
                        )
                        else -> app.getString(R.string.saved_markdown)
                    },
                    tone = if (!saved) SonarTone.DESTRUCTIVE else if (missing > 0) SonarTone.WARNING else SonarTone.SUCCESS,
                    icon = PaperIcons.ExportFile
                )
            }
        }
    }
}

internal fun NotePage.shareText() = guardLockedExport {
    askPictures(true) { withPictures ->
        val text = viewModel.written(NoteText.Message)
        if (text.isEmpty() && !withPictures) {
            PaperSonarController.show(resources.getString(R.string.nothing_to_share))
        } else if (withPictures) {
            scope.launch {
                runCatching { NoteSharing.shareWithPictures(context, viewModel.pictures, text, viewModel.shownPictures(), drawingsAs) }
                    .onFailure { if (it !is CancellationException) didNotWork(R.string.share_failed) }
            }
        } else {
            runCatching { NoteSharing.shareText(context, text, viewModel.suggestedExportBaseName()) }
                .onFailure { didNotWork(R.string.share_failed) }
        }
    }
}

internal fun NotePage.copyText(clipboard: Clipboard) = guardLockedExport {
    val text = viewModel.written(NoteText.Message)
    if (text.isEmpty()) PaperSonarController.show(resources.getString(R.string.nothing_to_copy))
    else scope.launch { clipboard.putText(context, text) }
}

internal fun NotePage.shareAsPicture() = guardLockedExport {
    askPictures(false) { withPictures ->
        val snapshot = NoteWithLines(
            note = NoteEntity(
                id = uiState.noteId,
                title = fullState.value.title,
                colorHex = uiState.colorHex,
                isPinned = uiState.isPinned,
                isLocked = uiState.isLocked
            ),
            lines = viewModel.exportLines()
        )
        scope.launch {
            runCatching { NoteSharing.shareNoteAsPng(context, snapshot, viewModel.pictures.takeIf { withPictures }) }
                .onFailure { if (it !is CancellationException) didNotWork(R.string.share_failed) }
        }
    }
}

internal fun NotePage.exportMarkdown(exports: NoteExports) = guardLockedExport {
    askPictures(true) { withPictures ->
        AppLockSession.beginBriefExit()
        if (withPictures) {
            exports.zip.launch("${viewModel.suggestedExportBaseName()}.zip")
        } else {
            exports.markdown.launch("${viewModel.suggestedExportBaseName()}.md")
        }
    }
}

internal fun NotePage.exportPlainText(exports: NoteExports) = guardLockedExport {
    AppLockSession.beginBriefExit()
    exports.text.launch("${viewModel.suggestedExportBaseName()}.txt")
}
