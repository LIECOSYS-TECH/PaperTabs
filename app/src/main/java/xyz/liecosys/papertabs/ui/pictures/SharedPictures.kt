// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.PictureImport
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.createNoteFromQuickCaptureLines
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal suspend fun noteFromPictures(context: Context, repository: NoteRepository, uris: List<Uri>, isFull: Boolean): Pair<Long?, Int> {
    repository.saves.begin()
    try {
        val added = withContext(Dispatchers.Default) {
            uris.mapNotNull { uri ->
                runCatching {
                    val ready = PictureImport.read(context.contentResolver, uri, isFull)
                    repository.pictures.add(ready.bytes, ready.width, ready.height).write()
                }.getOrNull()
            }
        }
        if (added.isEmpty()) return null to uris.size
        val lines = added.map { QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = it) } +
            QuickCaptureLineInput("", NoteLineEntity.TYPE_TEXT)
        val id = repository.createNoteFromQuickCaptureLines("", lines, AppSettings.defaultNoteColor.value, AppSettings.quickFolder.value)
        return id to uris.size - added.size
    } finally {
        repository.saves.end()
    }
}

@Composable
internal fun SharedPicturesQuestion(count: Int, onDismiss: () -> Unit, onAdd: (Boolean) -> Unit) {
    val asksSize by AppSettings.fullPictures.collectAsStateWithLifecycle()
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.new_note_from_pictures, count, count)) },
        text = { Text(stringResource(R.string.new_note_from_pictures_about)) },
        dismissButton = {
            if (asksSize) {
                PaperButton(onClick = { onAdd(false) }) { Text(stringResource(R.string.add_smaller)) }
            } else {
                PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
        confirmButton = {
            PaperButton(primary = true, onClick = { onAdd(asksSize) }) {
                Text(stringResource(if (asksSize) R.string.add_full_quality else R.string.add))
            }
        }
    )
}
