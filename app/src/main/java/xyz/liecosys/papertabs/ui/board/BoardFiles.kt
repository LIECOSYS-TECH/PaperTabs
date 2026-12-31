// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.ProgressMessage
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.OwnerCheck

internal val NOTE_FILES = arrayOf("text/plain", "text/markdown", "text/x-markdown")

internal class BoardFiles(
    val texts: ManagedActivityResultLauncher<Array<String>, List<Uri>>,
    val drawing: ManagedActivityResultLauncher<Array<String>, Uri?>,
    val markdown: ManagedActivityResultLauncher<String, Uri?>
)

@Composable
internal fun BoardPage.rememberFiles(onOpenDrawing: (Uri) -> Unit) = BoardFiles(
    texts = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importTexts(uris)
    },
    drawing = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onOpenDrawing(uri) },
    markdown = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) AppLockSession.whenUnlocked { exportMarkdown(uri) }
    }
)

private fun BoardPage.importTexts(uris: List<Uri>) {
    val folderId = (activeFolderFilter as? FolderFilter.Folder)?.folderId
    AppLockSession.whenUnlocked {
        val app = context.applicationContext as PaperTabsApp
        app.repository.saves.begin()
        app.appScope.launch(Dispatchers.Main) {
            val progress = ProgressMessage("import-files")
            runCatching {
                viewModel.importFiles(viewModel.fileImport(context), uris, folderId) { done, total ->
                    progress.show(resources.getString(R.string.importing_files, done, total))
                }
            }.onSuccess { report ->
                val problems = report.problems
                val only = report.noteIds.singleOrNull()
                progress.finish(
                    message = importMessage(resources, report),
                    tone = if (problems.isEmpty()) SonarTone.SUCCESS else SonarTone.WARNING,
                    actionLabel = when {
                        problems.size > 1 -> resources.getString(R.string.see_why)
                        problems.isEmpty() && only != null -> resources.getString(R.string.open)
                        else -> null
                    },
                    onAction = { if (problems.size > 1) viewModel.fileProblems.value = problems else only?.let(exits.onOpenNote) }
                )
            }.onFailure {
                progress.finish(resources.getString(R.string.import_failed), SonarTone.DESTRUCTIVE)
            }
            app.repository.saves.end()
        }
    }
}

private fun BoardPage.exportMarkdown(uri: Uri) {
    val export = { withLocked: Boolean ->
        viewModel.exportMarkdown(context, uri, withLocked, withPictures = exportsPictures, format = drawingsAs)
    }
    val activity = context as? FragmentActivity
    when {
        viewModel.uiState.value.notes.none { it.note.isLocked } -> export(true)
        activity == null || !OwnerCheck.canAuthenticate(context) -> export(false)
        else -> OwnerCheck.authenticate(
            activity = activity,
            title = resources.getString(R.string.export_locked_title),
            subtitle = resources.getString(R.string.export_locked_reason),
            requireLockedKey = true,
            onSuccess = { export(true) },
            onError = { export(false) }
        )
    }
}
