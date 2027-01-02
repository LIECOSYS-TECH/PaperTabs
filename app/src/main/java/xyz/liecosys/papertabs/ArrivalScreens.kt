// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.DamagedNotes
import xyz.liecosys.papertabs.data.repository.NewNote
import xyz.liecosys.papertabs.data.repository.importNotes
import xyz.liecosys.papertabs.data.repository.keepNote
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.ui.board.BackupRestoreDialog
import xyz.liecosys.papertabs.ui.board.fileImport
import xyz.liecosys.papertabs.ui.board.importFiles
import xyz.liecosys.papertabs.ui.board.isBackupFile
import xyz.liecosys.papertabs.ui.board.resolveBoardImportName
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.whileShowing
import xyz.liecosys.papertabs.ui.pictures.MOST_AT_ONCE
import xyz.liecosys.papertabs.ui.pictures.SharedPicturesQuestion
import xyz.liecosys.papertabs.ui.pictures.noteFromPictures
import xyz.liecosys.papertabs.ui.pictures.sayIfTooMany
import xyz.liecosys.papertabs.ui.security.OwnerCheck
import xyz.liecosys.papertabs.ui.sketch.ReceivedDrawing
import xyz.liecosys.papertabs.ui.sketch.isDrawingFile
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.voice.VoiceStart
import xyz.liecosys.papertabs.ui.voice.noteFromAudio

@Stable
internal class BackupOpener(isShown: MutableState<Boolean>, onlyRestore: MutableState<Boolean>, from: MutableState<Uri?>) {
    var isShown by isShown
        private set
    var onlyRestore by onlyRestore
        private set
    var from by from
        private set

    fun open() {
        isShown = true
    }

    fun openToRestore() {
        onlyRestore = true
        isShown = true
    }

    fun openWith(file: Uri) {
        from = file
        isShown = true
    }

    fun close() {
        isShown = false
        onlyRestore = false
        from = null
    }
}

@Composable
internal fun rememberBackupOpener(): BackupOpener {
    val isShown = rememberSaveable { mutableStateOf(false) }
    val onlyRestore = rememberSaveable { mutableStateOf(false) }
    val from = rememberSaveable { mutableStateOf<Uri?>(null) }
    return remember { BackupOpener(isShown, onlyRestore, from) }
}

@Composable
internal fun AppPages.BackupSheet(locked: Boolean) {
    LaunchedEffect(locked) { if (!locked && DamagedNotes.takesRestore(activity.application)) backup.openToRestore() }
    LaunchedEffect(arrivals.backup, locked) {
        if (!arrivals.backup || locked) return@LaunchedEffect
        arrivals.backup = false
        backup.open()
    }
    if (backup.isShown) key(backup.from) {
        BackupRestoreDialog(
            viewModel = boardViewModel,
            onDismiss = backup::close,
            onOpenNote = ::openNote,
            onOpenFolder = ::openFolder,
            startWith = backup.from,
            onlyRestore = backup.onlyRestore || backup.from != null
        )
    }
}

