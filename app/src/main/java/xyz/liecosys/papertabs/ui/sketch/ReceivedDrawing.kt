// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.createNoteFromQuickCaptureLines
import xyz.liecosys.papertabs.data.security.NewerBackupException
import xyz.liecosys.papertabs.data.security.WrongPassphraseException
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.DamagedDrawing
import xyz.liecosys.papertabs.data.sketch.NewerDrawing
import xyz.liecosys.papertabs.data.sketch.SketchPicture
import xyz.liecosys.papertabs.data.sketch.SketchShare
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.ui.board.BusyBar
import xyz.liecosys.papertabs.ui.board.PassphraseField
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

internal fun isDrawingFile(context: Context, uri: Uri): Boolean = runCatching {
    context.contentResolver.openInputStream(uri)?.use { SketchShare.startsLikeDrawing(it.readNBytes(SketchShare.HEAD_BYTES)) }
}.getOrNull() == true

internal fun drawingProblem(problem: Throwable, otherwise: Int): Int {
    val causes = generateSequence(problem) { it.cause }.take(8).toList()
    return when {
        causes.any { it is OutOfMemoryError } -> R.string.drawing_low_memory
        causes.any { it is NewerDrawing || it is NewerBackupException } -> R.string.drawing_newer
        else -> otherwise
    }
}

internal suspend fun noteFromDrawing(repository: NoteRepository, sketch: StoredSketch): Long {
    repository.saves.begin()
    try {
        val written = withContext(Dispatchers.IO) { repository.pictures.add(sketch).write() }
        val lines = listOf(
            QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = written),
            QuickCaptureLineInput("", NoteLineEntity.TYPE_TEXT)
        )
        return repository.createNoteFromQuickCaptureLines("", lines, AppSettings.defaultNoteColor.value)
    } finally {
        repository.saves.end()
    }
}

private class Opened(val stored: StoredSketch, val picture: Bitmap)

internal fun readTyped(bytes: ByteArray, passphrase: String?): StoredSketch = try {
    SketchShare.read(bytes, passphrase)
} catch (problem: WrongPassphraseException) {
    val trimmed = passphrase.orEmpty().trim()
    if (trimmed.isEmpty() || trimmed == passphrase) throw problem
    SketchShare.read(bytes, trimmed)
}

private const val PREVIEW_SIDE = 900

@Composable
internal fun ReceivedDrawing(uri: Uri, repository: NoteRepository, onDismiss: () -> Unit, onAdded: (Long) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val isDark = PaperPalette.isDarkMode
    var file by remember { mutableStateOf<ByteArray?>(null) }
    var opened by remember { mutableStateOf<Opened?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(true) }
    var passphrase by remember { mutableStateOf("") }

    suspend fun open(bytes: ByteArray, with: String?) {
        isBusy = true
        error = null
        try {
            opened = withContext(Dispatchers.Default) {
                val stored = readTyped(bytes, with)
                Opened(stored, SketchPicture.drawn(context, stored.sketch, PREVIEW_SIDE, isDark))
            }
            passphrase = ""
        } catch (problem: CancellationException) {
            throw problem
        } catch (problem: Throwable) {
            error = resources.getString(
                if (problem is WrongPassphraseException) R.string.drawing_wrong_passphrase
                else drawingProblem(problem, R.string.drawing_damaged)
            )
        }
        isBusy = false
    }
    LaunchedEffect(uri) {
        try {
            val bytes = withContext(Dispatchers.IO) { checkNotNull(context.contentResolver.openInputStream(uri)).use(SketchShare::load) }
            file = bytes
            if (SketchShare.isLocked(bytes)) isBusy = false else open(bytes, null)
        } catch (problem: CancellationException) {
            throw problem
        } catch (problem: Throwable) {
            error = resources.getString(
                drawingProblem(problem, if (problem is DamagedDrawing) R.string.drawing_damaged else R.string.not_our_file)
            )
            isBusy = false
        }
    }
    val known = opened
    val asks = known == null && file?.let(SketchShare::isLocked) == true
    val unlock: () -> Unit = {
        val bytes = file
        if (bytes != null && passphrase.isNotEmpty() && !isBusy) scope.launch { open(bytes, passphrase) }
    }
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (asks) R.string.drawing_locked else R.string.drawing_received)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (known != null) {
                    DrawingPreview(known)
                }
                if (asks) {
                    DrawingPassphrase(passphrase, isBusy, onUnlock = unlock, onChange = {
                        passphrase = it
                        error = null
                    })
                }
                error?.let { Text(it, color = PaperPalette.DeleteIconTint, style = MaterialTheme.typography.bodySmall) }
                if (isBusy) BusyBar(stringResource(R.string.drawing_opening), null)
            }
        },
        dismissButton = { PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            if (asks) {
                PaperButton(primary = true, enabled = !isBusy && passphrase.isNotEmpty(), onClick = unlock) {
                    Text(stringResource(R.string.open))
                }
            } else if (known != null) {
                PaperButton(primary = true, enabled = !isBusy, onClick = add@{
                    if (isBusy) return@add
                    isBusy = true
                    scope.launch {
                        runCatching { noteFromDrawing(repository, known.stored) }.onSuccess(onAdded).onFailure {
                            if (it is CancellationException) throw it
                            error = resources.getString(R.string.board_save_failed)
                            isBusy = false
                        }
                    }
                }) { Text(stringResource(R.string.drawing_add)) }
            }
        }
    )
}

@Composable
private fun DrawingPreview(drawing: Opened) {
    Image(
        drawing.picture.asImageBitmap(), stringResource(R.string.drawing_board),
        Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(PaperTokens.CornerMedium)), contentScale = ContentScale.Fit
    )
    Text(
        stringResource(if (drawing.stored.isPartial) R.string.drawing_newer_parts else R.string.drawing_received_about),
        style = MaterialTheme.typography.bodySmall,
        color = PaperPalette.MutedOliveTaupe
    )
}

@Composable
private fun DrawingPassphrase(passphrase: String, isBusy: Boolean, onChange: (String) -> Unit, onUnlock: () -> Unit) {
    var isShown by remember { mutableStateOf(false) }
    Text(stringResource(R.string.drawing_locked_about), style = MaterialTheme.typography.bodyMedium)
    PassphraseField(
        value = passphrase,
        onValueChange = onChange,
        label = stringResource(R.string.drawing_passphrase),
        isShown = isShown,
        onShownChange = { isShown = it },
        enabled = !isBusy,
        contentType = ContentType.Password,
        imeAction = ImeAction.Done,
        onAction = onUnlock
    )
}