@Composable
internal fun AppPages.TakesArrivals(locked: Boolean) {
    val app = activity.application as PaperTabsApp
    var drawingFrom by rememberSaveable { mutableStateOf<Uri?>(null) }
    var textFile by remember { mutableStateOf<Pair<String, Uri>?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(arrivals.audio, locked) {
        val uris = arrivals.audio
        if (uris.isEmpty() || locked || app.awaitVault() != VaultInitState.Ready) return@LaunchedEffect
        arrivals.audio = emptyList()
        app.appScope.launch(Dispatchers.Main) {
            val (newId, failed) = whileShowing(activity.getString(R.string.voice_adding), "voice-adding") {
                noteFromAudio(app, repository, uris.take(MOST_AT_ONCE))
            }
            if (failed > 0) PaperSonarController.show(message = activity.getString(R.string.voice_add_failed), tone = SonarTone.DESTRUCTIVE)
            else sayIfTooMany(activity, uris)
            newId?.let { arrivals.noteId = it }
        }
    }
    LaunchedEffect(arrivals.record, locked) {
        if (!arrivals.record || locked || app.awaitVault() != VaultInitState.Ready) return@LaunchedEffect
        val target = VoiceRecorder.live.value?.noteId ?: arrivals.noteId
            ?: repository.importNotes(listOf(NewNote("", emptyList())), null).single()
        if (VoiceRecorder.live.value == null) VoiceStart.noteId = target
        arrivals.noteId = target
        arrivals.record = false
    }
    LaunchedEffect(arrivals.keepNoteId, locked) {
        val keepId = arrivals.keepNoteId ?: return@LaunchedEffect
        if (locked) return@LaunchedEffect
        val keepTime = arrivals.keepTime
        arrivals.keepNoteId = null
        OwnerCheck.authenticate(
            activity = activity,
            title = activity.getString(R.string.keep_note_title),
            subtitle = activity.getString(R.string.keep_note_reason),
            onSuccess = { scope.launch { keepNote(keepId, keepTime) } }
        )
    }
    LaunchedEffect(arrivals.noteId, arrivals.file, locked) {
        if (locked) return@LaunchedEffect
        val file = arrivals.file ?: return@LaunchedEffect openArrivedNote()
        when (withContext(Dispatchers.IO) { kindOf(activity, file) }) {
            FileKind.Backup -> backup.openWith(file)
            FileKind.Drawing -> drawingFrom = file
            FileKind.Text -> textFile = withContext(Dispatchers.IO) { resolveBoardImportName(activity, file) } to file
            FileKind.Other -> PaperSonarController.show(
                message = activity.getString(R.string.not_our_file),
                tone = SonarTone.DESTRUCTIVE,
                morphIcon = PaperIcons.MorphCloseX
            )
        }
        arrivals.file = null
    }
    drawingFrom?.takeUnless { locked }?.let { from ->
        key(from) {
            ReceivedDrawing(from, repository, onDismiss = { drawingFrom = null }) { newId ->
                drawingFrom = null
                showNote(newId)
            }
        }
    }
    if (!locked && arrivals.pictures.isNotEmpty()) {
        SharedPicturesQuestion(arrivals.pictures.size.coerceAtMost(MOST_AT_ONCE), onDismiss = { arrivals.pictures = emptyList() }) { isFull ->
            val uris = arrivals.pictures
            arrivals.pictures = emptyList()
            scope.launch {
                val (newId, failed) = whileShowing(
                    activity.resources.getQuantityString(R.plurals.picture_adding, uris.size.coerceAtMost(MOST_AT_ONCE)),
                    "picture-adding"
                ) { app.appScope.async { noteFromPictures(app, repository, uris.take(MOST_AT_ONCE), isFull) }.await() }
                if (failed > 0) {
                    PaperSonarController.show(message = activity.getString(R.string.picture_add_failed), tone = SonarTone.DESTRUCTIVE)
                } else {
                    sayIfTooMany(activity, uris)
                }
                newId?.let(::showNote)
            }
        }
    }
    textFile?.let { (name, file) ->
        ImportQuestion(name, onDismiss = { textFile = null }) {
            textFile = null
            scope.launch { importText(file) }
        }
    }
}

private enum class FileKind { Backup, Drawing, Text, Other }

private fun kindOf(context: Context, file: Uri): FileKind {
    if (isBackupFile(context, file)) return FileKind.Backup
    if (isDrawingFile(context, file)) return FileKind.Drawing
    val name = resolveBoardImportName(context, file)
    val isText = name.endsWith(".txt", ignoreCase = true) || name.endsWith(".md", ignoreCase = true) ||
        context.contentResolver.getType(file).orEmpty().startsWith("text/")
    return if (isText) FileKind.Text else FileKind.Other
}

private suspend fun AppPages.openArrivedNote() {
    val noteId = arrivals.noteId ?: return
    val isLocked = noteId > 0L && repository.isNoteLocked(noteId)
    arrivals.noteId = null
    if (noteId <= 0L) return
    if (!isLocked) return showNote(noteId)
    OwnerCheck.authenticate(
        activity = activity,
        title = activity.getString(R.string.locked_note),
        subtitle = activity.getString(R.string.verify_open_note),
        requireLockedKey = true,
        onSuccess = { showNote(noteId) }
    )
}

private suspend fun AppPages.keepNote(noteId: Long, keepTime: Long?) {
    val kept = runCatching { repository.keepNote(noteId, keepTime) }.getOrNull()
    if (kept != null) ReminderNotices.cancelDestruct(activity, noteId)
    val (message, tone) = when (kept) {
        true -> R.string.note_kept to SonarTone.SUCCESS
        false -> R.string.note_timer_changed to SonarTone.WARNING
        null -> R.string.destruct_failed to SonarTone.DESTRUCTIVE
    }
    PaperSonarController.show(message = activity.getString(message), tone = tone)
}

private suspend fun AppPages.importText(file: Uri) {
    runCatching { boardViewModel.importFiles(boardViewModel.fileImport(activity), listOf(file), null) }.onSuccess { report ->
        val problem = report.problems.firstOrNull()
        PaperSonarController.show(
            message = problem?.reason ?: activity.getString(R.string.imported_note),
            tone = if (problem == null) SonarTone.SUCCESS else SonarTone.WARNING,
            morphIcon = if (problem == null) PaperIcons.MorphCheck else PaperIcons.MorphCloseX
        )
        report.noteIds.firstOrNull()?.let(::showNote)
    }.onFailure {
        PaperSonarController.show(
            message = activity.getString(R.string.import_failed),
            tone = SonarTone.DESTRUCTIVE,
            morphIcon = PaperIcons.MorphCloseX
        )
    }
}

@Composable
private fun ImportQuestion(name: String, onDismiss: () -> Unit, onImport: () -> Unit) {
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperPalette.SurfaceCard,
        title = { Text(stringResource(R.string.import_question), color = PaperPalette.PrimaryInk) },
        text = { Text(stringResource(R.string.import_question_about, name), color = PaperPalette.MutedOliveTaupe) },
        confirmButton = { PaperButton(primary = true, onClick = onImport) { Text(stringResource(R.string.import_file)) } },
        dismissButton = { PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
